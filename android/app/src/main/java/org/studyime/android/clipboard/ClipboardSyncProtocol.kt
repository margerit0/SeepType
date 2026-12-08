// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.clipboard

import android.annotation.SuppressLint
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

internal class ClipboardInvitation(val fingerprint: ByteArray, val secret: ByteArray) {
    val code: String
        get() = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(fingerprint + secret)

    companion object {
        private const val PREFIX = "seepclip1-"
        private const val FINGERPRINT_BYTES = 32
        private const val SECRET_BYTES = 16
        private val encoded = Regex("$PREFIX[A-Za-z0-9_-]{64}")

        fun create(certificate: X509Certificate) = ClipboardInvitation(
            fingerprint(certificate),
            ByteArray(SECRET_BYTES).also(SecureRandom()::nextBytes),
        )

        fun parse(input: String): ClipboardInvitation? {
            val code = input.trim()
            if (!encoded.matches(code)) return null
            val bytes = Base64.getUrlDecoder().decode(code.removePrefix(PREFIX))
            return ClipboardInvitation(bytes.copyOfRange(0, FINGERPRINT_BYTES), bytes.copyOfRange(FINGERPRINT_BYTES, bytes.size))
        }

        fun containsCode(text: String) = encoded.containsMatchIn(text)
        fun fingerprint(certificate: X509Certificate): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
    }
}

internal object ClipboardSyncProtocol {
    private const val KEY_ALIAS = "seep-clipboard-sync"
    private const val VERSION = 0x53435001

    @Synchronized
    fun server(): Pair<SSLContext, ClipboardInvitation> {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(KEY_ALIAS)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, store.provider).apply {
                initialize(
                    KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        // Conscrypt passes the precomputed TLS digest to AndroidKeyStore.
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                        .build()
                )
                generateKeyPair()
            }
        }
        val certificate = store.getCertificate(KEY_ALIAS) as X509Certificate
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, null) }
        return SSLContext.getInstance("TLSv1.3").apply { init(managers.keyManagers, null, null) } to
            ClipboardInvitation.create(certificate)
    }

    // The fingerprint in the trusted invitation is the trust anchor for this self-signed peer.
    @SuppressLint("CustomX509TrustManager")
    fun client(invitation: ClipboardInvitation): SSLContext {
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw CertificateException("Client certificates are unsupported")
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val certificate = chain.firstOrNull() ?: throw CertificateException("Missing server certificate")
                if (!MessageDigest.isEqual(invitation.fingerprint, ClipboardInvitation.fingerprint(certificate))) {
                    throw CertificateException("Server certificate differs from invitation")
                }
            }
        }
        return SSLContext.getInstance("TLSv1.3").apply { init(null, arrayOf(trust), null) }
    }

    fun authenticateHost(input: DataInputStream, output: DataOutputStream, invitation: ClipboardInvitation, expires: Long) {
        if (input.readInt() != VERSION) throw IOException("Unsupported clipboard sync version")
        val received = ByteArray(invitation.secret.size).also(input::readFully)
        val accepted = SystemClock.elapsedRealtime() < expires && MessageDigest.isEqual(invitation.secret, received)
        output.writeBoolean(accepted)
        output.flush()
        if (!accepted) throw IOException("Invalid clipboard invitation")
    }

    fun authenticateGuest(input: DataInputStream, output: DataOutputStream, invitation: ClipboardInvitation) {
        output.writeInt(VERSION)
        output.write(invitation.secret)
        output.flush()
        if (!input.readBoolean()) throw IOException("Clipboard invitation rejected")
    }

    fun write(output: DataOutputStream, text: String?) {
        val bytes = text?.toByteArray(Charsets.UTF_8)
        output.writeInt(bytes?.size ?: 0)
        if (bytes != null) output.write(bytes)
        output.flush()
    }

    fun read(input: DataInputStream): String? {
        val size = input.readInt()
        if (size == 0) return null // Heartbeat
        if (size !in 1..ClipboardHistory.MAX_TEXT_BYTES) throw IOException("Invalid clipboard frame size")
        val bytes = ByteArray(size).also(input::readFully)
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        if (!ClipboardHistory.accepts(text) || ClipboardInvitation.containsCode(text)) {
            throw IOException("Invalid clipboard text")
        }
        return text
    }
}
