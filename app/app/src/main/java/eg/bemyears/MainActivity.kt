package eg.bemyears

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import eg.bemyears.audio.AudioDecoder
import eg.bemyears.data.AppPrefs
import eg.bemyears.data.HistoryItem
import eg.bemyears.data.HistoryStore
import eg.bemyears.engine.AsrEngine
import eg.bemyears.service.LiveCaptionService
import eg.bemyears.service.OverlayCaptionService
import eg.bemyears.ui.screens.LiveCaptionScreen
import eg.bemyears.ui.screens.OnboardingScreen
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

private enum class PendingOverlayMode { NONE, MEDIA, MIC }

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity(), AsrEngine.Listener {

    private var selectedTab by mutableStateOf(AppTab.LIVE)
    private var showOnboarding by mutableStateOf(false)
    private var engineReady by mutableStateOf(false)
    private var noteState by mutableStateOf(VoiceNoteUiState())
    private var historyList by mutableStateOf(emptyList<HistoryItem>())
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

        val launchedFromShare =
            intent?.action == Intent.ACTION_SEND || intent?.action == Intent.ACTION_VIEW
        showOnboarding = !AppPrefs.load(this).onboardingDone && !launchedFromShare

        if (launchedFromShare) {
            selectedTab = AppTab.NOTES
            handleIntent(intent)
        }

        setContent {
            var settings by remember { mutableStateOf(AppPrefs.load(this)) }
            val liveState by LiveCaptionService.state.collectAsState()
            val overlayState by OverlayCaptionService.state.collectAsState()
            var showOverlaySheet by remember { mutableStateOf(false) }
            var pendingOverlayMode by remember { mutableStateOf(PendingOverlayMode.NONE) }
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

            val projectionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { res ->
                val data = res.data
                if (res.resultCode == RESULT_OK && data != null) {
                    if (liveState.isListening) LiveCaptionService.stop(this)
                    OverlayCaptionService.startMedia(this, res.resultCode, data, settings.contextHint)
                    scope.launch {
                        snackbarHostState.showSnackbar("الشريط العائم شغّال — افتح TikTok أو YouTube")
                    }
                } else {
                    scope.launch {
                        snackbarHostState.showSnackbar("محتاجين موافقة التقاط صوت التطبيقات")
                    }
                }
            }

            val micForOverlayLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    if (liveState.isListening) LiveCaptionService.stop(this)
                    OverlayCaptionService.startMic(this, settings.contextHint)
                } else {
                    scope.launch {
                        snackbarHostState.showSnackbar("محتاجين إذن المايكروفون للشريط العائم")
                    }
                }
            }

            fun requestNotifIfNeeded() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            fun launchOverlayMedia() {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    scope.launch {
                        snackbarHostState.showSnackbar("التقاط صوت التطبيقات يحتاج Android 10 فأعلى")
                    }
                    return
                }
                requestNotifIfNeeded()
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projectionLauncher.launch(mpm.createScreenCaptureIntent())
            }

            fun launchOverlayMic() {
                requestNotifIfNeeded()
                val hasMic = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    if (liveState.isListening) LiveCaptionService.stop(this)
                    OverlayCaptionService.startMic(this, settings.contextHint)
                } else {
                    micForOverlayLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            val overlayPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) {
                val mode = pendingOverlayMode
                pendingOverlayMode = PendingOverlayMode.NONE
                if (Settings.canDrawOverlays(this)) {
                    when (mode) {
                        PendingOverlayMode.MEDIA -> launchOverlayMedia()
                        PendingOverlayMode.MIC -> launchOverlayMic()
                        PendingOverlayMode.NONE -> Unit
                    }
                } else if (mode != PendingOverlayMode.NONE) {
                    scope.launch {
                        snackbarHostState.showSnackbar("فعّل إذن العرض فوق التطبيقات عشان الشريط العائم يظهر")
                    }
                }
            }

            fun startOverlayWithPermission(mode: PendingOverlayMode) {
                showOverlaySheet = false
                if (!Settings.canDrawOverlays(this)) {
                    pendingOverlayMode = mode
                    overlayPermLauncher.launch(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                    return
                }
                when (mode) {
                    PendingOverlayMode.MEDIA -> launchOverlayMedia()
                    PendingOverlayMode.MIC -> launchOverlayMic()
                    PendingOverlayMode.NONE -> Unit
                }
            }

            val micLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    requestNotifIfNeeded()
                    if (overlayState.isRunning) OverlayCaptionService.stop(this)
                    LiveCaptionService.start(this, settings.contextHint, settings.diarizationEnabled)
                } else {
                    scope.launch {
                        snackbarHostState.showSnackbar("محتاجين إذن المايكروفون عشان الاستماع المباشر يشتغل")
                    }
                }
            }

            BeMyEarsTheme(themeMode = settings.themeMode) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    if (showOnboarding) {
                        OnboardingScreen(
                            onFinish = {
                                AppPrefs.saveOnboardingDone(this@MainActivity, true)
                                settings = settings.copy(onboardingDone = true)
                                showOnboarding = false
                            }
                        )
                        return@CompositionLocalProvider
                    }
                    val braun = LocalBraun.current

                    if (showOverlaySheet) {
                        ModalBottomSheet(
                            onDismissRequest = { showOverlaySheet = false },
                            containerColor = braun.surface,
                            contentColor = braun.ink
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "الشريط العائم فوق التطبيقات",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = braun.ink
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (overlayState.isRunning) {
                                        val modeText = if (overlayState.sourceMode == OverlayCaptionService.SOURCE_MEDIA) {
                                            "صوت التطبيقات"
                                        } else {
                                            "المايكروفون"
                                        }
                                        "شغّال حاليًا ($modeText)"
                                    } else {
                                        "اختار مصدر الصوت عشان يظهرلك النص فوق TikTok أو YouTube أو أي تطبيق:"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = braun.mutedInk
                                )
                                Spacer(Modifier.height(18.dp))

                                if (overlayState.isRunning) {
                                    Button(
                                        onClick = {
                                            showOverlaySheet = false
                                            OverlayCaptionService.stop(this@MainActivity)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = braun.primaryBtnBg,
                                            contentColor = braun.primaryBtnFg
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.StopCircle,
                                            contentDescription = null,
                                            tint = braun.signalOrange,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            "إيقاف الشريط العائم",
                                            fontFamily = IbmPlexArabic,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.sp
                                        )
                                    }
                                } else {
                                    HorizontalDivider(thickness = 1.dp, color = braun.hairline)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { startOverlayWithPermission(PendingOverlayMode.MEDIA) }
                                            .padding(vertical = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PlayCircle,
                                            contentDescription = null,
                                            tint = braun.signalOrange,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "صوت التطبيقات (TikTok / YouTube)",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = braun.ink
                                            )
                                            Text(
                                                text = "بيترجم صوت الفيديو مباشرة من غير مايك • Android 10+",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = braun.mutedInk
                                            )
                                        }
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = braun.hairline)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { startOverlayWithPermission(PendingOverlayMode.MIC) }
                                            .padding(vertical = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Mic,
                                            contentDescription = null,
                                            tint = braun.ink,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "المايكروفون (شريط عائم)",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = braun.ink
                                            )
                                            Text(
                                                text = "يسمع الكلام حواليك ويعرضه فوق أي تطبيق",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = braun.mutedInk
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(28.dp))
                            }
                        }
                    }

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
                                    isOverlayRunning = overlayState.isRunning,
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
                                                if (overlayState.isRunning) {
                                                    OverlayCaptionService.stop(this@MainActivity)
                                                }
                                                LiveCaptionService.start(
                                                    this@MainActivity,
                                                    settings.contextHint,
                                                    settings.diarizationEnabled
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
                                    onOverlayClick = { showOverlaySheet = true }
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
                                    },
                                    onOverlayOpacityChange = { opacity ->
                                        settings = settings.copy(overlayOpacity = opacity)
                                        AppPrefs.saveOverlayOpacity(this@MainActivity, opacity)
                                        OverlayCaptionService.refreshAppearance(this@MainActivity)
                                    },
                                    onOverlayFontSizeChange = { sp ->
                                        settings = settings.copy(overlayFontSizeSp = sp)
                                        AppPrefs.saveOverlayFontSize(this@MainActivity, sp)
                                        OverlayCaptionService.refreshAppearance(this@MainActivity)
                                    },
                                    onOverlayHeightChange = { dp ->
                                        settings = settings.copy(overlayHeightDp = dp)
                                        AppPrefs.saveOverlayHeight(this@MainActivity, dp)
                                        OverlayCaptionService.refreshAppearance(this@MainActivity)
                                    },
                                    onDiarizationChange = { enabled ->
                                        settings = settings.copy(diarizationEnabled = enabled)
                                        AppPrefs.saveDiarizationEnabled(this@MainActivity, enabled)
                                    },
                                    onShowOnboarding = {
                                        showOnboarding = true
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
            showOnboarding = false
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
                    contextHint = contextHint.takeIf { it.isNotBlank() },
                    diarize = AppPrefs.load(this).diarizationEnabled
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
