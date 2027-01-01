package com.note.journal.nativeapp

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Parcelable
import android.graphics.Bitmap
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.util.Base64
import android.speech.RecognizerIntent
import java.io.File
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.note.journal.MainActivity
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

private val Forest = Color(0xFF126B55)
private val Gold = Color(0xFFC49A43)
private val CanvasLight = Color(0xFFF3F6F2)
private val InkLight = Color(0xFF20342D)
private val Danger = Color(0xFFB74343)

class NativeNoteActivity : ComponentActivity() {
    private val requestedNoteId = mutableStateOf<String?>(null)
    private val newNoteRequested = mutableStateOf(false)
    private val pinConfiguredState = mutableStateOf(false)
    private val pinUnlockedState = mutableStateOf(false)
    private var skipNextStopLock = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedNoteId.value = intent?.getStringExtra("note_id")
        newNoteRequested.value = intent?.action == "com.note.journal.NEW_NOTE"
        handleSharedIntent(intent)
        pinConfiguredState.value = NativePinSecurity.isConfigured(this)
        pinUnlockedState.value = !pinConfiguredState.value
        if (pinConfiguredState.value) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        createReminderChannel()
        setContent {
            val preferences = getSharedPreferences("note_native_ui", MODE_PRIVATE)
            var darkMode by rememberSaveable {
                mutableStateOf(preferences.getBoolean("dark_mode", false))
            }
            var fontScale by rememberSaveable {
                mutableFloatStateOf(preferences.getFloat("font_scale", 1f).coerceIn(.85f, 1.3f))
            }
            LaunchedEffect(darkMode, fontScale) {
                preferences.edit().putBoolean("dark_mode", darkMode)
                    .putFloat("font_scale", fontScale).apply()
            }
            NativeNoteTheme(darkMode, fontScale) {
                NativeNoteRoot(
                    darkMode = darkMode,
                    onDarkModeChanged = { darkMode = it },
                    fontScale = fontScale,
                    onFontScaleChanged = { fontScale = it },
                    requestedNoteId = requestedNoteId.value,
                    onOpenNote = { requestedNoteId.value = it },
                    onRequestedNoteHandled = { requestedNoteId.value = null },
                    newNoteRequested = newNoteRequested.value,
                    onNewNoteHandled = { newNoteRequested.value = false },
                    pinConfigured = pinConfiguredState.value,
                    appLocked = pinConfiguredState.value && !pinUnlockedState.value,
                    onVerifyPin = { pin ->
                        val result = NativePinSecurity.verify(this@NativeNoteActivity, pin)
                        if (result.accepted) pinUnlockedState.value = true
                        result
                    },
                    onChangePin = { currentPin, newPin ->
                        val oldPinValid = !NativePinSecurity.isConfigured(this@NativeNoteActivity) ||
                            NativePinSecurity.verify(this@NativeNoteActivity, currentPin).accepted
                        val changed = oldPinValid && NativePinSecurity.set(this@NativeNoteActivity, newPin)
                        if (changed) {
                            pinConfiguredState.value = true
                            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                        changed
                    },
                    onRemovePin = { currentPin ->
                        val oldPinValid = NativePinSecurity.verify(this@NativeNoteActivity, currentPin).accepted
                        val removed = oldPinValid && NativePinSecurity.clear(this@NativeNoteActivity)
                        if (removed) {
                            pinConfiguredState.value = false
                            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                        removed
                    },
                    onLegacyMigrationLaunching = { skipNextStopLock = true },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedNoteId.value = intent.getStringExtra("note_id")
        newNoteRequested.value = intent.action == "com.note.journal.NEW_NOTE"
        handleSharedIntent(intent)
    }

    private fun handleSharedIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        val mime = intent.type.orEmpty()
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.take(160).orEmpty()
        val uris = when {
            action == Intent.ACTION_SEND && mime.startsWith("image/") -> {
                @Suppress("DEPRECATION")
                listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            }
            action == Intent.ACTION_SEND_MULTIPLE && mime.startsWith("image/") -> {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.take(8).orEmpty()
            }
            else -> emptyList()
        }
        lifecycleScope.launch {
            val images = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching { NativeImageAttachments.fromUri(this@NativeNoteActivity, uri) }.getOrNull()
                }.take(8)
            }
            if (sharedText.isNotBlank() || images.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val note = NoteEntity(
                    id = UUID.randomUUID().toString(),
                    title = title.ifBlank { if (images.isNotEmpty()) "صور مشتركة" else "محتوى مشترك" },
                    body = sharedText.take(250_000),
                    imagesJson = NativeImageAttachments.encode(images),
                    createdAt = now,
                    updatedAt = now
                )
                NativeDatabase.get(this@NativeNoteActivity).noteDao().upsert(note)
            }
        }
    }

    override fun onStop() {
        if (pinConfiguredState.value && !skipNextStopLock) pinUnlockedState.value = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        skipNextStopLock = false
    }

    private fun createReminderChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "note_reminders",
                "تذكيرات نوتة",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "التذكيرات التي تنشئها في تطبيق نوتة" }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }
}

@Composable
private fun NativeNoteTheme(darkMode: Boolean, fontScale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val scheme = if (darkMode) {
        darkColorScheme(
            primary = Color(0xFF62B69D), secondary = Color(0xFFE0BD70),
            background = Color(0xFF121A17), surface = Color(0xFF1C2823),
            onPrimary = Color(0xFF06271D), onBackground = Color(0xFFE8F0EB),
            onSurface = Color(0xFFE8F0EB)
        )
    } else {
        lightColorScheme(
            primary = Forest, secondary = Gold, background = CanvasLight,
            surface = Color.White, onPrimary = Color.White,
            onBackground = InkLight, onSurface = InkLight
        )
    }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * fontScale.coerceIn(.85f, 1.3f))
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

private data class ScanDraftRow(
    val id: String,
    val fullName: String,
    val phone: String,
    val address: String,
    val amount: String,
    val accumulated: String,
    val required: String,
    val confidence: Int,
    val selected: Boolean,
    val status: String = "active"
)

private enum class NativeTab(val label: String) {
    HOME("الرئيسية"), NOTES("الملاحظات"), CALENDAR("التقويم"), NOTEBOOKS("الدفاتر"), SUBSCRIBERS("المشتركين"), SETTINGS("الإعدادات")
}

