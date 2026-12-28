package eg.bemyears

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import eg.bemyears.audio.AudioDecoder
import eg.bemyears.data.AppPrefs
import eg.bemyears.data.HistoryStore
import eg.bemyears.engine.AsrEngine
import eg.bemyears.service.LiveCaptionService
import eg.bemyears.ui.screens.LiveCaptionScreen
import eg.bemyears.ui.screens.SettingsScreen
import eg.bemyears.ui.screens.VoiceNoteUiState
import eg.bemyears.ui.screens.VoiceNotesScreen
import eg.bemyears.ui.theme.BeMyEarsTheme
import eg.bemyears.ui.theme.IbmPlexArabic
import eg.bemyears.ui.theme.LocalBraun
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

private enum class AppTab(val label: String) {
    LIVE("مباشر"),
    NOTES("فويس نوتس"),
    SETTINGS("الإعدادات")
}

class MainActivity : ComponentActivity(), AsrEngine.Listener {

    private var selectedTab by mutableStateOf(AppTab.LIVE)
    private var engineReady by mutableStateOf(false)
    private var noteState by mutableStateOf(VoiceNoteUiState())
    private var historyList by mutableStateOf(emptyList<eg.bemyears.data.HistoryItem>())
    private var pendingUri: Uri? = null
    private var pendingName: String = ""
    private var currentName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        AsrEngine.listener = this
        AsrEngine.ensure(this)
        engineReady = AsrEngine.ready
        historyList = HistoryStore.load(this)

        if (intent?.action == Intent.ACTION_SEND || intent?.action == Intent.ACTION_VIEW) {
            selectedTab = AppTab.NOTES
            handleIntent(intent)
        }

        setContent {
            var settings by remember { mutableStateOf(AppPrefs.load(this)) }
            val liveState by LiveCaptionService.state.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            val pickAudioLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                uri?.let { startTranscription(it, settings.contextHint) }
            }

            val notifLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { /* optional notification permission on Android 13+ */ }

