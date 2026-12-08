// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.studyime.android.clipboard.ClipboardHistoryRepository
import org.studyime.android.clipboard.ClipboardInvitation
import org.studyime.android.clipboard.ClipboardSync
import org.studyime.android.clipboard.ClipboardSyncState
import org.studyime.android.clipboard.SENSITIVE_CLIP_EXTRA

@RunWith(AndroidJUnit4::class)
class ClipboardSyncTest {
    @Test fun keyboardSendsAllowedCopiesAndReceivesIntoHistory() = runBlocking {
        val driver = ImeDriver()
        val context = driver.context
        val manager = context.getSystemService(ClipboardManager::class.java)
        val hostHistory = ClipboardHistoryRepository.get(context)
        val guestFile = File.createTempFile("clipboard-guest-", ".json", context.cacheDir).apply { delete() }
        val guestHistory = ClipboardHistoryRepository(guestFile)
        val host = ClipboardSync.get(context)
        val guest = ClipboardSync(guestHistory)
        val originallyEnabled = hostHistory.state.first { it.loaded }.history.enabled
        val prefix = "Clipboard sync QA ${System.nanoTime()}"
        try {
            hostHistory.setEnabled(true)
            guestHistory.setEnabled(true)
            hostHistory.state.first { it.history.enabled }
            guestHistory.state.first { it.history.enabled }
            driver.launch("text", configure = false)
            withTimeout(25_000) {
                withContext(Dispatchers.Main) { host.host() }
                val state = host.state.first { it is ClipboardSyncState.Invitation || it is ClipboardSyncState.Idle }
                val invite = (state as ClipboardSyncState.Invitation).code
                withContext(Dispatchers.Main) { guest.join("127.0.0.1", invite) }
                guest.awaitConnection()
                host.awaitConnection()

                val timestamp = hostHistory.state.value.history.lastTimestamp
                val sensitive = "$prefix sensitive"
                withContext(Dispatchers.Main) {
                    manager.setPrimaryClip(ClipData.newPlainText("test", sensitive).apply {
                        description.extras = PersistableBundle().apply { putBoolean(SENSITIVE_CLIP_EXTRA, true) }
                    })
                }
                hostHistory.state.first { it.history.lastTimestamp != timestamp && it.history.lastDigest == null }
                val allowed = "$prefix allowed"
                withContext(Dispatchers.Main) { manager.setPrimaryClip(ClipData.newPlainText("test", allowed)) }
                guestHistory.awaitText(allowed)
                assertFalse(sensitive in guestHistory.texts())

                val received = "$prefix received"
                copy(guest, guestHistory, received)
                hostHistory.awaitText(received)
                val localClip = withContext(Dispatchers.Main) { manager.primaryClip?.getItemAt(0)?.text?.toString() }
                assertEquals(allowed, localClip)
                val clipboard = driver.device.findObject(By.desc("剪贴板历史"))
                clipboard.click()
                assertTrue(driver.device.wait(Until.hasObject(By.res("clipboard_panel").hasDescendant(By.text(received))), 5000))
            }
        } finally {
            withContext(Dispatchers.Main) {
                host.disconnect()
                guest.disconnect()
                manager.clearPrimaryClip()
            }
            if (originallyEnabled) {
                hostHistory.state.value.history.entries.filter { it.text.startsWith(prefix) }.forEach { hostHistory.remove(it.id) }
            } else {
                hostHistory.setEnabled(false)
                withTimeout(5000) { hostHistory.state.first { !it.history.enabled } }
            }
            guestFile.delete()
        }
    }