@Composable
private fun NativeNoteRoot(
    darkMode: Boolean,
    onDarkModeChanged: (Boolean) -> Unit,
    fontScale: Float,
    onFontScaleChanged: (Float) -> Unit,
    requestedNoteId: String?,
    onOpenNote: (String) -> Unit,
    onRequestedNoteHandled: () -> Unit,
    newNoteRequested: Boolean,
    onNewNoteHandled: () -> Unit,
    pinConfigured: Boolean,
    appLocked: Boolean,
    onVerifyPin: (String) -> NativePinCheck,
    onChangePin: (String, String) -> Boolean,
    onRemovePin: (String) -> Boolean,
    onLegacyMigrationLaunching: () -> Unit
) {
    val subscriberVm: NativeSubscribersViewModel = viewModel()
    val notesVm: NativeNotesViewModel = viewModel()
    val notebooksVm: NativeNotebooksViewModel = viewModel()
    val subscribers by subscriberVm.subscribers.collectAsStateWithLifecycle()
    val notes by notesVm.notes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var legacyImported by remember { mutableStateOf(LegacyDataImporter.isCompleted(context)) }
    var backupMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var backupDialogMode by rememberSaveable { mutableStateOf<String?>(null) }
    var backupPassword by remember { mutableStateOf("") }
    var backupPasswordConfirm by remember { mutableStateOf("") }
    var backupError by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingBackupImportUri by remember { mutableStateOf<Uri?>(null) }
    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { destination ->
        val password = backupPassword
        if (destination != null) {
            scope.launch {
                backupMessage = try {
                    val envelope = NativeBackupManager.createEncryptedBackup(context, password)
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(destination)
                            ?: error("تعذّر فتح ملف الحفظ.")
                        output.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
                    }
                    "تم إنشاء النسخة الاحتياطية المشفّرة بنجاح."
                } catch (error: Exception) {
                    error.message ?: "تعذّر إنشاء النسخة الاحتياطية."
                }
            }
        }
        backupPassword = ""
        backupPasswordConfirm = ""
    }
    val chooseBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { source ->
        if (source != null) {
            pendingBackupImportUri = source
            backupPassword = ""
            backupPasswordConfirm = ""
            backupError = null
            backupDialogMode = "import"
        }
    }
    val startBackupExport = {
        backupPassword = ""
        backupPasswordConfirm = ""
        backupError = null
        backupDialogMode = "export"
    }
    val startBackupImport = { chooseBackupLauncher.launch("application/json") }
    var selectedTab by rememberSaveable { mutableStateOf(NativeTab.HOME.name) }
    val tab = NativeTab.valueOf(selectedTab)
    LaunchedEffect(requestedNoteId) {
        if (!requestedNoteId.isNullOrBlank()) selectedTab = NativeTab.NOTES.name
    }
    val legacyImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val path = result.data?.getStringExtra("native_encrypted_export_path")
            if (!path.isNullOrBlank()) {
                scope.launch {
                    importMessage = try {
                        val summary = LegacyDataImporter.importEncryptedFile(context, path)
                        legacyImported = LegacyDataImporter.isCompleted(context)
                        "تم نقل " + summary.subscribers + " مشترك و" + summary.notes + " ملاحظة و" + summary.notebooks + " دفتر."
                    } catch (error: Exception) {
                        error.message ?: "تعذّر استيراد بيانات الإصدار السابق."
                    }
                }
            } else {
                importMessage = "لم يصل ملف نقل البيانات."
            }
        } else {
            importMessage = result.data?.getStringExtra("native_migration_error")
                ?: "لم يتم نقل البيانات."
        }
    }
    val launchLegacyImport = {
        importMessage = "افتح قفل الإصدار السابق عند الطلب لإكمال النقل."
        onLegacyMigrationLaunching()
        legacyImportLauncher.launch(
            Intent(context, MainActivity::class.java)
                .putExtra("native_migration_mode", true)
                .putExtra("native_pin_verified", true)
        )
    }
    LaunchedEffect(appLocked, legacyImported) {
        if (!appLocked && !legacyImported &&
            !LegacyDataImporter.isAutomaticAttempted(context)
        ) {
            LegacyDataImporter.markAutomaticAttempted(context)
            launchLegacyImport()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        if (appLocked) {
            NativeLockScreen(onVerifyPin = onVerifyPin)
        } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NativeTab.entries.forEach { item ->
                        val icon = when (item) {
                            NativeTab.HOME -> Icons.Filled.Home
                            NativeTab.NOTES -> Icons.Filled.Description
                            NativeTab.CALENDAR -> Icons.Filled.CalendarToday
                            NativeTab.NOTEBOOKS -> Icons.Filled.MenuBook
                            NativeTab.SUBSCRIBERS -> Icons.Filled.Groups
                            NativeTab.SETTINGS -> Icons.Filled.Settings
                        }
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { selectedTab = item.name },
                            icon = { Icon(icon, contentDescription = item.label) },
                            label = { Text(item.label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    NativeTab.HOME -> NativeHomeScreen(
                        subscriberCount = subscribers.size, noteCount = notes.size,
                        onOpenSubscribers = { selectedTab = NativeTab.SUBSCRIBERS.name },
                        onOpenNotes = { selectedTab = NativeTab.NOTES.name }
                    )
                    NativeTab.NOTES -> NativeNotesScreen(
                        notesVm,
                        requestedNoteId,
                        onRequestedNoteHandled,
                        newNoteRequested,
                        onNewNoteHandled,
                        pinConfigured,
                        onVerifyPin
                    )
                    NativeTab.CALENDAR -> NativeCalendarScreen(notesVm) { noteId ->
                        onOpenNote(noteId)
                        selectedTab = NativeTab.NOTES.name
                    }
                    NativeTab.NOTEBOOKS -> NativeNotebooksScreen(notebooksVm)
                    NativeTab.SUBSCRIBERS -> NativeSubscribersScreen(subscriberVm)
                    NativeTab.SETTINGS -> NativeSettingsScreen(
                        darkMode, onDarkModeChanged, importMessage, launchLegacyImport, legacyImported,
                        pinConfigured, onChangePin, onRemovePin,
                        backupMessage, startBackupExport, startBackupImport,
                        fontScale, onFontScaleChanged
                    )
                }
            }
        }
        }
    }

    if (backupDialogMode == "export" || backupDialogMode == "import") {
        val exporting = backupDialogMode == "export"
        AlertDialog(
            onDismissRequest = {
                backupDialogMode = null
                backupPassword = ""
                backupPasswordConfirm = ""
                backupError = null
            },
            title = { Text(if (exporting) "إنشاء نسخة احتياطية" else "كلمة مرور النسخة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (exporting) "اختر كلمة مرور قوية واحتفظ بها؛ ستحتاجها عند الاستعادة."
                        else "أدخل كلمة مرور النسخة الاحتياطية المشفّرة."
                    )
                    OutlinedTextField(
                        value = backupPassword,
                        onValueChange = { backupPassword = it.take(128); backupError = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("كلمة المرور") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true
                    )
                    if (exporting) {
                        OutlinedTextField(
                            value = backupPasswordConfirm,
                            onValueChange = { backupPasswordConfirm = it.take(128); backupError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("تأكيد كلمة المرور") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true
                        )
                    }
                    backupError?.let { Text(it, color = Danger, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        exporting && backupPassword.length < 10 -> backupError = "استخدم كلمة مرور من 10 أحرف على الأقل."
                        exporting && backupPassword != backupPasswordConfirm -> backupError = "تأكيد كلمة المرور غير مطابق."
                        exporting -> {
                            backupDialogMode = null
                            createBackupLauncher.launch("Note-backup.json")
                        }
                        else -> backupDialogMode = "confirmRestore"
                    }
                }) { Text(if (exporting) "إنشاء الملف" else "متابعة الاستعادة") }
            },
            dismissButton = {
                TextButton(onClick = {
                    backupDialogMode = null
                    backupPassword = ""
                    backupPasswordConfirm = ""
                    backupError = null
                }) { Text("إلغاء") }
            }
        )
    }

    if (backupDialogMode == "confirmRestore") {
        AlertDialog(
            onDismissRequest = { backupDialogMode = null; backupPassword = "" },
            title = { Text("استبدال بيانات التطبيق؟") },
            text = { Text("سيتم استبدال المشتركين والملاحظات والدفاتر الحالية بمحتويات النسخة الاحتياطية. لا يمكن التراجع عن هذه العملية.") },
            confirmButton = {
                TextButton(onClick = {
                    val source = pendingBackupImportUri
                    val password = backupPassword
                    backupDialogMode = null
                    if (source == null) {
                        backupMessage = "لم يتم اختيار ملف النسخة الاحتياطية."
                    } else {
                        scope.launch {
                            backupMessage = try {
                                val envelope = withContext(Dispatchers.IO) {
                                    val input = context.contentResolver.openInputStream(source)
                                        ?: error("تعذّر فتح ملف النسخة.")
                                    input.use {
                                        val bytes = it.readBytes()
                                        require(bytes.size <= 80 * 1024 * 1024) {
                                            "ملف النسخة أكبر من الحد المسموح."
                                        }
                                        String(bytes, Charsets.UTF_8)
                                    }
                                }
                                val summary = NativeBackupManager.restoreEncryptedBackup(context, envelope, password)
                                "تمت الاستعادة: " + summary.subscribers + " مشترك، " +
                                    summary.notes + " ملاحظة، و" + summary.notebooks + " دفتر."
                            } catch (error: Exception) {
                                error.message ?: "تعذّرت استعادة النسخة الاحتياطية."
                            } finally {
                                backupPassword = ""
                                pendingBackupImportUri = null
                            }
                        }
                    }
                }) { Text("استبدال واستعادة", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { backupDialogMode = null; backupPassword = ""; pendingBackupImportUri = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun NativeLockScreen(onVerifyPin: (String) -> NativePinCheck) {
    var pin by remember { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().padding(26.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(shape = CircleShape, color = Forest.copy(alpha = .10f)) {
            Icon(Icons.Filled.Lock, null, tint = Forest, modifier = Modifier.padding(20.dp).size(34.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("نوتة مقفلة", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("أدخل رمز التطبيق للمتابعة", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) { pin = it; message = null } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("رمز PIN") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true
        )
        message?.let { Text(it, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                val result = onVerifyPin(pin)
                if (result.accepted) {
                    pin = ""
                    message = null
                } else {
                    message = if (result.blockedUntil > System.currentTimeMillis()) {
                        "محاولات كثيرة. حاول بعد " + ((result.blockedUntil - System.currentTimeMillis()) / 1000L + 1L) + " ثانية."
                    } else "الرمز غير صحيح."
                    pin = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = pin.length in 4..12
        ) { Text("فتح التطبيق") }
    }
}
@Composable
private fun NativeHomeScreen(
    subscriberCount: Int,
    noteCount: Int,
    onOpenSubscribers: () -> Unit,
    onOpenNotes: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("نوتة", color = Forest, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("مساحة مرتبة لملاحظاتك وسجلاتك", color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f))
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondary.copy(alpha = .18f)) {
                Icon(Icons.Filled.MenuBook, null, tint = Gold, modifier = Modifier.padding(15.dp).size(28.dp))
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Forest), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("مساحة عملك", color = Color.White.copy(alpha = .8f))
                Text("كل شيء واضح وفي مكانه", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("واجهة Android أصلية، بدون صفحات WebView.", color = Color.White.copy(alpha = .86f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NativeStatCard("المشتركون", subscriberCount.toString(), Modifier.weight(1f), Icons.Filled.Groups)
            NativeStatCard("الملاحظات", noteCount.toString(), Modifier.weight(1f), Icons.Filled.Description)
        }
        Text("الوصول السريع", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        NativeActionCard("سجل المشتركين", "الأسماء والأرقام والمبالغ والحالات", Icons.Filled.Groups, onOpenSubscribers)
        NativeActionCard("الملاحظات والمهام", "أنشئ ملاحظاتك ونظّم أعمالك", Icons.Filled.Description, onOpenNotes)
    }
}

@Composable
private fun NativeStatCard(label: String, value: String, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Card(modifier, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, null, tint = Forest, modifier = Modifier.size(23.dp))
            Text(value, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun NativeActionCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = Forest.copy(alpha = .10f)) {
                Icon(icon, null, tint = Forest, modifier = Modifier.padding(13.dp).size(25.dp))
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun NativeSubscribersScreen(viewModel: NativeSubscribersViewModel) {
    val context = LocalContext.current
    val records by viewModel.subscribers.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var csvMessage by remember { mutableStateOf<String?>(null) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            scope.launch {
                csvMessage = try {
                    val csv = NativeSubscriberCsv.create(records)
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: error("تعذّر فتح ملف CSV.")
                        output.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                    }
                    "تم تصدير سجل المشتركين."
                } catch (error: Exception) {
                    error.message ?: "تعذّر تصدير CSV."
                }
            }
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var editing by remember { mutableStateOf<SubscriberEntity?>(null) }
    var deleting by remember { mutableStateOf<SubscriberEntity?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scanSummary by remember { mutableStateOf<String?>(null) }
    var scanRows by remember { mutableStateOf<List<ScanDraftRow>>(emptyList()) }
    var pageConfidence by remember { mutableStateOf(0) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    val launchScan: (Uri) -> Unit = { uri ->
        scope.launch {
            scanning = true
            scanError = null
            try {
                val result = LedgerOcrEngine(context).scan(uri)
                pageConfidence = result.pageConfidence
                scanRows = result.rows.mapIndexed { index, row ->
                    ScanDraftRow(
                        id = index.toString() + "-" + UUID.randomUUID().toString(),
                        fullName = row.fullName,
                        phone = row.phone,
                        address = row.address,
                        amount = row.amount,
                        accumulated = row.accumulated,
                        required = row.required,
                        confidence = row.confidence,
                        selected = row.selectedByDefault
                    )
                }
            } catch (error: Exception) {
                scanError = error.message ?: "تعذّرت قراءة الصورة."
            } finally {
                pendingCameraFile?.delete()
                pendingCameraFile = null
                pendingCameraUri = null
                scanning = false
            }
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) launchScan(uri)
    }
    val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) launchScan(uri) else {
            pendingCameraFile?.delete()
            pendingCameraFile = null
            pendingCameraUri = null
        }
    }

    val visible = remember(records, query, filter) {
        records.filter { item ->
            val statusMatch = filter == "all" || item.status == filter
            val queryMatch = listOf(item.fullName, item.address, item.phone, item.required, item.notes)
                .joinToString(" ").contains(query.trim(), ignoreCase = true)
            statusMatch && queryMatch
        }
    }
    val activeCount = records.count { it.status == "active" }
    val totalAccumulated = records.sumOf { it.accumulated }

    fun importScannedRows() {
        val selected = scanRows.filter { it.selected }
        if (selected.isEmpty()) {
            scanError = "حدد السجلات التي تريد إضافتها أولاً."
            return
        }
        val prepared = mutableListOf<SubscriberEntity>()
        val knownPhones = records.map { normalizeLocalPhone(it.phone) }.filter { it.isNotBlank() }.toMutableSet()
        var duplicates = 0
        val now = System.currentTimeMillis()
        selected.forEach { row ->
            val name = row.fullName.trim()
            val phone = normalizeLocalPhone(row.phone)
            val amount = row.amount.trim().replace(',', '.').toDoubleOrNull()
            val accumulated = row.accumulated.trim().replace(',', '.').toDoubleOrNull()
            if (name.isBlank()) {
                scanError = "يوجد سجل محدد من دون اسم. أكمل الاسم قبل الحفظ."
                return
            }
            if (amount == null || amount < 0.0 || amount > 1_000_000_000_000.0 ||
                accumulated == null || kotlin.math.abs(accumulated) > 1_000_000_000_000.0
            ) {
                scanError = "راجع المبلغ والمتأخرات في السجل المحدد."
                return
            }
            if (phone.isNotBlank() && !knownPhones.add(phone)) {
                duplicates++
                return@forEach
            }
            prepared += SubscriberEntity(
                id = UUID.randomUUID().toString(),
                fullName = name.take(160),
                address = row.address.trim().take(500),
                phone = phone,
                amount = amount,
                accumulated = accumulated,
                status = row.status,
                required = row.required.trim().take(1200),
                notes = "",
                createdAt = now,
                updatedAt = now
            )
        }
        prepared.forEach(viewModel::save)
        scanSummary = "تمت إضافة " + prepared.size + " مشترك." +
            if (duplicates > 0) " تم تجاوز " + duplicates + " سجل مكرر." else ""
        scanRows = emptyList()
        scanError = null
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("سجل المشتركين", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("إدارة بيانات المشتركين", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 12.sp)
            }
            FloatingActionButton(
                onClick = { editing = SubscriberEntity(id = UUID.randomUUID().toString(), fullName = "") },
                containerColor = Forest, contentColor = Color.White, shape = RoundedCornerShape(16.dp)
            ) { Icon(Icons.Filled.Add, contentDescription = "إضافة مشترك") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Image, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text("اختيار صورة")
            }
            OutlinedButton(
                onClick = {
                    runCatching {
                        val directory = File(context.cacheDir, "subscriber-scans")
                        if (!directory.exists() && !directory.mkdirs()) error("تعذّر تجهيز مجلد الصور المؤقت.")
                        val file = File.createTempFile("native_ledger_", ".jpg", directory)
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                        pendingCameraFile = file
                        pendingCameraUri = uri
                        cameraPicker.launch(uri)
                    }.onFailure { scanError = it.message ?: "تعذّر فتح الكاميرا." }
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.PhotoCamera, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text("تصوير كشف")
            }
        }
        OutlinedButton(
            onClick = { csvLauncher.launch("Note-subscribers.csv") },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.FileDownload, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("تصدير سجل المشتركين CSV")
        }
        csvMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NativeSmallStat("عدد المشتركين", records.size.toString(), Modifier.weight(1f))
            NativeSmallStat("فعال", activeCount.toString(), Modifier.weight(1f))
            NativeSmallStat("المتراكم", formatAmount(totalAccumulated), Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text("ابحث بالاسم أو الجوال أو المنطقة") },
            singleLine = true, shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterChip(filter == "all", { filter = "all" }, label = { Text("الكل") })
            FilterChip(filter == "active", { filter = "active" }, label = { Text("فعال") })
            FilterChip(filter == "disconnected", { filter = "disconnected" }, label = { Text("مفصول") })
        }
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(if (records.isEmpty()) "لا يوجد مشتركون في السجل بعد." else "لا توجد نتائج مطابقة.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.id }) { subscriber ->
                    NativeSubscriberCard(
                        subscriber,
                        onCall = {
                            val phone = normalizeLocalPhone(subscriber.phone)
                            if (phone.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)))
                            }
                        },
                        onEdit = { editing = subscriber },
                        onDelete = { deleting = subscriber },
                        onToggleStatus = {
                            viewModel.save(subscriber.copy(status = if (subscriber.status == "active") "disconnected" else "active"))
                        }
                    )
                }
            }
        }
    }

    editing?.let { subscriber ->
        SubscriberEditorDialog(
            initial = subscriber, onDismiss = { editing = null },
            onSave = { viewModel.save(it); editing = null }
        )
    }
    deleting?.let { subscriber ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف المشترك؟") },
            text = { Text("سيتم حذف بيانات " + subscriber.fullName + " من هذا الجهاز.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(subscriber.id); deleting = null }) { Text("حذف", color = Danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } }
        )
    }
    if (scanning) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("جارٍ قراءة الكشف") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text("يتم تحليل الصورة على الجهاز.")
                }
            },
            confirmButton = {}
        )
    }
    scanError?.let { message ->
        AlertDialog(
            onDismissRequest = { scanError = null },
            title = { Text("مراجعة المسح") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { scanError = null }) { Text("حسناً") } }
        )
    }
    if (scanRows.isNotEmpty()) {
        LedgerScanReviewDialog(
            rows = scanRows,
            pageConfidence = pageConfidence,
            onRowsChanged = { scanRows = it },
            onDismiss = { scanRows = emptyList() },
            onImport = { importScannedRows() }
        )
    }
    scanSummary?.let { message ->
        AlertDialog(
            onDismissRequest = { scanSummary = null },
            title = { Text("اكتمل الاستيراد") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { scanSummary = null }) { Text("حسناً") } }
        )
    }
}

@Composable
private fun NativeSmallStat(label: String, value: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
        }
    }
}

@Composable
private fun NativeSubscriberCard(
    subscriber: SubscriberEntity,
    onCall: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleStatus: () -> Unit
) {
    val active = subscriber.status == "active"
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(19.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(subscriber.fullName, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    if (subscriber.address.isNotBlank()) Text(subscriber.address, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f), fontSize = 12.sp)
                }
                Surface(shape = RoundedCornerShape(50), color = (if (active) Forest else Danger).copy(alpha = .12f)) {
                    Text(
                        if (active) "فعال" else "مفصول",
                        color = if (active) Forest else Danger, fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NativeFact("رقم الجوال", subscriber.phone.ifBlank { "—" }, Modifier.weight(1f))
                NativeFact("المبلغ", formatAmount(subscriber.amount), Modifier.weight(1f))
                NativeFact("المتراكم", formatAmount(subscriber.accumulated), Modifier.weight(1f))
            }
            if (subscriber.required.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("المطلوب", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(subscriber.required, fontSize = 13.sp)
                }
            }
            if (subscriber.notes.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("ملاحظات", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f), fontSize = 12.sp)
                    Text(subscriber.notes, fontSize = 13.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                OutlinedButton(onCall, Modifier.weight(1f), enabled = subscriber.phone.isNotBlank()) {
                    Icon(Icons.Filled.Call, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("اتصال")
                }
                OutlinedButton(onEdit, Modifier.weight(1f)) {
                    Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("تعديل")
                }
                OutlinedButton(onToggleStatus, Modifier.weight(1f)) { Text(if (active) "فصل" else "تفعيل") }
                IconButton(onDelete) { Icon(Icons.Filled.Delete, "حذف", tint = Danger) }
            }
        }
    }
}

@Composable
private fun NativeFact(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SubscriberEditorDialog(initial: SubscriberEntity, onDismiss: () -> Unit, onSave: (SubscriberEntity) -> Unit) {
    var name by remember(initial.id) { mutableStateOf(initial.fullName) }
    var phone by remember(initial.id) { mutableStateOf(initial.phone) }
    var address by remember(initial.id) { mutableStateOf(initial.address) }
    var amount by remember(initial.id) { mutableStateOf(initial.amount.takeIf { it != 0.0 }?.let(::formatAmount).orEmpty()) }
    var accumulated by remember(initial.id) { mutableStateOf(initial.accumulated.takeIf { it != 0.0 }?.let(::formatAmount).orEmpty()) }
    var required by remember(initial.id) { mutableStateOf(initial.required) }
    var notes by remember(initial.id) { mutableStateOf(initial.notes) }
    var status by remember(initial.id) { mutableStateOf(initial.status) }
    var error by remember(initial.id) { mutableStateOf<String?>(null) }

    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.94f), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().fillMaxHeight(.92f).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(if (initial.fullName.isBlank()) "إضافة مشترك" else "تعديل بيانات المشترك", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(name, { name = it; error = null }, Modifier.fillMaxWidth(), label = { Text("الاسم الكامل") }, singleLine = true)
                OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("رقم الجوال") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("المنطقة / العنوان") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amount, { amount = it }, Modifier.weight(1f), label = { Text("المبلغ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(accumulated, { accumulated = it }, Modifier.weight(1f), label = { Text("المتراكم") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
                Text("حالة الاشتراك", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(status == "active", { status = "active" }, label = { Text("فعال") })
                    FilterChip(status == "disconnected", { status = "disconnected" }, label = { Text("مفصول") })
                }
                OutlinedTextField(required, { required = it }, Modifier.fillMaxWidth(), label = { Text("المطلوب") }, minLines = 2)
                OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("ملاحظات") }, minLines = 3)
                error?.let { Text(it, color = Danger, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val parsedAmount = amount.trim().replace(',', '.').toDoubleOrNull()
                            val parsedAccumulated = accumulated.trim().replace(',', '.').toDoubleOrNull()
                            when {
                                name.isBlank() -> error = "يرجى إدخال اسم المشترك."
                                parsedAmount == null || parsedAmount < 0.0 || parsedAmount > 1_000_000_000_000.0 -> error = "أدخل مبلغاً صحيحاً ضمن الحد المسموح."
                                parsedAccumulated == null || kotlin.math.abs(parsedAccumulated) > 1_000_000_000_000.0 -> error = "أدخل قيمة صحيحة للمتراكم ضمن الحد المسموح."
                                else -> onSave(initial.copy(
                                    fullName = name.trim(), phone = normalizeLocalPhone(phone.trim()), address = address.trim(),
                                    amount = parsedAmount, accumulated = parsedAccumulated,
                                    required = required.trim(), notes = notes.trim(), status = status,
                                    updatedAt = System.currentTimeMillis()
                                ))
                            }
                        },
                        Modifier.weight(1f)
                    ) { Text("حفظ") }
                    OutlinedButton(onDismiss, Modifier.weight(1f)) { Text("إلغاء") }
                }
            }
        }
    }
}


