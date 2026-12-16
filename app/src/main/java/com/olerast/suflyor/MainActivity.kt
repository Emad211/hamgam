package com.olerast.suflyor

import com.olerast.suflyor.ui.SpeechPackUi
import com.olerast.suflyor.speech.SpeechPacks
import android.text.format.Formatter
import android.Manifest
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import com.olerast.suflyor.data.PendingResults
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.olerast.suflyor.diag.DiagLog
import com.olerast.suflyor.doc.DocumentImporter
import com.olerast.suflyor.doc.ImportError
import com.olerast.suflyor.doc.ImportException
import com.olerast.suflyor.doc.MarkdownImporter
import com.olerast.suflyor.doc.PdfTextExtractor
import com.olerast.suflyor.doc.ScriptDocument
import com.olerast.suflyor.overlay.CameraTarget
import com.olerast.suflyor.overlay.KeyBindings
import com.olerast.suflyor.overlay.OverlayHost
import com.olerast.suflyor.overlay.PrompterAccessibilityService
import com.olerast.suflyor.session.SessionEngine
import com.olerast.suflyor.ui.EditorScreen
import com.olerast.suflyor.ui.IntroScreen
import com.olerast.suflyor.ui.JournalScreen
import com.olerast.suflyor.ui.KeyLearning
import com.olerast.suflyor.ui.LibraryScreen
import com.olerast.suflyor.ui.Readiness
import com.olerast.suflyor.ui.RehearsalScreen
import com.olerast.suflyor.ui.ScriptScreen
import com.olerast.suflyor.ui.SettingsPage
import com.olerast.suflyor.ui.SettingsScreen
import com.olerast.suflyor.ui.SuflyorTheme
import com.olerast.suflyor.ui.text
import com.olerast.suflyor.ui.toEditableText
import com.olerast.suflyor.doc.ScriptArchive
import com.olerast.suflyor.script.SpeechLang
import com.olerast.suflyor.data.readLimited
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val app get() = App.instance

    class Work : ViewModel() {
        internal val results = PendingResults<MainActivity.() -> Unit>()
        internal var inboxBusy = false
        internal var saving by mutableStateOf(false)
    }
    private val work by viewModels<Work>()

    private sealed interface Screen {
        data object Library : Screen
        data class Script(val id: String) : Screen
        data class Editor(val id: String?) : Screen
        data object Rehearsal : Screen
        /** The list of settings pages, or one page. */
        data class Settings(val page: SettingsPage? = null) : Screen
        data object Journal : Screen
    }

    private val backStack = mutableStateListOf<Screen>(Screen.Library)
    private var readiness by mutableStateOf<Readiness?>(null)

    /** Debug builds, screenshots only: the setup cards are hidden, as on a phone where everything is set up. */
    private var screenshotReady = false

    private fun checkReadiness(): Readiness = Readiness.check(this).let {
        if (BuildConfig.DEBUG && screenshotReady) {
            it.copy(mic = true, notifications = true, a11yEnabled = true, a11yRunning = true, speechModel = true)
        } else {
            it
        }
    }
    private var afterMicGranted: (() -> Unit)? = null
    private var practiceRequested = false

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importUri) }

    private val pickSpeechPack = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::installSpeechPack) }

    private val saveArchive = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let(::writeArchive)
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val r = Readiness.check(this)
        readiness = r
        // A second refusal (the rationale was offered before, not any more) is "don't ask again". A first dialog
        // closed with Back also leaves no rationale, but the dialog simply shows again next time: left alone.
        val mic = Manifest.permission.RECORD_AUDIO
        val refusedForGood = permanentMicDenial(result[mic], micRationaleBefore, shouldShowRequestPermissionRationale(mic))
        app.settings.micBlocked = !r.mic && refusedForGood
        if (r.mic) {
            afterMicGranted?.invoke()
        } else if (practiceRequested) {
            app.engine.setScroll(SessionEngine.Scroll.AUTO)
            push(Screen.Rehearsal)
        } else if (refusedForGood) {
            openMicSettings()
        }
        practiceRequested = false
        afterMicGranted = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        micRationaleBefore = savedInstanceState?.getBoolean("micRationale") ?: false
        savedInstanceState?.getStringArrayList(KEY_BACK_STACK)?.let { saved ->
            val restored = saved.mapNotNull(::decodeScreen)
            if (restored.isNotEmpty()) {
                backStack.clear()
                backStack.addAll(restored)
            }
        }
        val restoredId = backStack.filterIsInstance<Screen.Script>().lastOrNull()?.id
        if (restoredId != null) app.scripts.whenReady {
            if (!isDestroyed && restoredId != app.scripts.currentId) {
                backStack.clear()
                backStack.add(Screen.Library)
                selectScript(restoredId)
            }
        }
        readiness = checkReadiness()
        setContent {
            val dark = isSystemInDarkTheme() || backStack.last() == Screen.Rehearsal
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            SuflyorTheme(dark) { Root() }
        }
        if (savedInstanceState == null) {
            handleIncoming(intent)
            app.scripts.whenReady { if (!isDestroyed) openScreenForScreenshot(intent) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("micRationale", micRationaleBefore)
        outState.putStringArrayList(KEY_BACK_STACK, ArrayList(backStack.map(::encodeScreen)))
    }

    override fun onStart() {
        super.onStart()
        // Rehearsal stops when the app goes to the background (onStop); resume listening when it comes back.
        if (app.scripts.ready && app.scripts.model.canStart &&
            backStack.lastOrNull() == Screen.Rehearsal && app.engine.state.mode == SessionEngine.Mode.IDLE &&
            (app.engine.state.scroll == SessionEngine.Scroll.AUTO || Readiness.check(this).mic)
        ) {
            app.engine.start(SessionEngine.Mode.IN_APP)
        }
    }

    private fun encodeScreen(s: Screen): String = when (s) {
        Screen.Library -> "library"
        is Screen.Script -> "script:${s.id}"
        is Screen.Editor -> "editor:${s.id.orEmpty()}"
        Screen.Rehearsal -> "rehearsal"
        is Screen.Settings -> "settings:${s.page?.key.orEmpty()}"
        Screen.Journal -> "journal"
    }

    private fun decodeScreen(s: String): Screen? = when {
        s == "library" -> Screen.Library
        s.startsWith("script:") -> Screen.Script(s.removePrefix("script:"))
        s.startsWith("editor:") -> Screen.Editor(s.removePrefix("editor:").ifEmpty { null })
        s == "rehearsal" -> Screen.Rehearsal
        s == "settings" -> Screen.Settings()
        s.startsWith("settings:") -> Screen.Settings(SettingsPage.from(s.removePrefix("settings:")))
        s == "journal" -> Screen.Journal
        else -> null
    }

    private val a11yListener: () -> Unit = { readiness = checkReadiness() }

    override fun onResume() {
        super.onResume()
        if (app.settings.micBlocked && Readiness.check(this).mic) app.settings.micBlocked = false
        readiness = checkReadiness()
        PrompterAccessibilityService.stateListeners += a11yListener
        work.results.attach { it(this) }
        importStudioInbox()
    }

    /**
     * Content Studio inbox: scripts pushed from the PC with adb (tools/studio/push-script.ps1) land in
     * Android/data/<package>/files/inbox. Each file (.md, .txt, .docx...) is imported on resume; a script with the same
     * title is replaced in place, so a reworked script for the same video never piles up as copies. The newest file
     * ends up open. Imported files move to inbox/done.
     */
    private fun importStudioInbox() {
        val state = work
        if (state.inboxBusy) return
        val root = getExternalFilesDir(null) ?: return
        state.inboxBusy = true
        app.scripts.enqueue {
            var saved = 0
            var lastId: String? = null
            var failed = false
            try {
                val inbox = File(root, "inbox").apply { mkdirs() }
                val files = inbox.listFiles { f -> f.isFile && !f.name.startsWith(".") && !f.name.endsWith(".part") }
                    .orEmpty().sortedBy { it.lastModified() }
                val done = File(inbox, "done").apply { mkdirs() }
                for (file in files) {
                    runCatching {
                        val bytes = file.inputStream().use { readLimited(it) }
                        val doc = DocumentImporter.checkSize(
                            DocumentImporter.import(bytes, file.name, null, file.nameWithoutExtension) { b, t -> PdfTextExtractor.extract(this, b, t) },
                        )
                        val existing = app.scripts.idForTitle(doc.title)
                        val id = if (existing == null) app.scripts.add(doc)
                            else existing.takeIf { app.scripts.update(it, doc) }
                        if (id != null) {
                            lastId = id
                            saved++
                            check(file.renameTo(File(done, file.name)))
                        }
                    }.onFailure {
                        failed = true
                        DiagLog.e("Studio inbox import failed", it)
                    }
                }
            } finally {
                runOnUiThread {
                    state.results.send {
                        state.inboxBusy = false
                        lastId?.let(this::openScript)
                        if (saved > 0) toast(getString(R.string.studio_imported, saved))
                        if (failed) toast(getString(R.string.import_error_generic))
                    }
                }
            }
        }
    }

    override fun onPause() {
        work.results.detach()
        super.onPause()
        PrompterAccessibilityService.stateListeners -= a11yListener
    }

    override fun onStop() {
        flushDraft()
        super.onStop()
        if (app.engine.state.mode == SessionEngine.Mode.IN_APP) app.engine.stop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
        openScreenForScreenshot(intent)
    }

    /**
     * Debug builds only: tools/capture-screenshots.ps1 opens a screen directly. Tapping through the UI with
     * uiautomator doesn't work, because every uiautomator dump rebinds the accessibility service and the layout jumps.
     */
    private fun openScreenForScreenshot(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        if (intent?.getBooleanExtra(EXTRA_SCREENSHOT_READY, false) == true) {
            screenshotReady = true
            readiness = checkReadiness()
        }
        val which = intent?.getStringExtra(EXTRA_SCREENSHOT_SCREEN) ?: return
        val id = app.scripts.currentId ?: app.scripts.items.firstOrNull()?.id ?: return
        backStack.clear()
        backStack.add(Screen.Library)
        when (which) {
            "script" -> openScript(id)
            "editor" -> {
                openScript(id)
                backStack.add(Screen.Editor(id))
            }
            "settings" -> backStack.add(Screen.Settings())
            "rehearsal" -> {
                openScript(id)
                backStack.add(Screen.Rehearsal)
            }
            else -> SettingsPage.from(which.removePrefix("settings:"))?.let {
                backStack.add(Screen.Settings())
                backStack.add(Screen.Settings(it))
            }
        }
    }

    /** While a remote button is being assigned in Settings, the next key press goes there. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (KeyLearning.action != null && event.keyCode != KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) KeyLearning.offer(event.keyCode)
            return true
        }
        // The full-screen prompter takes remote keys itself: the accessibility service filters keys only over other apps.
        if (backStack.lastOrNull() == Screen.Rehearsal && app.settings.keyControl) {
            val s = app.settings
            val action = s.keyBindings[event.keyCode]
            if (action != null && (s.volumeKeys || !KeyBindings.isVolume(event.keyCode))) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) action.perform(app.engine)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---- navigation ---------------------------------------------------------------------------------------------

    private fun push(s: Screen) {
        backStack.add(s)
    }

    private fun pop() {
        if (work.saving && backStack.last() is Screen.Editor) return
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    private fun selectScript(id: String) {
        val state = work
        app.scripts.enqueue {
            if (app.scripts.select(id)) runOnUiThread { state.results.send { openScript(id) } }
        }
    }

    private fun openScript(id: String) {
        if (app.scripts.currentId != id) return
        backStack.clear()
        backStack.add(Screen.Library)
        backStack.add(Screen.Script(id))
    }

    @Composable
    private fun Root() {
        if (!app.scripts.ready) return
        val r = readiness ?: Readiness.check(this)
        val screen = backStack.last()
        if (screen == Screen.Library && app.settings.introPending.value &&
            intent.action == Intent.ACTION_MAIN && !screenshotReady
        ) {
            IntroScreen(
                readiness = r,
                onMic = {
                    val mic = Manifest.permission.RECORD_AUDIO
                    micRationaleBefore = shouldShowRequestPermissionRationale(mic)
                    permissions.launch(arrayOf(mic))
                },
                onAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                onFinish = app.settings::finishIntro,
            )
            return
        }
        val requiredId = when (screen) {
            is Screen.Script -> screen.id
            is Screen.Editor -> screen.id
            else -> null
        }
        if (requiredId != null && requiredId != app.scripts.currentId) {
            androidx.compose.runtime.LaunchedEffect(screen, work.saving) { pop() }
            return
        }
        BackHandler(enabled = backStack.size > 1 && screen !is Screen.Editor) { pop() }
        var libraryQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        key(screen) {
            when (screen) {
                Screen.Library -> LibraryScreen(
                    query = libraryQuery,
                    onQueryChange = { libraryQuery = it },
                    readiness = r,
                    onOpen = ::selectScript,
                    onSettings = { push(Screen.Settings()) },
                    onFixReadiness = { push(Screen.Settings(SettingsPage.READINESS)) },
                    onPickFile = { pickFile.launch(MIME_TYPES) },
                    onPaste = ::importClipboard,
                    onWrite = { push(Screen.Editor(null)) },
                    onBackup = { saveArchive.launch(archiveName()) },
                    onRestore = ::pickArchive,
                )
                is Screen.Script -> ScriptScreen(
                    readiness = r,
                    onBack = ::pop,
                    onEdit = { push(Screen.Editor(screen.id)) },
                    onRehearse = {
                        if (app.engine.state.scroll == SessionEngine.Scroll.AUTO || r.mic) push(Screen.Rehearsal)
                        else if (app.settings.micBlocked && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                            app.engine.setScroll(SessionEngine.Scroll.AUTO)
                            push(Screen.Rehearsal)
                        } else {
                            practiceRequested = true
                            withMic { push(Screen.Rehearsal) }
                        }
                    },
                    onStartOverlay = { target -> withMic { startOverlay(target) } },
                    onFixReadiness = { push(Screen.Settings(SettingsPage.READINESS)) },
                    onShare = { shareScript(screen.id) },
                    onDuplicate = {
                        val state = work
                        app.scripts.enqueue {
                            val id = app.scripts.duplicate(screen.id) { getString(R.string.script_copy_title, it) }
                            if (id != null) runOnUiThread { state.results.send { openScript(id) } }
                        }
                    },
                    onDelete = {
                        app.scripts.delete(screen.id)
                        pop()
                    },
                )
                is Screen.Editor -> {
                    var loaded by androidx.compose.runtime.remember(screen) { mutableStateOf(false) }
                    var draft by androidx.compose.runtime.remember(screen) { mutableStateOf<EditorDraft?>(null) }
                    androidx.compose.runtime.LaunchedEffect(screen) {
                        app.scripts.enqueue {
                            try {
                                val saved = drafts.read(screen.id)
                                runOnUiThread { draft = saved }
                            } finally {
                                runOnUiThread { loaded = true }
                            }
                        }
                    }
                    val doc = screen.id?.let { app.scripts.documentOf(it) }
                    if (loaded) EditorScreen(
                        draft = draft,
                        onDraft = { scheduleDraft(screen.id, it) },
                        onKeepDraft = { flushDraft(); pop() },
                        isNew = screen.id == null,
                        saving = work.saving,
                        initialTitle = doc?.title.orEmpty(),
                        initialText = doc?.toEditableText().orEmpty(),
                        speechLang = doc?.speechLang,
                        onCancel = { clearDraft(screen.id); pop() },
                        onSave = { title, text -> saveEditor(screen.id, doc, title, text) },
                    )
                }
                Screen.Rehearsal -> if (app.scripts.model.canStart) {
                    RehearsalScreen(onBack = ::pop)
                } else {
                    androidx.compose.runtime.LaunchedEffect(screen) { pop() }
                }
                is Screen.Settings -> SettingsScreen(
                    page = screen.page,
                    readiness = r,
                    onBack = ::pop,
                    onOpen = { push(Screen.Settings(it)) },
                    onRequestPermissions = ::requestRuntimePermissions,
                    onJournal = { push(Screen.Journal) },
                    onBackup = { saveArchive.launch(archiveName()) },
                    onRestore = ::pickArchive,
                    onInstallSpeechPack = { pickSpeechPack.launch(arrayOf("application/zip", "application/octet-stream")) },
                )
                Screen.Journal -> JournalScreen(onBack = ::pop)
            }
        }
    }

    // ---- actions ------------------------------------------------------------------------------------------------

    private var micRationaleBefore = false

    private fun requestRuntimePermissions() {
        val mic = Manifest.permission.RECORD_AUDIO
        micRationaleBefore = shouldShowRequestPermissionRationale(mic)
        if (!Readiness.check(this).mic && app.settings.micBlocked && !micRationaleBefore) {
            afterMicGranted = null
            openMicSettings()
            return
        }
        val perms = mutableListOf(mic)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(perms.toTypedArray())
    }

    /** Only app settings can bring the microphone back once it is denied for good. */
    private fun openMicSettings() {
        android.app.AlertDialog.Builder(this)
            .setMessage(R.string.main_mic_blocked)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.mic_open_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }.show()
    }

    private fun withMic(action: () -> Unit) {
        if (Readiness.check(this).mic) {
            action()
        } else {
            afterMicGranted = action
            requestRuntimePermissions()
        }
    }

    private fun startOverlay(target: CameraTarget) {
        if (app.engine.state.mode == SessionEngine.Mode.IN_APP) app.engine.stop()
        val problem = OverlayHost.startSession(this)
        if (problem != null) {
            toast(getString(problem.message))
            push(Screen.Settings(SettingsPage.READINESS))
            return
        }
        val launch = target.launchIntent(this) ?: return
        runCatching { startActivity(launch) }.onFailure { toast(getString(R.string.main_open_app_failed, getString(target.label))) }
    }

    private val drafts by lazy { DraftFiles(filesDir) }
    private val draftHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingDraft: Runnable? = null

    private fun scheduleDraft(id: String?, draft: EditorDraft?) {
        pendingDraft?.let { draftHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingDraft = null
            app.scripts.enqueue { drafts.write(id, draft) }
        }
        pendingDraft = task
        draftHandler.postDelayed(task, 350)
    }

    private fun flushDraft() {
        pendingDraft?.let { draftHandler.removeCallbacks(it); it.run() }
    }

    private fun clearDraft(id: String?) {
        scheduleDraft(id, null)
        flushDraft()
    }

    private fun saveEditor(id: String?, old: ScriptDocument?, title: String, text: String) {
        val state = work
        if (state.saving) return
        state.saving = true
        flushDraft()
        app.scripts.enqueue {
            val result = runCatching {
                val doc = DocumentImporter.checkSize(
                    MarkdownImporter.parse(text, title).copy(title = title,
                        format = old?.format ?: ScriptDocument.FORMAT_TEXT, speechLang = old?.speechLang),
                )
                if (doc.isEmpty) {
                    runOnUiThread { state.results.send { toast(getString(R.string.main_no_words)) } }
                    return@runCatching null
                }
                if (id == null) app.scripts.add(doc) else id.takeIf { app.scripts.update(it, doc) }
            }
            runOnUiThread {
                state.results.send {
                    state.saving = false
                    result.onSuccess { saved ->
                        if (saved != null) clearDraft(id)
                        if (saved != null && backStack.last() == Screen.Editor(id)) {
                            if (id == null) openScript(saved) else pop()
                        }
                    }.onFailure {
                        toast(if (it is ImportException) it.error.text(this)
                            else getString(R.string.library_save_failed, it.javaClass.simpleName))
                    }
                }
            }
        }
    }

    private fun handleIncoming(intent: Intent?) {
        intent ?: return
        // Relaunching the task from Recents replays the original share: do not import it a second time.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        runCatching {
            when (intent.action) {
                ACTION_MIC_REQUIRED -> {
                    val page = Screen.Settings(SettingsPage.READINESS)
                    if (backStack.last() != page) push(page)
                }
                ACTION_NO_WORDS -> app.scripts.whenReady {
                    if (!isDestroyed) {
                        app.scripts.currentId?.let { openScript(it) } ?: push(Screen.Editor(null))
                    }
                }
                Intent.ACTION_VIEW -> intent.data?.let(::importUri)
                Intent.ACTION_SEND -> {
                    val stream = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    }
                    val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                    when {
                        stream != null -> importUri(stream)
                        !text.isNullOrBlank() -> importText(
                            text,
                            intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: getString(R.string.import_title_shared),
                        )
                        else -> toast(getString(R.string.import_nothing))
                    }
                }
            }
        }.onFailure {
            DiagLog.e("Couldn't accept data from another app", it)
            toast(getString(R.string.import_error_generic))
        }
    }

    private fun importText(text: String, title: String) {
        importInBackground({ Imported.One(DocumentImporter.checkSize(DocumentImporter.fromPlainText(text, title))) })
    }

    /** One script from a document, or many from a backup archive. */
    private sealed interface Imported {
        data class One(val doc: ScriptDocument) : Imported
        data class Pack(val uri: Uri) : Imported
        /** A restored backup: the scripts are already written (in the background); the list only needs a refresh. */
        data class Many(val saved: Int, val skipped: Int, val duplicates: Int, val failed: Int) : Imported
    }

    private fun onImported(result: Imported, id: String?) = when (result) {
        is Imported.One -> id?.let(::openScript)
        is Imported.Pack -> installSpeechPack(result.uri)
        is Imported.Many -> {
            DiagLog.i("Backup restored: ${result.saved} scripts, ${result.skipped} skipped, " +
                "${result.duplicates} duplicates, ${result.failed} write failures")
            toast(buildString {
                append(getString(R.string.backup_restored, result.saved))
                if (result.duplicates > 0) append(" ").append(getString(R.string.backup_duplicates, result.duplicates))
                if (result.skipped > 0) append(" ").append(getString(R.string.backup_skipped, result.skipped))
                if (result.failed > 0) append(" ").append(getString(R.string.backup_write_failed, result.failed))
            })
            backStack.clear()
            backStack.add(Screen.Library)
        }
    }

    /** Parsing can take a moment on a long text: never on the main thread. */
    private fun importInBackground(parse: () -> Imported) {
        val state = work
        app.scripts.enqueue {
            val result = runCatching {
                val parsed = parse()
                val id = when (parsed) {
                    is Imported.One -> app.scripts.add(parsed.doc)
                    is Imported.Many -> { app.scripts.refresh(); null }
                    is Imported.Pack -> null
                }
                parsed to id
            }
            runOnUiThread { state.results.send {
                result.onSuccess { (parsed, id) -> onImported(parsed, id) }.onFailure {
                    if (it is ImportException) {
                        DiagLog.e("Import failed: ${it.error}")
                        toast(it.error.text(this))
                    } else {
                        DiagLog.e("Import failed: couldn't read the file", it)
                        val detail = it.message
                        toast(
                            if (detail != null) getString(R.string.import_error_read_failed, detail)
                            else getString(R.string.import_error_generic),
                        )
                    }
                }
            } }
        }
    }

    private fun importUri(uri: Uri) {
        // Only documents handed over by other apps. A file:// or android.resource:// URI from an intent would make
        // this app read with its own permissions — including its private files.
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            toast(ImportError.CannotOpen.text(this))
            return
        }
        toast(getString(R.string.import_opening))
        val untitled = getString(R.string.common_untitled)
        importInBackground {
            val name = queryName(uri)
            if (name != null && name.startsWith("suflyor-speech-") && name.endsWith(".zip")) {
                return@importInBackground Imported.Pack(uri)
            }
            val mime = contentResolver.getType(uri)
            val bytes = contentResolver.openInputStream(uri)?.use { readLimited(it) }
                ?: throw ImportException(ImportError.CannotOpen)
            if (ScriptArchive.isArchive(bytes)) {
                // A backup: every script inside that parses and fits; the rest is counted, not fatal. Writing up to
                // hundreds of files happens here, off the main thread.
                val contents = ScriptArchive.read(bytes)
                val docs = contents.entries.mapNotNull { e ->
                    runCatching {
                        DocumentImporter.checkSize(
                            MarkdownImporter.parse(e.text, e.title.ifBlank { untitled })
                                .copy(speechLang = e.speechLang?.takeIf { SpeechLang.fromCode(it) != null }),
                        )
                    }.getOrNull()?.takeIf { !it.isEmpty }
                }
                if (docs.isEmpty()) throw ImportException(ImportError.NoText)
                val restored = app.scripts.writeAll(docs)
                Imported.Many(
                    saved = restored.saved,
                    skipped = contents.entries.size - docs.size + contents.dropped,
                    duplicates = restored.duplicates,
                    failed = restored.failed,
                )
            } else {
                Imported.One(DocumentImporter.import(bytes, name, mime, untitled) { b, t -> PdfTextExtractor.extract(this, b, t) })
            }
        }
    }

    /**
     * Copies a downloaded speech pack into the app (see SpeechPacks.install): the file is checked against the
     * catalog in the APK before anything is unpacked. A pack of the current script's language is loaded at once.
     */
    private fun installSpeechPack(uri: Uri) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            toast(ImportError.CannotOpen.text(this))
            return
        }
        if (SpeechPackUi.installing != null) return
        SpeechPackUi.installing = Formatter.formatShortFileSize(this, 0)
        Thread {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    SpeechPacks.install(this, input) { read ->
                        runOnUiThread { SpeechPackUi.installing = Formatter.formatShortFileSize(this, read) }
                    }
                } ?: SpeechPacks.InstallResult.Failed("can't open the file")
            }.getOrElse { SpeechPacks.InstallResult.Failed(it.message ?: it.javaClass.simpleName) }
            runOnUiThread {
                SpeechPackUi.installing = null
                SpeechPackUi.version++
                readiness = checkReadiness()
                when (result) {
                    is SpeechPacks.InstallResult.Installed -> {
                        DiagLog.i("Speech pack installed: ${result.pack.lang.code} v${result.pack.version}")
                        toast(getString(R.string.pack_installed, result.pack.lang.label))
                        app.engine.onRecognizerSettingChanged()
                    }
                    SpeechPacks.InstallResult.UnknownFile -> {
                        DiagLog.i("Speech pack refused: not in the catalog")
                        toast(getString(R.string.pack_unknown_file))
                    }
                    is SpeechPacks.InstallResult.NoSpace -> toast(getString(R.string.pack_no_space, Formatter.formatShortFileSize(this, result.needBytes)))
                    is SpeechPacks.InstallResult.Failed -> {
                        DiagLog.e("Speech pack install failed: ${result.detail}")
                        toast(getString(R.string.pack_failed, result.detail))
                    }
                }
            }
        }.start()
    }

    private fun pickArchive() = pickFile.launch(arrayOf("application/zip", "application/octet-stream"))

    private fun archiveName() = "suflyor-scripts-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".zip"

    private fun writeArchive(uri: Uri) {
        app.scripts.enqueue {
            val result = runCatching {
                val docs = app.scripts.allDocuments() ?: return@enqueue
                val scripts = docs.map { ScriptArchive.Entry(it.title, it.toEditableText(), it.speechLang) }
                // "wt": some providers don't truncate on "w", and an older, longer zip would leave a broken tail.
                contentResolver.openOutputStream(uri, "wt")?.use { ScriptArchive.write(scripts, it) } ?: error("no output stream")
                scripts.size
            }
            runOnUiThread {
                result.onSuccess {
                    DiagLog.i("Backup saved: $it scripts")
                    toast(getString(R.string.backup_saved, it))
                }.onFailure {
                    DiagLog.e("Backup failed", it)
                    toast(getString(R.string.backup_failed, it.message ?: it.javaClass.simpleName))
                }
            }
        }
    }

    private fun shareScript(id: String) {
        val doc = app.scripts.documentOf(id) ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, doc.title)
            .putExtra(Intent.EXTRA_TEXT, doc.toEditableText())
        startActivity(Intent.createChooser(send, getString(R.string.script_share_title)))
    }

    private fun queryName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment

    private fun importClipboard() {
        val cm = getSystemService(ClipboardManager::class.java)
        val item = runCatching { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) }.getOrNull()
        val text = item?.text
        when {
            text == null && item?.uri != null -> item.uri?.let(::importUri)
            text == null || text.isEmpty() -> toast(getString(R.string.import_clipboard_empty))
            text.length > DocumentImporter.MAX_CHARS * 2 -> toast(ImportError.PastedTextTooLong.text(this))
            else -> importText(text.toString(), getString(R.string.import_title_clipboard))
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    companion object {
        private const val KEY_BACK_STACK = "backStack"
        internal const val ACTION_MIC_REQUIRED = "com.emadbuilds.hamgam.MIC_REQUIRED"
        internal const val ACTION_NO_WORDS = "com.emadbuilds.hamgam.NO_WORDS"
        private const val EXTRA_SCREENSHOT_SCREEN = "screenshot_screen"
        private const val EXTRA_SCREENSHOT_READY = "screenshot_ready"

        /** PDF is offered in the picker only where the platform can extract its text. */
        private val MIME_TYPES: Array<String>
            get() = listOfNotNull(
                "text/*",
                "application/pdf".takeIf { PdfTextExtractor.isSupported() },
                "application/rtf", "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.oasis.opendocument.text", "application/zip", "application/octet-stream",
            ).toTypedArray()
    }
}