    @Test fun tlsPairingExchangesOnlyNewCopiesInBothDirections() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val hostFile = File.createTempFile("clipboard-host-", ".json", context.cacheDir).apply { delete() }
        val guestFile = File.createTempFile("clipboard-guest-", ".json", context.cacheDir).apply { delete() }
        val hostHistory = ClipboardHistoryRepository(hostFile)
        val guestHistory = ClipboardHistoryRepository(guestFile)
        val host = ClipboardSync(hostHistory)
        val guest = ClipboardSync(guestHistory)
        try {
            withTimeout(45_000) {
                hostHistory.setEnabled(true)
                guestHistory.setEnabled(true)
                val oldTimestamp = System.currentTimeMillis()
                hostHistory.record("host before pairing", oldTimestamp)
                guestHistory.record("guest before pairing", oldTimestamp)
                hostHistory.awaitText("host before pairing")
                guestHistory.awaitText("guest before pairing")

                withContext(Dispatchers.Main) { host.host() }
                val state = host.state.first { it is ClipboardSyncState.Invitation || it is ClipboardSyncState.Idle }
                assertTrue("Host failed to create TLS listener: $state", state is ClipboardSyncState.Invitation)
                val invite = (state as ClipboardSyncState.Invitation).code
                val details = checkNotNull(ClipboardInvitation.parse(invite))

                val wrongPin = details.fingerprint.clone().apply { this[0] = (this[0].toInt() xor 1).toByte() }
                val wrongSecret = details.secret.clone().apply { this[0] = (this[0].toInt() xor 1).toByte() }
                for (badInvite in listOf(
                    ClipboardInvitation(wrongPin, details.secret),
                    ClipboardInvitation(details.fingerprint, wrongSecret),
                )) {
                    withContext(Dispatchers.Main) { guest.join("127.0.0.1", badInvite.code) }
                    guest.state.first { it is ClipboardSyncState.Idle && it.message != null }
                    assertTrue(host.state.value is ClipboardSyncState.Invitation)
                }

                withContext(Dispatchers.Main) { guest.join("127.0.0.1", invite) }
                guest.awaitConnection()
                host.awaitConnection()
                withContext(Dispatchers.Main) {
                    assertNull(host.afterLocalCopy("stale system clipboard", oldTimestamp))
                    assertNull(guest.afterLocalCopy("invite: $invite", System.currentTimeMillis() + 1))
                }
                val first = "  主机的新文本\nhello 🐈\t "
                val second = "来宾的新文本"
                copy(host, hostHistory, first)
                guestHistory.awaitText(first)
                copy(guest, guestHistory, second)
                hostHistory.awaitText(second)
                assertEquals(setOf("host before pairing", first, second), hostHistory.texts())
                assertEquals(setOf("guest before pairing", first, second), guestHistory.texts())

                withContext(Dispatchers.Main) { guest.disconnect() }
                host.state.first { it is ClipboardSyncState.Idle }
                val disconnectedAt = System.currentTimeMillis()
                copy(guest, guestHistory, "copied while disconnected")
                guestHistory.awaitText("copied while disconnected")
                withContext(Dispatchers.Main) { host.host() }
                val nextInvite = (host.state.first { it is ClipboardSyncState.Invitation } as ClipboardSyncState.Invitation).code
                assertNotEquals(invite, nextInvite)
                withContext(Dispatchers.Main) { guest.join("127.0.0.1", nextInvite) }
                guest.awaitConnection()
                host.awaitConnection()
                withContext(Dispatchers.Main) {
                    assertNull(guest.afterLocalCopy("copied while disconnected", disconnectedAt))
                }
                copy(guest, guestHistory, "copied after reconnecting")
                hostHistory.awaitText("copied after reconnecting")
                assertFalse("copied while disconnected" in hostHistory.texts())

                hostHistory.setEnabled(false)
                host.state.first { it is ClipboardSyncState.Idle }
                guest.state.first { it is ClipboardSyncState.Idle }
                assertTrue(hostHistory.texts().isEmpty())
            }
        } finally {
            withContext(Dispatchers.Main) {
                host.disconnect()
                guest.disconnect()
            }
            hostFile.delete()
            guestFile.delete()
        }
    }

    private suspend fun copy(sync: ClipboardSync, history: ClipboardHistoryRepository, text: String) {
        delay(2)
        withContext(Dispatchers.Main) {
            val timestamp = System.currentTimeMillis()
            history.record(text, timestamp, sync.afterLocalCopy(text, timestamp))
        }
    }

    private suspend fun ClipboardHistoryRepository.awaitText(text: String) =
        state.first { saved -> saved.history.entries.any { it.text == text } }

    private suspend fun ClipboardSync.awaitConnection() {
        val result = state.first { it == ClipboardSyncState.Connected || it is ClipboardSyncState.Idle }
        assertEquals(ClipboardSyncState.Connected, result)
    }

    private fun ClipboardHistoryRepository.texts() = state.value.history.entries.map { it.text }.toSet()
}