private fun calendarDayStart(timestamp: Long): Long =
    Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

private fun calendarMonthStart(timestamp: Long): Long =
    Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

@Composable
private fun NativeCalendarScreen(
    viewModel: NativeNotesViewModel,
    onOpenNote: (String) -> Unit
) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    var monthStart by rememberSaveable { mutableLongStateOf(calendarMonthStart(System.currentTimeMillis())) }
    var selectedDay by rememberSaveable { mutableLongStateOf(calendarDayStart(System.currentTimeMillis())) }
    val month = remember(monthStart) {
        Calendar.getInstance().apply { timeInMillis = monthStart }
    }
    val maxDays = month.getActualMaximum(Calendar.DAY_OF_MONTH)
    val leadingDays = (month.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY + 7) % 7
    val cells = remember(monthStart, maxDays, leadingDays) {
        (List(leadingDays) { 0 } + (1..maxDays).toList()).chunked(7)
    }
    val monthLabel = remember(monthStart) {
        SimpleDateFormat("MMMM yyyy", Locale("ar")).format(Date(monthStart))
    }
    val selectedLabel = remember(selectedDay) {
        SimpleDateFormat("EEEE، dd/MM/yyyy", Locale("ar")).format(Date(selectedDay))
    }
    val selectedNotes = remember(notes, selectedDay) {
        val nextDay = selectedDay + 24L * 60L * 60L * 1000L
        notes.filter { !it.deleted && it.createdAt >= selectedDay && it.createdAt < nextDay }
            .sortedByDescending { it.updatedAt }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("التقويم", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("تابع ملاحظاتك حسب الأيام", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
            }
            IconButton(onClick = { selectedDay = calendarDayStart(System.currentTimeMillis()); monthStart = calendarMonthStart(selectedDay) }) {
                Icon(Icons.Filled.Today, contentDescription = "اليوم")
            }
        }
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = monthStart
                            add(Calendar.MONTH, -1)
                        }
                        monthStart = calendarMonthStart(updated.timeInMillis)
                    }) { Icon(Icons.Filled.ChevronRight, "الشهر السابق") }
                    Text(monthLabel, Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = monthStart
                            add(Calendar.MONTH, 1)
                        }
                        monthStart = calendarMonthStart(updated.timeInMillis)
                    }) { Icon(Icons.Filled.ChevronLeft, "الشهر التالي") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf("أحد", "اثن", "ثلا", "أرب", "خمي", "جمع", "سبت").forEach { day ->
                        Text(
                            day,
                            Modifier.weight(1f),
                            fontSize = 10.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f)
                        )
                    }
                }
                cells.forEach { week ->
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        (week + List(7 - week.size) { 0 }).forEach { day ->
                            if (day == 0) {
                                Spacer(Modifier.weight(1f).height(44.dp))
                            } else {
                                val timestamp = Calendar.getInstance().apply {
                                    timeInMillis = monthStart
                                    set(Calendar.DAY_OF_MONTH, day)
                                }.let { calendarDayStart(it.timeInMillis) }
                                val hasNotes = notes.any { !it.deleted && calendarDayStart(it.createdAt) == timestamp }
                                val selected = selectedDay == timestamp
                                val today = calendarDayStart(System.currentTimeMillis()) == timestamp
                                Surface(
                                    modifier = Modifier.weight(1f).height(44.dp).clickable { selectedDay = timestamp },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                        else if (today) MaterialTheme.colorScheme.primary.copy(alpha = .10f)
                                        else Color.Transparent
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            day.toString(),
                                            fontWeight = if (selected || today) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (hasNotes) {
                                            Box(
                                                Modifier.padding(top = 2.dp).size(4.dp)
                                                    .background(
                                                        if (selected) MaterialTheme.colorScheme.onPrimary else Gold,
                                                        CircleShape
                                                    )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(selectedLabel, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(selectedNotes.size.toString() + " عناصر", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f), fontSize = 12.sp)
        }
        if (selectedNotes.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("لا توجد ملاحظات مسجلة لهذا اليوم.")
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(selectedNotes, key = { it.id }) { note ->
                    Card(
                        Modifier.fillMaxWidth().clickable { onOpenNote(note.id) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (note.locked) "ملاحظة محمية" else note.title.ifBlank { "بدون عنوان" },
                                    Modifier.weight(1f),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    when (note.kind) { "journal" -> "يوميات"; "tasks" -> "مهام"; else -> "ملاحظة" },
                                    color = Forest,
                                    fontSize = 11.sp
                                )
                            }
                            if (!note.locked && note.body.isNotBlank()) {
                                Text(note.body.take(140), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeNotesScreen(
    viewModel: NativeNotesViewModel,
    requestedNoteId: String?,
    onRequestedNoteHandled: () -> Unit,
    newNoteRequested: Boolean,
    onNewNoteHandled: () -> Unit,
    pinConfigured: Boolean,
    onVerifyPin: (String) -> NativePinCheck
) {
    val context = LocalContext.current
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    var pendingReminderNote by remember { mutableStateOf<NoteEntity?>(null) }
    var reminderNotice by remember { mutableStateOf<String?>(null) }
    fun notificationsAllowed(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    fun scheduleNativeReminder(note: NoteEntity) {
        NativeReminderScheduler.schedule(
            context, note.id, note.title.ifBlank { "نوتة" },
            note.body.ifBlank { note.tasksJson.take(120) },
            note.reminderAt, note.repeatRule
        )
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val pending = pendingReminderNote
        pendingReminderNote = null
        if (granted && pending != null) scheduleNativeReminder(pending)
        else if (!granted) reminderNotice = "لم يتم السماح بالإشعارات. لن تظهر التذكيرات حتى تفعيلها من إعدادات الجهاز."
    }
    LaunchedEffect(notes) {
        if (notificationsAllowed()) {
            notes.filter { !it.deleted && it.reminderAt > System.currentTimeMillis() }
                .forEach(::scheduleNativeReminder)
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var editing by remember { mutableStateOf<NoteEntity?>(null) }
    var deleting by remember { mutableStateOf<NoteEntity?>(null) }
    var lockedTarget by remember { mutableStateOf<NoteEntity?>(null) }
    var unlockPin by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(requestedNoteId) {
        if (!requestedNoteId.isNullOrBlank()) {
            val target = viewModel.findById(requestedNoteId)
            when {
                target == null || target.deleted -> Unit
                target.locked -> {
                    lockedTarget = target
                    unlockPin = ""
                    unlockError = null
                }
                else -> editing = target
            }
            onRequestedNoteHandled()
        }
    }
    LaunchedEffect(newNoteRequested) {
        if (newNoteRequested) {
            editing = NoteEntity(id = UUID.randomUUID().toString(), title = "")
            onNewNoteHandled()
        }
    }

    val visible = remember(notes, query, filter) {
        notes.filter { note ->
            val filterMatch = when (filter) {
                "notes" -> note.kind == "notes" && !note.archived && !note.deleted
                "journal" -> note.kind == "journal" && !note.archived && !note.deleted
                "tasks" -> note.kind == "tasks" && !note.archived && !note.deleted
                "pinned" -> note.pinned && !note.archived && !note.deleted
                "favorite" -> note.favorite && !note.archived && !note.deleted
                "archive" -> note.archived && !note.deleted
                "trash" -> note.deleted
                else -> !note.archived && !note.deleted
            }
            val queryMatch = if (note.locked) query.isBlank()
                else note.title.contains(query, true) || note.body.contains(query, true) || note.category.contains(query, true)
            filterMatch && queryMatch
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("الملاحظات والمهام", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("احفظ أفكارك ورتّب أعمالك", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 12.sp)
            }
            FloatingActionButton(
                onClick = { editing = NoteEntity(id = UUID.randomUUID().toString(), title = "") },
                containerColor = Forest, contentColor = Color.White, shape = RoundedCornerShape(16.dp)
            ) { Icon(Icons.Filled.Add, "ملاحظة جديدة") }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("ابحث في الملاحظات") },
            singleLine = true, shape = RoundedCornerShape(16.dp)
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "all" to "الكل", "notes" to "ملاحظات", "journal" to "يومياتي",
                "tasks" to "مهام", "pinned" to "مثبتة", "favorite" to "مفضلة",
                "archive" to "الأرشيف", "trash" to "المحذوفات"
            ).forEach { (key, label) ->
                FilterChip(filter == key, { filter = key }, label = { Text(label) })
            }
        }
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(when (filter) {
                    "archive" -> "الأرشيف فارغ."
                    "trash" -> "سلة المحذوفات فارغة."
                    else -> "لا توجد ملاحظات بعد."
                })
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(visible, key = { it.id }) { note ->
                    Card(
                        Modifier.fillMaxWidth().clickable {
                            if (note.locked) {
                                lockedTarget = note
                                unlockPin = ""
                                unlockError = null
                            } else editing = note
                        },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = nativeNoteColor(note.noteColor, MaterialTheme.colorScheme.surface)
                        )
                    ) {
                        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (note.locked) "ملاحظة محمية" else note.title.ifBlank { "بدون عنوان" },
                                    Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp
                                )
                                Text(
                                    if (note.locked) "مقفلة" else when (note.kind) {
                                        "journal" -> "يوميات"
                                        "tasks" -> "مهام"
                                        else -> "ملاحظة"
                                    },
                                    color = Forest, fontSize = 11.sp
                                )
                            }
                            if (!note.locked && note.kind == "tasks") {
                                val tasks = parseNativeTasks(note.tasksJson)
                                Text(
                                    tasks.count { it.done }.toString() + " / " + tasks.size + " مهام مكتملة",
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
                                    fontSize = 12.sp
                                )
                            } else if (!note.locked && note.body.isNotBlank()) {
                                Text(note.body.take(180), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f), fontSize = 13.sp)
                            }
                            if (!note.locked) {
                                val imageCount = NativeImageAttachments.parse(note.imagesJson).size
                                val audioCount = NativeAudioAttachments.parse(note.audioJson).size
                                if (imageCount > 0 || audioCount > 0) {
                                    Text(
                                        listOfNotNull(
                                            if (imageCount > 0) "$imageCount صور" else null,
                                            if (audioCount > 0) "$audioCount تسجيلات صوتية" else null
                                        ).joinToString(" · "),
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                            if (note.pinned || note.favorite) {
                                Text(
                                    listOfNotNull(if (note.pinned) "مثبتة" else null, if (note.favorite) "مفضلة" else null).joinToString(" · "),
                                    color = Gold, fontSize = 10.sp
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val reminderLabel = if (note.reminderAt > System.currentTimeMillis()) " · تذكير" else ""
                                Text(
                                    formatDate(note.updatedAt) + reminderLabel,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f),
                                    fontSize = 10.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!note.locked && note.deleted) {
                                    TextButton(onClick = {
                                        viewModel.save(note.copy(deleted = false, updatedAt = System.currentTimeMillis()))
                                    }) { Text("استعادة") }
                                    IconButton(onClick = { deleting = note }) {
                                        Icon(Icons.Filled.DeleteForever, "حذف نهائي", tint = Danger)
                                    }
                                } else if (!note.locked) {
                                    IconButton(onClick = {
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, note.title.ifBlank { "نوتة" })
                                            putExtra(Intent.EXTRA_TEXT, buildString {
                                                if (note.title.isNotBlank()) append(note.title.trim()).append("\n\n")
                                                if (note.category.isNotBlank()) append(note.category.trim()).append("\n")
                                                append(note.body)
                                                if (note.kind == "tasks") {
                                                    val tasksText = parseNativeTasks(note.tasksJson)
                                                        .joinToString("\n") { (if (it.done) "✓ " else "□ ") + it.text }
                                                    if (tasksText.isNotBlank()) append("\n\n").append(tasksText)
                                                }
                                            })
                                        }
                                        runCatching { context.startActivity(Intent.createChooser(send, "مشاركة الملاحظة")) }
                                    }) {
                                        Icon(Icons.Filled.Share, "مشاركة الملاحظة")
                                    }
                                    IconButton(onClick = { viewModel.save(note.copy(favorite = !note.favorite)) }) {
                                        Icon(
                                            if (note.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                            "المفضلة",
                                            tint = if (note.favorite) Danger else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    IconButton(onClick = { viewModel.save(note.copy(pinned = !note.pinned)) }) {
                                        Icon(
                                            Icons.Filled.PushPin,
                                            "تثبيت",
                                            tint = if (note.pinned) Gold else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    TextButton(onClick = {
                                        viewModel.save(note.copy(archived = !note.archived, updatedAt = System.currentTimeMillis()))
                                    }) { Text(if (note.archived) "إلغاء الأرشفة" else "أرشفة") }
                                    IconButton(onClick = {
                                        NativeReminderScheduler.cancel(context, note.id)
                                        viewModel.save(note.copy(deleted = true, updatedAt = System.currentTimeMillis()))
                                    }) {
                                        Icon(Icons.Filled.Delete, "نقل لسلة المحذوفات", tint = Danger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { note ->
        NoteEditorDialog(
            initial = note,
            pinConfigured = pinConfigured,
            onDismiss = { editing = null },
            onSave = { saved ->
                viewModel.save(saved)
                if (saved.reminderAt > System.currentTimeMillis()) {
                    if (notificationsAllowed()) scheduleNativeReminder(saved)
                    else if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingReminderNote = saved
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else reminderNotice = "فعّل الإشعارات من إعدادات الجهاز لتلقي التذكيرات."
                } else NativeReminderScheduler.cancel(context, saved.id)
                editing = null
            }
        )
    }
    reminderNotice?.let { message ->
        AlertDialog(
            onDismissRequest = { reminderNotice = null },
            title = { Text("تنبيه التذكيرات") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { reminderNotice = null }) { Text("حسناً") } }
        )
    }
    deleting?.let { note ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف الملاحظة نهائياً؟") },
            text = { Text("لن تتمكن من استعادة هذه الملاحظة بعد الحذف النهائي.") },
            confirmButton = {
                TextButton(onClick = {
                    NativeReminderScheduler.cancel(context, note.id)
                    viewModel.delete(note.id)
                    deleting = null
                }) { Text("حذف نهائي", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } }
        )
    }
    lockedTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { lockedTarget = null },
            title = { Text("ملاحظة محمية") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("أدخل رمز قفل التطبيق لفتح هذه الملاحظة.")
                    if (!pinConfigured) {
                        Text("لا يوجد رمز PIN مفعّل على هذا الجهاز.", color = Danger)
                    } else {
                        OutlinedTextField(
                            value = unlockPin,
                            onValueChange = { unlockPin = it.filter(Char::isDigit).take(12); unlockError = null },
                            label = { Text("رمز PIN") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                    }
                    unlockError?.let { Text(it, color = Danger, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pinConfigured && unlockPin.length in 4..12,
                    onClick = {
                        val result = onVerifyPin(unlockPin)
                        if (result.accepted) {
                            editing = target
                            lockedTarget = null
                            unlockPin = ""
                        } else {
                            unlockError = if (result.blockedUntil > System.currentTimeMillis()) "تم إيقاف المحاولات مؤقتاً." else "الرمز غير صحيح."
                            unlockPin = ""
                        }
                    }
                ) { Text("فتح الملاحظة") }
            },
            dismissButton = { TextButton(onClick = { lockedTarget = null }) { Text("إلغاء") } }
        )
    }
}


@Composable
private fun NoteEditorDialog(initial: NoteEntity, pinConfigured: Boolean, onDismiss: () -> Unit, onSave: (NoteEntity) -> Unit) {
    val context = LocalContext.current
    val editorScope = rememberCoroutineScope()
    var title by remember(initial.id) { mutableStateOf(initial.title) }
    val attachedImages = remember(initial.id) {
        mutableStateListOf<String>().apply { addAll(NativeImageAttachments.parse(initial.imagesJson)) }
    }
    val attachedAudio = remember(initial.id) {
        mutableStateListOf<String>().apply { addAll(NativeAudioAttachments.parse(initial.audioJson)) }
    }
    var mediaRecorder by remember(initial.id) { mutableStateOf<MediaRecorder?>(null) }
    var audioTempFile by remember(initial.id) { mutableStateOf<File?>(null) }
    var recording by remember(initial.id) { mutableStateOf(false) }
    var activeAudioPlayer by remember(initial.id) { mutableStateOf<MediaPlayer?>(null) }
    var audioPlaybackFile by remember(initial.id) { mutableStateOf<File?>(null) }
    var attachmentBusy by remember(initial.id) { mutableStateOf(false) }
    var attachmentMessage by remember(initial.id) { mutableStateOf<String?>(null) }
    var body by remember(initial.id) { mutableStateOf(initial.body) }
    var category by remember(initial.id) { mutableStateOf(initial.category) }
    var kind by remember(initial.id) { mutableStateOf(initial.kind) }
    var priority by remember(initial.id) { mutableStateOf(initial.priority) }
    var noteColor by remember(initial.id) { mutableStateOf(initial.noteColor) }
    var templateApplied by remember(initial.id) { mutableStateOf(false) }
    var reminderAt by remember(initial.id) { mutableLongStateOf(initial.reminderAt) }
    var repeatRule by remember(initial.id) { mutableStateOf(initial.repeatRule) }
    var pinned by remember(initial.id) { mutableStateOf(initial.pinned) }
    var favorite by remember(initial.id) { mutableStateOf(initial.favorite) }
    var locked by remember(initial.id) { mutableStateOf(initial.locked && pinConfigured) }
    var taskInput by remember(initial.id) { mutableStateOf("") }
    val taskItems = remember(initial.id) {
        mutableStateListOf<NativeTaskDraft>().apply { addAll(parseNativeTasks(initial.tasksJson)) }
    }
    var error by remember(initial.id) { mutableStateOf(false) }
    var pdfBusy by remember(initial.id) { mutableStateOf(false) }
    var pdfMessage by remember(initial.id) { mutableStateOf<String?>(null) }
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destination ->
        if (destination != null) {
            editorScope.launch {
                pdfBusy = true
                pdfMessage = null
                val exportedBody = buildString {
                    if (kind == "tasks") {
                        taskItems.forEach { append(if (it.done) "✓ " else "□ ").append(it.text).append("\\n") }
                    } else append(body)
                    if (attachedImages.isNotEmpty()) append("\\n\\nالصور المرفقة: ").append(attachedImages.size)
                    if (attachedAudio.isNotEmpty()) append("\\nالتسجيلات الصوتية: ").append(attachedAudio.size)
                }
                runCatching {
                    NativePdfExporter.exportText(
                        context,
                        destination,
                        title.ifBlank { "ملاحظة من نوتة" },
                        exportedBody,
                        category.ifBlank { "تصدير من نوتة" }
                    )
                }.onSuccess {
                    pdfMessage = "تم حفظ ملف PDF."
                }.onFailure {
                    pdfMessage = it.message ?: "تعذّر تصدير الملاحظة."
                }
                pdfBusy = false
            }
        }
    }

    fun addImage(uri: Uri) {
        if (attachedImages.size >= 8) {
            attachmentMessage = "يمكن إرفاق 8 صور فقط لكل ملاحظة."
            return
        }
        editorScope.launch {
            attachmentBusy = true
            attachmentMessage = null
            runCatching { NativeImageAttachments.fromUri(context, uri) }
                .onSuccess { encoded ->
                    if (attachedImages.size < 8) attachedImages.add(encoded)
                }
                .onFailure { attachmentMessage = it.message ?: "تعذّر إضافة الصورة." }
            attachmentBusy = false
        }
    }

    fun finishAudioRecording() {
        val recorder = mediaRecorder
        val file = audioTempFile
        mediaRecorder = null
        recording = false
        if (recorder != null) {
            runCatching { recorder.stop() }
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
        }
        if (file != null && file.exists()) {
            editorScope.launch {
                attachmentBusy = true
                runCatching { NativeAudioAttachments.encodeRecording(file) }
                    .onSuccess { encoded ->
                        if (attachedAudio.size < 4) attachedAudio.add(encoded)
                        else attachmentMessage = "يمكن إرفاق 4 تسجيلات صوتية فقط."
                    }
                    .onFailure { attachmentMessage = it.message ?: "تعذّر حفظ التسجيل." }
                file.delete()
                audioTempFile = null
                attachmentBusy = false
            }
        }
    }

    fun playAttachedAudio(dataUrl: String) {
        runCatching {
            activeAudioPlayer?.let { player ->
                runCatching { player.stop() }
                player.release()
            }
            audioPlaybackFile?.delete()
            val marker = dataUrl.indexOf(',')
            require(marker > 0) { "ملف التسجيل غير صالح." }
            val bytes = Base64.decode(dataUrl.substring(marker + 1), Base64.DEFAULT)
            val directory = File(context.cacheDir, "native-note-audio-playback")
            if (!directory.exists() && !directory.mkdirs()) error("تعذّر تجهيز تشغيل التسجيل.")
            val file = File.createTempFile("note_play_", ".mp4", directory)
            file.writeBytes(bytes)
            val player = MediaPlayer()
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener { it.start() }
            player.setOnCompletionListener {
                it.release()
                if (activeAudioPlayer === it) activeAudioPlayer = null
                file.delete()
                if (audioPlaybackFile == file) audioPlaybackFile = null
            }
            player.setOnErrorListener { it, _, _ ->
                it.release()
                if (activeAudioPlayer === it) activeAudioPlayer = null
                file.delete()
                if (audioPlaybackFile == file) audioPlaybackFile = null
                true
            }
            audioPlaybackFile = file
            activeAudioPlayer = player
            player.prepareAsync()
        }.onFailure { attachmentMessage = it.message ?: "تعذّر تشغيل التسجيل." }
    }

    fun beginAudioRecording() {
        if (attachedAudio.size >= 4) {
            attachmentMessage = "وصلت إلى الحد الأقصى للتسجيلات الصوتية."
            return
        }
        runCatching {
            val directory = File(context.cacheDir, "native-note-audio")
            if (!directory.exists() && !directory.mkdirs()) error("تعذّر تجهيز مجلد التسجيل.")
            val file = File.createTempFile("note_audio_", ".mp4", directory)
            val recorder = NativeAudioAttachments.createRecorder(context, file)
            audioTempFile = file
            mediaRecorder = recorder
            recording = true
            attachmentMessage = null
        }.onFailure {
            audioTempFile?.delete()
            audioTempFile = null
            mediaRecorder = null
            recording = false
            attachmentMessage = it.message ?: "تعذّر بدء التسجيل."
        }
    }

    val galleryImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) addImage(uri)
    }
    var cameraImageUri by remember(initial.id) { mutableStateOf<Uri?>(null) }
    var cameraImageFile by remember(initial.id) { mutableStateOf<File?>(null) }
    val cameraImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = cameraImageUri
        if (success && uri != null) addImage(uri)
        else cameraImageFile?.delete()
        cameraImageUri = null
        cameraImageFile = null
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginAudioRecording()
        else attachmentMessage = "يلزم السماح بالميكروفون لإضافة تسجيل صوتي."
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) body = listOf(body.trim(), spoken).filter { it.isNotBlank() }.joinToString("\n")
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, initial.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && recording) finishAudioRecording()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mediaRecorder?.let { active ->
                runCatching { active.stop() }
                runCatching { active.reset() }
                runCatching { active.release() }
            }
            activeAudioPlayer?.let { player ->
                runCatching { player.stop() }
                runCatching { player.release() }
            }
            audioPlaybackFile?.delete()
            audioTempFile?.delete()
            cameraImageFile?.delete()
        }
    }

    fun chooseReminderDate() {
        val calendar = Calendar.getInstance().apply {
            if (reminderAt > System.currentTimeMillis()) timeInMillis = reminderAt
        }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val selected = Calendar.getInstance().apply {
                    timeInMillis = reminderAt.takeIf { it > System.currentTimeMillis() } ?: System.currentTimeMillis()
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, day)
                }
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        selected.set(Calendar.HOUR_OF_DAY, hour)
                        selected.set(Calendar.MINUTE, minute)
                        selected.set(Calendar.SECOND, 0)
                        selected.set(Calendar.MILLISECOND, 0)
                        reminderAt = selected.timeInMillis
                    },
                    selected.get(Calendar.HOUR_OF_DAY),
                    selected.get(Calendar.MINUTE),
                    true
                ).show()
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).apply { datePicker.minDate = System.currentTimeMillis() }.show()
    }

    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.94f), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().fillMaxHeight(.92f).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Text(if (initial.title.isBlank()) "ملاحظة جديدة" else "تعديل الملاحظة", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                if (!templateApplied && initial.title.isBlank() && initial.body.isBlank() && taskItems.isEmpty()) {
                    Text("قوالب سريعة", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(false, {
                            val date = SimpleDateFormat("yyyy/MM/dd", Locale("ar")).format(Date())
                            title = "يوميات $date"
                            category = "يوميات"
                            kind = "journal"
                            body = "كيف كان يومك؟\\n\\nأهم ما حدث اليوم:\\n\\nأفكار وملاحظات:\\n\\nشيء أريد تذكره:"
                            templateApplied = true
                        }, label = { Text("يوميات") })
                        FilterChip(false, {
                            title = "محضر اجتماع"
                            category = "اجتماعات"
                            body = "التاريخ والوقت:\\n\\nالحضور:\\n\\nالمواضيع المطروحة:\\n\\nالقرارات:\\n\\nالمهام والمتابعة:"
                            templateApplied = true
                        }, label = { Text("اجتماع") })
                        FilterChip(false, {
                            title = "ملاحظات دراسة"
                            category = "دراسة"
                            body = "المادة أو الموضوع:\\n\\nالنقاط الرئيسية:\\n\\nمصطلحات مهمة:\\n\\nأسئلة للمراجعة:"
                            templateApplied = true
                        }, label = { Text("دراسة") })
                        FilterChip(false, {
                            title = "دفتر أفكار"
                            category = "أفكار"
                            body = "الفكرة:\\n\\nالتفاصيل:\\n\\nما الذي أحتاجه لتنفيذها؟\\n\\nملاحظات إضافية:"
                            templateApplied = true
                        }, label = { Text("أفكار") })
                        FilterChip(false, {
                            title = "قائمة مهام"
                            category = "مهام"
                            kind = "tasks"
                            templateApplied = true
                        }, label = { Text("مهام") })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(kind == "notes", { kind = "notes" }, label = { Text("ملاحظة") })
                    FilterChip(kind == "journal", { kind = "journal" }, label = { Text("يوميات") })
                    FilterChip(kind == "tasks", { kind = "tasks" }, label = { Text("مهام") })
                }
                OutlinedTextField(title, { title = it; error = false }, Modifier.fillMaxWidth(), label = { Text("العنوان") }, singleLine = true)
                OutlinedTextField(category, { category = it }, Modifier.fillMaxWidth(), label = { Text("التصنيف") }, singleLine = true)
                Text("الأولوية", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("low" to "منخفضة", "normal" to "عادية", "high" to "عالية").forEach { (key, label) ->
                        FilterChip(priority == key, { priority = key }, label = { Text(label) })
                    }
                }
                Text("لون الملاحظة", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "" to "افتراضي",
                        "#F6EDCF" to "ذهبي",
                        "#DDEFE2" to "أخضر",
                        "#DFEAFB" to "أزرق",
                        "#F5E1E6" to "وردي"
                    ).forEach { (hex, label) ->
                        FilterChip(noteColor == hex, { noteColor = hex }, label = { Text(label) })
                    }
                }
                if (kind != "tasks") {
                    OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth().height(230.dp), label = { Text("المحتوى") })
                } else {
                    Text("قائمة المهام", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = taskInput,
                            onValueChange = { taskInput = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("مهمة جديدة") },
                            singleLine = true
                        )
                        IconButton(onClick = {
                            if (taskInput.isNotBlank()) {
                                taskItems.add(NativeTaskDraft(taskInput.trim(), false))
                                taskInput = ""
                            }
                        }) { Icon(Icons.Filled.Add, contentDescription = "إضافة مهمة", tint = Forest) }
                    }
                    taskItems.forEachIndexed { index, task ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = task.done,
                                onCheckedChange = { checked -> taskItems[index] = task.copy(done = checked) }
                            )
                            Text(
                                task.text,
                                modifier = Modifier.weight(1f),
                                color = if (task.done) MaterialTheme.colorScheme.onSurface.copy(alpha = .55f) else MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(onClick = { taskItems.removeAt(index) }) {
                                Icon(Icons.Filled.Close, contentDescription = "حذف المهمة", tint = Danger)
                            }
                        }
                    }
                    if (taskItems.isEmpty()) Text("أضف المهام إلى القائمة.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f), fontSize = 12.sp)
                }
                HorizontalDivider()
                Text("الصور المرفقة (" + attachedImages.size + "/8)", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedButton(
                        onClick = { galleryImageLauncher.launch("image/*") },
                        enabled = !attachmentBusy && attachedImages.size < 8,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Image, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("المعرض")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val folder = File(context.cacheDir, "native-note-images")
                                if (!folder.exists() && !folder.mkdirs()) error("تعذّر تجهيز مجلد الصور.")
                                val file = File.createTempFile("note_attachment_", ".jpg", folder)
                                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                                cameraImageFile = file
                                cameraImageUri = uri
                                cameraImageLauncher.launch(uri)
                            }.onFailure { attachmentMessage = it.message ?: "تعذّر فتح الكاميرا." }
                        },
                        enabled = !attachmentBusy && attachedImages.size < 8,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.PhotoCamera, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تصوير")
                    }
                }
                if (attachedImages.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(attachedImages) { encoded ->
                            val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = encoded) {
                                value = NativeImageAttachments.thumbnail(context, encoded, 220)
                            }
                            Box {
                                if (thumbnail != null) {
                                    Image(
                                        bitmap = thumbnail!!.asImageBitmap(),
                                        contentDescription = "صورة مرفقة",
                                        modifier = Modifier.size(92.dp).clip(RoundedCornerShape(13.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Surface(
                                        modifier = Modifier.size(92.dp),
                                        shape = RoundedCornerShape(13.dp),
                                        color = MaterialTheme.colorScheme.background
                                    ) { Box(contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.size(18.dp)) } }
                                }
                                IconButton(
                                    onClick = { attachedImages.remove(encoded) },
                                    modifier = Modifier.align(Alignment.TopEnd).size(28.dp)
                                ) { Icon(Icons.Filled.Close, "حذف الصورة", tint = Danger) }
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("التسجيلات الصوتية (" + attachedAudio.size + "/4)", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (recording) finishAudioRecording()
                            else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginAudioRecording()
                            else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        enabled = !attachmentBusy && attachedAudio.size < 4 || recording,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (recording) "إيقاف التسجيل" else "تسجيل صوتي")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "إملاء الملاحظة")
                                }
                                speechLauncher.launch(intent)
                            }.onFailure { attachmentMessage = "خدمة الإملاء الصوتي غير متاحة على هذا الجهاز." }
                        },
                        enabled = !recording && !attachmentBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.RecordVoiceOver, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("إملاء صوتي")
                    }
                }
                if (recording) {
                    Text("جارٍ التسجيل… اضغط إيقاف لحفظ الملف.", color = Danger, fontSize = 12.sp)
                }
                attachedAudio.forEachIndexed { index, encoded ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AudioFile, null, tint = Forest)
                        Text("تسجيل صوتي " + (index + 1), Modifier.weight(1f), fontSize = 13.sp)
                        IconButton(onClick = { playAttachedAudio(encoded) }) {
                            Icon(Icons.Filled.PlayArrow, "تشغيل التسجيل", tint = Forest)
                        }
                        IconButton(onClick = { attachedAudio.removeAt(index) }) {
                            Icon(Icons.Filled.Close, "حذف التسجيل", tint = Danger)
                        }
                    }
                }
                if (attachmentBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("جارٍ تجهيز المرفق على الجهاز...", fontSize = 12.sp)
                    }
                }
                attachmentMessage?.let { Text(it, color = Danger, fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { pdfLauncher.launch((title.ifBlank { "Note" }) + ".pdf") },
                    enabled = !pdfBusy && !recording && !attachmentBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Description, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (pdfBusy) "جارٍ تجهيز PDF..." else "تصدير الملاحظة PDF")
                }
                pdfMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(pinned, { pinned = !pinned }, label = { Text("تثبيت") })
                    FilterChip(favorite, { favorite = !favorite }, label = { Text("مفضلة") })
                    FilterChip(
                        locked,
                        { locked = !locked },
                        enabled = pinConfigured,
                        label = { Text("قفل") }
                    )
                }
                if (!pinConfigured) {
                    Text("يمكنك تفعيل قفل الملاحظة بعد تعيين رمز PIN من الإعدادات.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f), fontSize = 11.sp)
                }
                HorizontalDivider()
                Text("التذكير", fontWeight = FontWeight.Bold)
                Text(
                    if (reminderAt > System.currentTimeMillis()) formatReminderDate(reminderAt) else "لا يوجد تذكير مضبوط",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .68f),
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedButton(onClick = { chooseReminderDate() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.NotificationsActive, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("تحديد موعد")
                    }
                    OutlinedButton(
                        onClick = { reminderAt = 0L; repeatRule = "none" },
                        modifier = Modifier.weight(1f),
                        enabled = reminderAt > 0L
                    ) { Text("إلغاء التذكير") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    FilterChip(repeatRule == "none", { repeatRule = "none" }, label = { Text("مرة واحدة") })
                    FilterChip(repeatRule == "daily", { repeatRule = "daily" }, label = { Text("يومي") })
                    FilterChip(repeatRule == "weekly", { repeatRule = "weekly" }, label = { Text("أسبوعي") })
                    FilterChip(repeatRule == "monthly", { repeatRule = "monthly" }, label = { Text("شهري") })
                }
                if (error) Text("اكتب عنواناً أو محتوى للملاحظة.", color = Danger, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (title.isBlank() && body.isBlank() && taskItems.isEmpty() &&
                            attachedImages.isEmpty() && attachedAudio.isEmpty()
                        ) error = true
                        else {
                            val safeReminder = reminderAt.takeIf { it > System.currentTimeMillis() } ?: 0L
                            onSave(initial.copy(
                                title = title.trim(),
                                body = body,
                                category = category.trim(),
                                kind = kind,
                                priority = priority,
                                noteColor = noteColor,
                                tasksJson = encodeNativeTasks(taskItems),
                                imagesJson = NativeImageAttachments.encode(attachedImages),
                                audioJson = NativeAudioAttachments.encode(attachedAudio),
                                pinned = pinned,
                                favorite = favorite,
                                locked = locked && pinConfigured,
                                reminderAt = safeReminder,
                                repeatRule = if (safeReminder > 0L) repeatRule else "none"
                            ))
                        }
                    }, Modifier.weight(1f), enabled = !recording && !attachmentBusy) { Text("حفظ") }
                    OutlinedButton(onDismiss, Modifier.weight(1f)) { Text("إلغاء") }
                }
            }
        }
    }
}