            val micLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    LiveCaptionService.start(this, settings.contextHint)
                } else {
                    scope.launch {
                        snackbarHostState.showSnackbar("محتاجين إذن المايكروفون عشان الاستماع المباشر يشتغل")
                    }
                }
            }

            BeMyEarsTheme(themeMode = settings.themeMode) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val braun = LocalBraun.current

                    Scaffold(
                        containerColor = braun.ground,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            Box {
                                HorizontalDivider(thickness = 1.dp, color = braun.hairline)
                                NavigationBar(
                                    containerColor = braun.surface,
                                    tonalElevation = 0.dp
                                ) {
                                    AppTab.entries.forEach { tab ->
                                        val selected = selectedTab == tab
                                        val icon = when (tab) {
                                            AppTab.LIVE -> Icons.Outlined.GraphicEq
                                            AppTab.NOTES -> Icons.Outlined.AudioFile
                                            AppTab.SETTINGS -> Icons.Outlined.Settings
                                        }
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { selectedTab = tab },
                                            icon = { Icon(icon, contentDescription = tab.label) },
                                            label = {
                                                Text(
                                                    text = tab.label,
                                                    fontFamily = IbmPlexArabic
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = braun.ink,
                                                selectedTextColor = braun.ink,
                                                indicatorColor = braun.navIndicator,
                                                unselectedIconColor = braun.mutedInk,
                                                unselectedTextColor = braun.mutedInk
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (selectedTab) {
                                AppTab.LIVE -> LiveCaptionScreen(
                                    state = liveState,
                                    engineReady = engineReady,
                                    fontSizeSp = settings.fontSizeSp,
                                    onToggleListening = {
                                        if (liveState.isListening) {
                                            LiveCaptionService.stop(this@MainActivity)
                                        } else {
                                            val hasMic = ContextCompat.checkSelfPermission(
                                                this@MainActivity,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (hasMic) {
                                                LiveCaptionService.start(
                                                    this@MainActivity,
                                                    settings.contextHint
                                                )
                                            } else {
                                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        }
                                    },
                                    onClear = { LiveCaptionService.clear() },
                                    onSave = {
                                        val text = liveState.fullText()
                                        if (text.isNotBlank()) {
                                            HistoryStore.save(this@MainActivity, "استماع مباشر", text)
                                            historyList = HistoryStore.load(this@MainActivity)
                                            scope.launch {
                                                snackbarHostState.showSnackbar("اتحفظ في السجل ✓")
                                            }
                                        }
                                    },
                                    onOverlayClick = {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("الشريط العائم فوق التطبيقات قريبًا في v0.5")
                                        }
                                    }
                                )

                                AppTab.NOTES -> VoiceNotesScreen(
                                    state = noteState,
                                    history = historyList,
                                    fontSizeSp = settings.fontSizeSp,
                                    onPickAudio = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                                    onCopy = { text ->
                                        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("transcript", text))
                                        scope.launch {
                                            snackbarHostState.showSnackbar("اتنسخ ✓")
                                        }
                                    },
                                    onShare = { text ->
                                        startActivity(
                                            Intent.createChooser(
                                                Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, text)
                                                },
                                                "شارك النص"
                                            )
                                        )
                                    },
                                    onSelectHistory = { item ->
                                        noteState = VoiceNoteUiState(
                                            statusText = "من السجل",
                                            fileName = item.name,
                                            transcript = item.text
                                        )
                                    }
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    onFontSizeChange = { sp ->
                                        settings = settings.copy(fontSizeSp = sp)
                                        AppPrefs.saveFontSize(this@MainActivity, sp)
                                    },
                                    onThemeModeChange = { mode ->
                                        settings = settings.copy(themeMode = mode)
                                        AppPrefs.saveThemeMode(this@MainActivity, mode)
                                    },
                                    onContextHintChange = { hint ->
                                        settings = settings.copy(contextHint = hint)
                                        AppPrefs.saveContextHint(this@MainActivity, hint)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_VIEW) {
            selectedTab = AppTab.NOTES
            handleIntent(intent)
        }
    }

    override fun onDestroy() {
        if (AsrEngine.listener === this) AsrEngine.listener = null
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri != null) {
            val hint = AppPrefs.load(this).contextHint
            startTranscription(uri, hint)
        }
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) return it.getString(0) ?: "فويس نوت"
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment ?: "فويس نوت"
    }

    private fun startTranscription(uri: Uri, contextHint: String) {
        currentName = displayName(uri)
        if (!AsrEngine.ready) {
            pendingUri = uri
            pendingName = currentName
            noteState = VoiceNoteUiState(
                statusText = "وصلنا الفويس نوت • بنجهّز المحرك…",
                fileName = currentName,
                isBusy = true,
                isIndeterminate = true
            )
            return
        }
        decodeAndRun(uri, contextHint)
    }

    private fun decodeAndRun(uri: Uri, contextHint: String) {
        noteState = VoiceNoteUiState(
            statusText = "بنقرا الصوت…",
            fileName = currentName,
            isBusy = true,
            isIndeterminate = true
        )
        thread(name = "audio-decode") {
            try {
                val pcm = AudioDecoder.decodeTo16kMono(this, uri)
                runOnUiThread {
                    noteState = noteState.copy(
                        statusText = "بنفرّغ الكلام بالمصري…",
                        isBusy = true,
                        isIndeterminate = false,
                        progressPercent = 0
                    )
                }
                AsrEngine.transcribeFile(
                    pcm = pcm,
                    contextHint = contextHint.takeIf { it.isNotBlank() }
                )
            } catch (e: Exception) {
                runOnUiThread {
                    noteState = VoiceNoteUiState(
                        fileName = currentName,
                        error = "مش قادرين نقرا الملف ده: ${e.message}"
                    )
                }
            }
        }
    }

    // AsrEngine.Listener
    override fun onStage(stage: String) = runOnUiThread {
        if (noteState.isBusy && noteState.isIndeterminate) {
            val label = when (stage) {
                "extract" -> "بننسخ ملفات الموديل لأول مرة…"
                "model" -> "بنحمّل الموديل…"
                else -> "بنجهّز المحرك…"
            }
            noteState = noteState.copy(statusText = label)
        }
    }

    override fun onReady(initMs: Long) = runOnUiThread {
        engineReady = true
        val p = pendingUri
        if (p != null) {
            pendingUri = null
            currentName = pendingName
            decodeAndRun(p, AppPrefs.load(this).contextHint)
        } else if (noteState.isBusy && noteState.isIndeterminate) {
            noteState = VoiceNoteUiState(statusText = "جاهز • شارك فويس نوت أو اختار ملف صوت")
        }
    }

    override fun onProgress(percent: Int) = runOnUiThread {
        noteState = noteState.copy(
            statusText = "بنفرّغ الكلام بالمصري… $percent٪",
            isBusy = true,
            isIndeterminate = false,
            progressPercent = percent
        )
    }

    override fun onPartial(text: String) = runOnUiThread {
        if (text.isNotEmpty()) {
            noteState = noteState.copy(transcript = text)
        }
    }

    override fun onResult(text: String) = runOnUiThread {
        if (text.isEmpty()) {
            noteState = VoiceNoteUiState(
                fileName = currentName,
                error = "ما سمعناش كلام واضح في الملف ده."
            )
        } else {
            noteState = VoiceNoteUiState(
                statusText = "خلصنا ✓",
                fileName = currentName,
                transcript = text
            )
            HistoryStore.save(this, currentName, text)
            historyList = HistoryStore.load(this)
        }
    }

    override fun onError(message: String) = runOnUiThread {
        noteState = VoiceNoteUiState(
            fileName = currentName,
            error = message
        )
    }
}
