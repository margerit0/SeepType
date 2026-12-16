// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.delay
import org.studyime.android.settings.Preferences
import org.studyime.android.settings.WordFrequencyTransfer
import org.studyime.android.ui.app.AboutScreen
import org.studyime.android.ui.app.AppBackground
import org.studyime.android.ui.app.AppTopBar
import org.studyime.android.ui.app.HomeScreen
import org.studyime.android.ui.app.LocalAppColors
import org.studyime.android.ui.app.PracticeScreen
import org.studyime.android.ui.app.SeepAppTheme
import org.studyime.android.ui.app.SettingsScreen
import org.studyime.android.ui.app.SpToastOverlay

@OptIn(ExperimentalComposeUiApi::class)
class MainActivity : ComponentActivity() {
    private var enabled by mutableStateOf(false)
    private var selected by mutableStateOf(false)
    private var intentGeneration by mutableIntStateOf(0)
    private val selectedImeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refreshImeStatus()
    }
    private val wordFrequencyTransfer by lazy { ViewModelProvider(this)[WordFrequencyTransfer::class.java] }
    private val createWordFrequencyFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/tab-separated-values")) { uri ->
        if (uri != null) wordFrequencyTransfer.save(this, uri)
    }
    private val openWordFrequencyFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) wordFrequencyTransfer.load(this, uri)
    }

    private fun chooseWordFrequencyFile(launch: () -> Unit) {
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "系统文件选择器不可用。", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings = remember { Preferences.get(this) }
            val prefs by settings.state.collectAsState()
            var screen by rememberSaveable {
                mutableStateOf(
                    intent.getStringExtra("screen")?.takeIf { it in listOf("practice", "settings", "about") } ?: "home",
                )
            }
            var aboutReturnScreen by rememberSaveable { mutableStateOf("home") }
            var license by rememberSaveable { mutableStateOf("") }
            var practiceClearSignal by remember { mutableIntStateOf(0) }
            var toastMessage by remember { mutableStateOf<String?>(null) }
            var toastId by remember { mutableIntStateOf(0) }

            // Saved navigation survives recreation; fresh intents request a new destination.
            LaunchedEffect(intentGeneration) {
                if (intentGeneration > 0) {
                    intent.getStringExtra("screen")?.takeIf { it in listOf("home", "practice", "settings", "about") }?.let { target ->
                        license = ""
                        aboutReturnScreen = "home"
                        screen = target
                    }
                }
            }

            fun showToast(message: String) {
                toastMessage = message
                toastId++
            }

            LaunchedEffect(toastId) {
                if (toastMessage != null) {
                    delay(2100)
                    toastMessage = null
                }
            }

            fun navigateBack() {
                when {
                    screen == "about" && license.isNotEmpty() -> license = ""
                    screen == "about" -> screen = aboutReturnScreen
                    else -> screen = "home"
                }
            }

            SeepAppTheme(
                themeMode = prefs.theme,
                skin = prefs.skin,
                reduceMotion = prefs.reduceMotion,
            ) {
                val colors = LocalAppColors.current
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !colors.dark
                        isAppearanceLightNavigationBars = !colors.dark
                    }
                }
                BackHandler(screen != "home") { navigateBack() }

                AppBackground(
                    modifier = Modifier.semantics { testTagsAsResourceId = true },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .imePadding(),
                    ) {
                        AppTopBar(
                            screen = screen,
                            skin = prefs.skin,
                            licenseOpen = license.isNotEmpty(),
                            onBack = ::navigateBack,
                            onToggleTheme = {
                                val next = if (colors.dark) "light" else "dark"
                                settings.update { it.copy(theme = next) }
                                showToast(if (next == "dark") "已切换至深色外观" else "已切换至浅色外观")
                            },
                            onOpenSettings = { screen = "settings" },
                            onClearPractice = if (screen == "practice") {
                                {
                                    practiceClearSignal++
                                    showToast("已清空随手记内容")
                                }
                            } else {
                                null
                            },
                        )

                        AnimatedContent(
                            targetState = screen,
                            modifier = Modifier.weight(1f),
                            transitionSpec = {
                                if (prefs.reduceMotion) {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                } else {
                                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 28 }) togetherWith
                                        fadeOut(tween(130))
                                }
                            },
                            label = "appScreen",
                        ) { activeScreen ->
                            when (activeScreen) {
                                "home" -> HomeScreen(
                                    enabled = enabled,
                                    selected = selected,
                                    onEnable = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
                                    onChoose = { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() },
                                    onPractice = { screen = "practice" },
                                    onAbout = {
                                        aboutReturnScreen = "home"
                                        license = ""
                                        screen = "about"
                                    },
                                )
                                "settings" -> SettingsScreen(
                                    prefs = prefs,
                                    update = settings::update,
                                    wordFrequencyOperation = wordFrequencyTransfer.operation,
                                    exportWordFrequency = {
                                        chooseWordFrequencyFile { createWordFrequencyFile.launch("SeepType-词频记忆.tsv") }
                                    },
                                    importWordFrequency = {
                                        chooseWordFrequencyFile { openWordFrequencyFile.launch(arrayOf("*/*")) }
                                    },
                                    onOpenAbout = {
                                        aboutReturnScreen = "settings"
                                        license = ""
                                        screen = "about"
                                    },
                                    onToast = ::showToast,
                                )
                                "practice" -> PracticeScreen(
                                    clearSignal = practiceClearSignal,
                                    onToast = ::showToast,
                                )
                                "about" -> AboutScreen(
                                    selectedLicensePath = license,
                                    onSelectLicense = { license = it },
                                )
                            }
                        }
                    }

                    SpToastOverlay(message = toastMessage)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentGeneration++
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, selectedImeObserver,
        )
    }

    override fun onResume() {
        super.onResume()
        refreshImeStatus()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(selectedImeObserver)
        super.onStop()
    }

    private fun refreshImeStatus() {
        val manager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        enabled = manager.enabledInputMethodList.any { it.packageName == packageName }
        selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
    }
}