private data class NativeNotebookPageDraft(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long
)

private fun parseNativeNotebookPages(raw: String): List<NativeNotebookPageDraft> = runCatching {
    val json = JSONArray(raw)
    buildList {
        for (index in 0 until json.length()) {
            val page = json.optJSONObject(index) ?: continue
            add(
                NativeNotebookPageDraft(
                    id = page.optString("id").ifBlank { UUID.randomUUID().toString() },
                    title = page.optString("title").take(160),
                    body = page.optString("body").take(250_000),
                    createdAt = page.optLong("created").takeIf { it > 0L } ?: System.currentTimeMillis(),
                    updatedAt = page.optLong("updated").takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            )
        }
    }.take(1000)
}.getOrDefault(emptyList())

private fun encodeNativeNotebookPages(pages: List<NativeNotebookPageDraft>): String =
    JSONArray().apply {
        pages.take(1000).forEach { page ->
            put(
                JSONObject()
                    .put("id", page.id)
                    .put("title", page.title.take(160))
                    .put("body", page.body.take(250_000))
                    .put("created", page.createdAt)
                    .put("updated", page.updatedAt)
            )
        }
    }.toString()

@Composable
private fun NativeNotebooksScreen(viewModel: NativeNotebooksViewModel) {
    val notebooks by viewModel.notebooks.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<NotebookEntity?>(null) }
    var deleting by remember { mutableStateOf<NotebookEntity?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("دفاتري", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("دفاتر متعددة وصفحات مرتبة", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 12.sp)
            }
            FloatingActionButton(
                onClick = {
                    val now = System.currentTimeMillis()
                    editing = NotebookEntity(UUID.randomUUID().toString(), "", now, now, "[]")
                },
                containerColor = Forest,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp)
            ) { Icon(Icons.Filled.Add, "دفتر جديد") }
        }
        if (notebooks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("لا توجد دفاتر بعد.")
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(notebooks, key = { it.id }) { notebook ->
                    val pageCount = remember(notebook.pagesJson) { parseNativeNotebookPages(notebook.pagesJson).size }
                    Card(
                        Modifier.fillMaxWidth().clickable { editing = notebook },
                        shape = RoundedCornerShape(19.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = RoundedCornerShape(14.dp), color = Forest.copy(alpha = .10f)) {
                                Icon(Icons.Filled.MenuBook, null, tint = Forest, modifier = Modifier.padding(13.dp).size(25.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(notebook.title.ifBlank { "دفتر بدون اسم" }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text("$pageCount صفحات", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 12.sp)
                            }
                            IconButton(onClick = { deleting = notebook }) {
                                Icon(Icons.Filled.Delete, "حذف الدفتر", tint = Danger)
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { notebook ->
        NativeNotebookEditorDialog(
            initial = notebook,
            onDismiss = { editing = null },
            onSave = { viewModel.save(it); editing = null }
        )
    }
    deleting?.let { notebook ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف الدفتر؟") },
            text = { Text("سيتم حذف الدفتر وجميع صفحاته من قاعدة البيانات الأصلية.") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(notebook.id); deleting = null }) {
                    Text("حذف", color = Danger)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun NativeNotebookEditorDialog(
    initial: NotebookEntity,
    onDismiss: () -> Unit,
    onSave: (NotebookEntity) -> Unit
) {
    val context = LocalContext.current
    var title by remember(initial.id) { mutableStateOf(initial.title) }
    val pages = remember(initial.id) {
        mutableStateListOf<NativeNotebookPageDraft>().apply {
            addAll(parseNativeNotebookPages(initial.pagesJson))
        }
    }
    val pdfScope = rememberCoroutineScope()
    var pdfBusy by remember(initial.id) { mutableStateOf(false) }
    var pdfMessage by remember(initial.id) { mutableStateOf<String?>(null) }
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destination ->
        if (destination != null) {
            pdfScope.launch {
                pdfBusy = true
                pdfMessage = null
                val exportedBody = pages.mapIndexed { index, page ->
                    "صفحة " + (index + 1) + ": " + page.title + "\\n\\n" + page.body
                }.joinToString("\\n\\n------------------------------\\n\\n")
                runCatching {
                    NativePdfExporter.exportText(
                        context, destination, title.ifBlank { "دفتر نوتة" },
                        exportedBody, pages.size.toString() + " صفحات"
                    )
                }.onSuccess {
                    pdfMessage = "تم حفظ الدفتر PDF."
                }.onFailure {
                    pdfMessage = it.message ?: "تعذّر تصدير الدفتر."
                }
                pdfBusy = false
            }
        }
    }
    var error by remember(initial.id) { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(.96f).fillMaxHeight(.92f),
            shape = RoundedCornerShape(23.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxSize().padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(if (initial.title.isBlank()) "دفتر جديد" else "تعديل الدفتر", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("اسم الدفتر") },
                    singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الصفحات (" + pages.size + ")", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        val now = System.currentTimeMillis()
                        pages.add(NativeNotebookPageDraft(UUID.randomUUID().toString(), "", "", now, now))
                    }) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("صفحة جديدة")
                    }
                }
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    items(pages, key = { it.id }) { page ->
                        val pageIndex = pages.indexOfFirst { it.id == page.id }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("صفحة " + (pageIndex + 1), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = { pages.removeAll { it.id == page.id } },
                                        enabled = pages.size > 1
                                    ) { Icon(Icons.Filled.Delete, "حذف الصفحة", tint = Danger) }
                                }
                                OutlinedTextField(
                                    value = page.title,
                                    onValueChange = { value ->
                                        pages[pageIndex] = page.copy(title = value, updatedAt = System.currentTimeMillis())
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("عنوان الصفحة") },
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = page.body,
                                    onValueChange = { value ->
                                        pages[pageIndex] = page.copy(body = value, updatedAt = System.currentTimeMillis())
                                    },
                                    modifier = Modifier.fillMaxWidth().height(150.dp),
                                    label = { Text("محتوى الصفحة") }
                                )
                            }
                        }
                    }
                }
                error?.let { Text(it, color = Danger, fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { pdfLauncher.launch((title.ifBlank { "Notebook" }) + ".pdf") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !pdfBusy && title.isNotBlank() && pages.isNotEmpty()
                ) {
                    Icon(Icons.Filled.Description, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (pdfBusy) "جارٍ تجهيز PDF..." else "تصدير الدفتر PDF")
                }
                pdfMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                OutlinedButton(
                    onClick = {
                        val content = buildString {
                            append(title.ifBlank { "دفتر" }).append("\n\n")
                            pages.forEachIndexed { index, page ->
                                append("صفحة ").append(index + 1).append(": ")
                                    .append(page.title).append("\n")
                                append(page.body).append("\n\n")
                            }
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "دفتر نوتة" })
                            putExtra(Intent.EXTRA_TEXT, content)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, "مشاركة الدفتر")) }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("مشاركة الدفتر")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (title.isBlank()) error = "أدخل اسم الدفتر."
                            else if (pages.isEmpty()) error = "يجب أن يحتوي الدفتر على صفحة واحدة على الأقل."
                            else onSave(initial.copy(title = title.trim(), pagesJson = encodeNativeNotebookPages(pages)))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("حفظ الدفتر") }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("إلغاء") }
                }
            }
        }
    }
}

