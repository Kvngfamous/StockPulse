package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AlertPrefs
import com.example.data.AndroidHelpers
import com.example.data.BusinessBackupAndMigration
import com.example.data.BusinessWorkspaceRepository
import com.example.data.FirestoreRepository
import com.example.data.InventoryNotifier
import com.example.data.StaffManagementRepository
import com.example.data.WhatsappLinksRepository
import com.example.data.WorkspacePrefs
import com.example.data.authStateFlow
import com.example.ui.AuthScreen
import com.example.ui.MainScreen
import com.example.ui.attemptAutoSignIn
import com.example.ui.signOutGoogle
import com.example.ui.theme.StockPulseTheme
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.StockPulseViewModel
import com.example.viewmodel.UiEvent
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var activeViewModel: StockPulseViewModel? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var pendingFileContent: String? = null
    private var pendingMimeType: String = "application/json"
    private var hasNotificationPermission by mutableStateOf(true)
    private var pendingOpenAlertsFilter by mutableStateOf<String?>(null)

    private val requestAudioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startNativeSpeechRecognition()
        else activeViewModel?.openModal(ActiveModal.VoicePhraseInput)
    }

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = InventoryNotifier.hasPermission(this)
        val vm = activeViewModel
        if (granted && vm != null) {
            val prefs = AlertPrefs(applicationContext)
            InventoryNotifier.ensureChannel(this)
            InventoryNotifier.scheduleDailyReminder(this, prefs.loadSettings())
            val posted = InventoryNotifier.evaluateAndNotify(
                context = this,
                state = vm.uiState.value.appState,
                snapshot = vm.uiState.value.alertsSnapshot,
                prefs = prefs,
                force = false,
            )
            vm.showToast(
                if (posted > 0) "Notifications enabled — sent $posted alert(s)."
                else "Notifications enabled for low stock & slow-moving items."
            )
        } else {
            vm?.showToast("Notifications blocked — enable them in Android Settings anytime.")
        }
    }

    private val createFileLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        val content = pendingFileContent ?: return@registerForActivityResult
        runCatching {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
        }
        pendingFileContent = null
    }

    private val openBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@registerForActivityResult
        val text = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (text != null) activeViewModel?.restoreJson(text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        InventoryNotifier.ensureChannel(this)
        hasNotificationPermission = InventoryNotifier.hasPermission(this)
        if (intent?.getBooleanExtra(InventoryNotifier.EXTRA_OPEN_ALERTS, false) == true) {
            pendingOpenAlertsFilter = intent.getStringExtra(InventoryNotifier.EXTRA_ALERT_FILTER) ?: "ALL"
        }
        InventoryNotifier.scheduleDailyReminder(this, AlertPrefs(applicationContext).loadSettings())

        setContent {
            StockPulseTheme {
                val scope = rememberCoroutineScope()
                val currentUser by Firebase.auth.authStateFlow()
                    .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

                LaunchedEffect(Unit) {
                    if (Firebase.auth.currentUser == null) {
                        attemptAutoSignIn(this@MainActivity)
                    }
                }

                val user = currentUser
                if (user == null) {
                    activeViewModel = null
                    AuthScreen()
                } else {
                    key(user.uid) {
                        val dbId = application.getString(R.string.firestore_database_id)
                        val vm: StockPulseViewModel = viewModel(
                            key = user.uid,
                            factory = viewModelFactory {
                                initializer {
                                    val firestore = FirebaseFirestore.getInstance(dbId)
                                    StockPulseViewModel(
                                        repository = FirestoreRepository(
                                            db = firestore,
                                            auth = Firebase.auth,
                                        ),
                                        currentUserId = user.uid,
                                        userEmail = user.email.orEmpty(),
                                        userDisplayName = user.displayName.orEmpty(),
                                        businessRepo = BusinessWorkspaceRepository(
                                            db = firestore,
                                            auth = Firebase.auth,
                                        ),
                                        migrationHelper = BusinessBackupAndMigration(
                                            db = firestore,
                                            auth = Firebase.auth,
                                        ),
                                        workspacePrefs = WorkspacePrefs(applicationContext),
                                        staffRepo = StaffManagementRepository(
                                            db = firestore,
                                            auth = Firebase.auth,
                                        ),
                                        whatsappRepo = WhatsappLinksRepository(
                                            db = firestore,
                                            auth = Firebase.auth,
                                        ),
                                        alertPrefs = AlertPrefs(applicationContext),
                                    )
                                }
                            },
                        )
                        activeViewModel = vm
                        val ui by vm.uiState.collectAsStateWithLifecycle()

                        LaunchedEffect(vm) {
                            vm.events.collect { event ->
                                when (event) {
                                    is UiEvent.TriggerVibration -> AndroidHelpers.triggerSaleVibration(this@MainActivity)
                                    is UiEvent.OpenUrl -> {
                                        val opened = AndroidHelpers.openUrl(this@MainActivity, event.url)
                                        if (!opened) {
                                            AndroidHelpers.shareText(this@MainActivity, "Share via WhatsApp", event.url)
                                        }
                                    }
                                    is UiEvent.ShareText -> AndroidHelpers.shareText(this@MainActivity, event.title, event.text)
                                    is UiEvent.PrintReceipt -> AndroidHelpers.printThermalReceipt(this@MainActivity, event.jobName, event.text)
                                    is UiEvent.PrintRawBt -> {
                                        val ok = AndroidHelpers.printRawBt(this@MainActivity, event.lines)
                                        if (!ok) {
                                            vm.openModal(
                                                ActiveModal.ConfirmAction(
                                                    title = "RawBT Not Installed",
                                                    message = "Install RawBT Print Service for direct thermal Bluetooth/Smart POS printing, or use System Print instead.",
                                                    confirmLabel = "OK",
                                                    onConfirm = { vm.dismissModal() },
                                                )
                                            )
                                        }
                                    }
                                    is UiEvent.SaveFile -> {
                                        pendingFileContent = event.content
                                        pendingMimeType = event.mimeType
                                        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            type = event.mimeType
                                            putExtra(Intent.EXTRA_TITLE, event.filename)
                                        }
                                        runCatching { createFileLauncher.launch(intent) }
                                    }
                                    is UiEvent.EvaluateAlerts -> {
                                        val prefs = AlertPrefs(applicationContext)
                                        hasNotificationPermission = InventoryNotifier.hasPermission(this@MainActivity)
                                        val posted = InventoryNotifier.evaluateAndNotify(
                                            context = this@MainActivity,
                                            state = vm.uiState.value.appState,
                                            snapshot = vm.uiState.value.alertsSnapshot,
                                            prefs = prefs,
                                            force = event.force,
                                        )
                                        if (event.force) {
                                            when {
                                                !hasNotificationPermission -> {
                                                    requestNotifPermission()
                                                }
                                                posted > 0 -> vm.showToast("Sent $posted alert notification(s).")
                                                else -> vm.showToast("No low-stock or slow-moving items right now.")
                                            }
                                        }
                                    }
                                    is UiEvent.ScheduleAlertReminder -> {
                                        InventoryNotifier.scheduleDailyReminder(this@MainActivity, event.settings)
                                    }
                                    is UiEvent.Toast -> Unit
                                }
                            }
                        }

                        LaunchedEffect(pendingOpenAlertsFilter, ui.isLoaded) {
                            val filter = pendingOpenAlertsFilter
                            if (filter != null && ui.isLoaded) {
                                vm.openInventoryAlerts(filter)
                                pendingOpenAlertsFilter = null
                            }
                        }

                        MainScreen(
                            ui = ui,
                            viewModel = vm,
                            hasNotificationPermission = hasNotificationPermission,
                            onRequestNotificationPermission = { requestNotifPermission() },
                            onVoiceClick = { triggerVoiceSell() },
                            onPickRestoreJson = {
                                runCatching { openBackupLauncher.launch(arrayOf("application/json", "*/*")) }
                            },
                            onSignOut = {
                                scope.launch {
                                    signOutGoogle(this@MainActivity)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(InventoryNotifier.EXTRA_OPEN_ALERTS, false)) {
            val filter = intent.getStringExtra(InventoryNotifier.EXTRA_ALERT_FILTER) ?: "ALL"
            pendingOpenAlertsFilter = filter
            activeViewModel?.openInventoryAlerts(filter)
        }
    }

    override fun onResume() {
        super.onResume()
        hasNotificationPermission = InventoryNotifier.hasPermission(this)
    }

    private fun requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            hasNotificationPermission = InventoryNotifier.hasPermission(this)
            if (!hasNotificationPermission) {
                activeViewModel?.showToast("Turn on notifications for StockPulse NG in Android Settings.")
            }
        }
    }

    private fun triggerVoiceSell() {
        val vm = activeViewModel ?: return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            vm.openModal(ActiveModal.VoicePhraseInput)
            return
        }
        val hasPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            startNativeSpeechRecognition()
        } else {
            requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startNativeSpeechRecognition() {
        val vm = activeViewModel ?: return
        runCatching {
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { vm.setListeningVoice(true) }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { vm.setListeningVoice(false) }
                override fun onError(error: Int) {
                    vm.setListeningVoice(false)
                    vm.openModal(ActiveModal.VoicePhraseInput)
                }
                override fun onResults(results: Bundle?) {
                    vm.setListeningVoice(false)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val phrase = matches?.firstOrNull().orEmpty()
                    if (phrase.isNotBlank()) vm.processVoiceText(phrase)
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-NG")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            vm.setListeningVoice(true)
            recognizer.startListening(intent)
        }.onFailure {
            vm.setListeningVoice(false)
            vm.openModal(ActiveModal.VoicePhraseInput)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
}