@Composable
private fun LedgerScanReviewDialog(
    rows: List<ScanDraftRow>,
    pageConfidence: Int,
    onRowsChanged: (List<ScanDraftRow>) -> Unit,
    onDismiss: () -> Unit,
    onImport: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(.97f).fillMaxHeight(.94f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("مراجعة الكشف", fontWeight = FontWeight.Bold, fontSize = 21.sp)
                        Text(
                            "ثقة قراءة الصفحة: " + pageConfidence + "% · الملاحظات المكتوبة بالقلم مستبعدة",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f),
                            fontSize = 11.sp
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("إغلاق") }
                }
                Text(
                    "راجع كل صف. السجلات التي ينقصها رقم الجوال أو كانت قراءتها ضعيفة غير محددة تلقائياً.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    items(rows, key = { it.id }) { row ->
                        LedgerCandidateReviewCard(row) { changed ->
                            onRowsChanged(rows.map { if (it.id == changed.id) changed else it })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onImport, modifier = Modifier.weight(1f)) {
                        Text("إضافة المحدد (" + rows.count { it.selected } + ")")
                    }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("إلغاء")
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerCandidateReviewCard(
    row: ScanDraftRow,
    onChanged: (ScanDraftRow) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
    ) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = row.selected, onCheckedChange = { onChanged(row.copy(selected = it)) })
                Column(Modifier.weight(1f)) {
                    Text("سجل · ثقة " + row.confidence + "%", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(
                        if (row.phone.length >= 9) "تم التعرف على رقم الجوال" else "رقم الجوال يحتاج مراجعة",
                        color = if (row.phone.length >= 9) Forest else Gold,
                        fontSize = 11.sp
                    )
                }
            }
            OutlinedTextField(
                value = row.fullName,
                onValueChange = { onChanged(row.copy(fullName = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("الاسم") },
                singleLine = true
            )
            OutlinedTextField(
                value = row.phone,
                onValueChange = { onChanged(row.copy(phone = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("رقم الجوال") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true
            )
            OutlinedTextField(
                value = row.address,
                onValueChange = { onChanged(row.copy(address = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("المنطقة") },
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(
                    value = row.accumulated,
                    onValueChange = { onChanged(row.copy(accumulated = it)) },
                    modifier = Modifier.weight(1f),
                    label = { Text("المتأخرات") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = row.amount,
                    onValueChange = { onChanged(row.copy(amount = it)) },
                    modifier = Modifier.weight(1f),
                    label = { Text("المبلغ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            }
            OutlinedTextField(
                value = row.required,
                onValueChange = { onChanged(row.copy(required = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("المطلوب") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterChip(row.status == "active", { onChanged(row.copy(status = "active")) }, label = { Text("فعال") })
                FilterChip(row.status == "disconnected", { onChanged(row.copy(status = "disconnected")) }, label = { Text("مفصول") })
            }
        }
    }
}

@Composable
private fun NativeSettingsScreen(
    darkMode: Boolean,
    onDarkModeChanged: (Boolean) -> Unit,
    importMessage: String?,
    onImportLegacy: () -> Unit,
    legacyImported: Boolean,
    pinConfigured: Boolean,
    onChangePin: (String, String) -> Boolean,
    onRemovePin: (String) -> Boolean,
    backupMessage: String?,
    onStartBackupExport: () -> Unit,
    onStartBackupImport: () -> Unit,
    fontScale: Float,
    onFontScaleChanged: (Float) -> Unit
) {
    var showPinDialog by remember { mutableStateOf(false) }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var pinMessage by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("الإعدادات", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("حجم الخط والواجهة", fontWeight = FontWeight.Bold)
                Text("حجم النص: " + (fontScale * 100).toInt() + "%", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 12.sp)
                Slider(
                    value = fontScale,
                    onValueChange = onFontScaleChanged,
                    valueRange = .85f..1.3f,
                    steps = 8
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("أصغر", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                    Text("أكبر", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                }
            }
        }
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (darkMode) Icons.Filled.DarkMode else Icons.Filled.LightMode, null, tint = Gold)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("الوضع الليلي", fontWeight = FontWeight.SemiBold)
                    Text("تغيير مظهر التطبيق", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f), fontSize = 12.sp)
                }
                Switch(checked = darkMode, onCheckedChange = onDarkModeChanged)
            }
        }
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("قفل التطبيق", fontWeight = FontWeight.Bold)
                Text(
                    if (pinConfigured) "رمز PIN مفعّل لحماية التطبيق." else "أضف رمزاً من 4 إلى 12 رقماً لحماية الملاحظات والبيانات.",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f),
                    fontSize = 12.sp
                )
                Button(onClick = {
                    currentPin = ""; newPin = ""; confirmPin = ""; pinMessage = null; showPinDialog = true
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (pinConfigured) "تغيير أو إزالة الرمز" else "تعيين رمز PIN")
                }
                pinMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
            }
        }
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("الخصوصية والتخزين", fontWeight = FontWeight.Bold)
                Text(
                    "قاعدة البيانات الأصلية مشفّرة محلياً باستخدام SQLCipher، ومفتاحها محفوظ داخل Android Keystore.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)
                )
            }
        }
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("نقل بياناتك الحالية", fontWeight = FontWeight.Bold)
                Text(
                    "انقل المشتركين والملاحظات والدفاتر من التخزين المشفّر في الإصدار السابق إلى قاعدة التطبيق الأصلي.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f)
                )
                Button(
                    onClick = onImportLegacy,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !legacyImported
                ) {
                    Text(if (legacyImported) "تم نقل بيانات الإصدار السابق" else "استيراد بيانات الإصدار السابق")
                }
                importMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
            }
        }
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("النسخ الاحتياطي المشفّر", fontWeight = FontWeight.Bold)
                Text(
                    "تصدير أو استعادة المشتركين والملاحظات والمرفقات والدفاتر بكلمة مرور خاصة.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f)
                )
                Button(onClick = onStartBackupExport, modifier = Modifier.fillMaxWidth()) {
                    Text("إنشاء نسخة احتياطية")
                }
                OutlinedButton(onClick = onStartBackupImport, modifier = Modifier.fillMaxWidth()) {
                    Text("استعادة نسخة احتياطية")
                }
                backupMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
            }
        }
        Text(
            "المرفقات الصوتية والصور محفوظة في سجل النسخ الاحتياطي. ما زالت واجهات عرضها وتحريرها قيد النقل.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f)
        )
    }
    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(if (pinConfigured) "تغيير رمز القفل" else "تعيين رمز القفل") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pinConfigured) {
                        OutlinedTextField(
                            currentPin, { currentPin = it.filter(Char::isDigit).take(12) },
                            label = { Text("الرمز الحالي") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                    }
                    OutlinedTextField(
                        newPin, { newPin = it.filter(Char::isDigit).take(12) },
                        label = { Text("الرمز الجديد") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    OutlinedTextField(
                        confirmPin, { confirmPin = it.filter(Char::isDigit).take(12) },
                        label = { Text("تأكيد الرمز") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    pinMessage?.let { Text(it, color = Danger, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        newPin.length !in 4..12 -> pinMessage = "استخدم رمزاً من 4 إلى 12 رقماً."
                        newPin != confirmPin -> pinMessage = "تأكيد الرمز غير مطابق."
                        onChangePin(currentPin, newPin) -> {
                            pinMessage = "تم حفظ رمز القفل."
                            showPinDialog = false
                        }
                        else -> pinMessage = "الرمز الحالي غير صحيح أو تعذّر حفظ الرمز."
                    }
                }) { Text("حفظ الرمز") }
            },
            dismissButton = {
                Row {
                    if (pinConfigured) {
                        TextButton(onClick = {
                            if (onRemovePin(currentPin)) {
                                pinMessage = "تمت إزالة الرمز."
                                showPinDialog = false
                            } else {
                                pinMessage = "الرمز الحالي غير صحيح."
                            }
                        }) { Text("إزالة الرمز", color = Danger) }
                    }
                    TextButton(onClick = { showPinDialog = false }) { Text("إلغاء") }
                }
            }
        )
    }
}

private fun nativeNoteColor(value: String, fallback: Color): Color =
    if (value.matches(Regex("#[0-9a-fA-F]{6}"))) {
        runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(fallback)
    } else fallback

private data class NativeTaskDraft(val text: String, val done: Boolean)

private fun parseNativeTasks(raw: String): List<NativeTaskDraft> = runCatching {
    val json = JSONArray(raw)
    buildList {
        for (index in 0 until json.length()) {
            val task = json.optJSONObject(index) ?: continue
            val text = task.optString("text").trim()
            if (text.isNotBlank()) add(NativeTaskDraft(text.take(1000), task.optBoolean("done")))
        }
    }.take(500)
}.getOrDefault(emptyList())

private fun encodeNativeTasks(tasks: List<NativeTaskDraft>): String =
    JSONArray().apply {
        tasks.take(500).forEach { task ->
            put(JSONObject().put("text", task.text.take(1000)).put("done", task.done))
        }
    }.toString()

private fun formatAmount(value: Double): String = DecimalFormat("#,##0.##").format(value)

private fun formatReminderDate(timestamp: Long): String =
    SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale("ar")).format(Date(timestamp))

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("yyyy/MM/dd", Locale("ar")).format(Date(timestamp))

private fun normalizeLocalPhone(raw: String): String {
    val arabic = "٠١٢٣٤٥٦٧٨٩"
    val persian = "۰۱۲۳۴۵۶۷۸۹"
    val western = raw.map { character ->
        val arabicIndex = arabic.indexOf(character)
        val persianIndex = persian.indexOf(character)
        when {
            arabicIndex >= 0 -> ('0'.code + arabicIndex).toChar()
            persianIndex >= 0 -> ('0'.code + persianIndex).toChar()
            else -> character
        }
    }.joinToString("")
    val digits = western.filter(Char::isDigit)
    return when {
        digits.length == 12 && digits.startsWith("970") -> "0" + digits.substring(3)
        digits.length == 9 && (digits.startsWith("59") || digits.startsWith("56")) -> "0$digits"
        else -> western.filter { it.isDigit() || it == '+' }
    }
}
