package com.kisisel.notdefteri

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.AlarmAdd
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private val AppBarIndigo = Color(0xFF1B4332)
private val FabPeriwinkle = Color(0xFF4D9E77)

private data class NoteColorOption(val id: String, val label: String, val dark: Color, val light: Color)

private val NoteColors = listOf(
    NoteColorOption("default", "Varsayılan", Color(0xFF111412), Color(0xFFF7F8F7)),
    NoteColorOption("amber", "Kehribar", Color(0xFF302612), Color(0xFFFFF6D6)),
    NoteColorOption("navy", "Gece Mavi", Color(0xFF132433), Color(0xFFE3F0FF)),
    NoteColorOption("forest", "Zümrüt", Color(0xFF162C22), Color(0xFFE2F5E9)),
    NoteColorOption("burgundy", "Bordo", Color(0xFF2E171D), Color(0xFFFDE8EE)),
    NoteColorOption("plum", "Mor", Color(0xFF21172E), Color(0xFFEFE6FC))
)

private fun noteBgColor(colorId: String, isDark: Boolean): Color {
    val opt = NoteColors.find { it.id == colorId } ?: NoteColors.first()
    return if (isDark) opt.dark else opt.light
}

private fun formatDateTr(ts: Long): String {
    val sdf = SimpleDateFormat("d MMM yyyy HH:mm", Locale("tr", "TR"))
    return sdf.format(Date(ts))
}

class MainActivity : ComponentActivity() {
    private val openNoteIdState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Ekran görüntüsü ve Son Uygulamalar önizlemesinde notların görünmesini engeller
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        openNoteIdState.value = intent?.getStringExtra(AlarmReceiver.EXTRA_OPEN_NOTE_ID)
        setContent {
            NotDefteriApp(
                requestedOpenNoteId = openNoteIdState.value,
                onConsumedOpenNoteId = { openNoteIdState.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openNoteIdState.value = intent.getStringExtra(AlarmReceiver.EXTRA_OPEN_NOTE_ID)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotDefteriApp(
    requestedOpenNoteId: String? = null,
    onConsumedOpenNoteId: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var appState by remember { mutableStateOf(SecureStorage.load(context)) }
    var activeFilter by remember { mutableStateOf("all") } // all | starred | trash | folderId
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var editingNoteId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(requestedOpenNoteId) {
        if (!requestedOpenNoteId.isNullOrEmpty()) {
            val exists = appState.notes.any { it.id == requestedOpenNoteId }
            if (exists) editingNoteId = requestedOpenNoteId
            onConsumedOpenNoteId()
        }
    }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showColorDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showEditorMenu by remember { mutableStateOf(false) }
    var showPdfSelectDialog by remember { mutableStateOf(false) }
    var showAlarmOptionsDialog by remember { mutableStateOf(false) }

    // Pending notes for PDF export
    var pendingPdfNotes by remember { mutableStateOf<List<NoteItem>>(emptyList()) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null && pendingPdfNotes.isNotEmpty()) {
            val ok = PdfExporter.exportNotes(context, uri, pendingPdfNotes)
            Toast.makeText(
                context,
                if (ok) "PDF başarıyla kaydedildi (${pendingPdfNotes.size} not)" else "PDF oluşturulamadı",
                Toast.LENGTH_SHORT
            ).show()
        }
        pendingPdfNotes = emptyList()
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(context, "Alarm bildirimi için bildirim izni gereklidir", Toast.LENGTH_SHORT).show()
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun updateState(newState: AppState) {
        appState = newState
        SecureStorage.save(context, newState)
    }

    fun pickDateTimeAndSetAlarm(note: NoteItem) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                Toast.makeText(context, "Tam zamanlı alarm için lütfen 'Alarmlar ve hatırlatıcılar' iznini açın", Toast.LENGTH_LONG).show()
                try {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {}
            }
        }

        val cal = Calendar.getInstance()
        if (note.reminderAt != null && note.reminderAt > System.currentTimeMillis()) {
            cal.timeInMillis = note.reminderAt
        } else {
            cal.add(Calendar.MINUTE, 10)
        }

        DatePickerDialog(
            context,
            { _, year, month, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        val chosen = Calendar.getInstance().apply {
                            set(Calendar.YEAR, year)
                            set(Calendar.MONTH, month)
                            set(Calendar.DAY_OF_MONTH, day)
                            set(Calendar.HOUR_OF_DAY, hour)
                            set(Calendar.MINUTE, minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis

                        if (chosen <= System.currentTimeMillis()) {
                            Toast.makeText(context, "Lütfen gelecekte bir tarih ve saat seçin", Toast.LENGTH_SHORT).show()
                        } else {
                            val updatedNote = note.copy(reminderAt = chosen)
                            AlarmReceiver.schedule(context, updatedNote, chosen)
                            updateState(
                                appState.copy(notes = appState.notes.map {
                                    if (it.id == note.id) updatedNote else it
                                })
                            )
                            Toast.makeText(context, "Alarm kuruldu: ${formatDateTr(chosen)}", Toast.LENGTH_LONG).show()
                        }
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    true
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    val bg = if (appState.isDark) Color(0xFF111412) else Color(0xFFF7F8F7)
    val fg = if (appState.isDark) Color(0xFFE8ECE9) else Color(0xFF1B241E)
    val muted = if (appState.isDark) Color(0xFF93A198) else Color(0xFF5D6B62)
    val divider = if (appState.isDark) Color(0xFF232A25) else Color(0xFFDCE3DE)

    val editingNote = appState.notes.find { it.id == editingNoteId }

    MaterialTheme(
        colorScheme = if (appState.isDark) darkColorScheme(background = bg, primary = AppBarIndigo)
        else lightColorScheme(background = bg, primary = AppBarIndigo)
    ) {
        if (editingNote != null) {
            var bodyFieldValue by remember(editingNote.id) {
                mutableStateOf(
                    TextFieldValue(
                        text = editingNote.body,
                        selection = TextRange(editingNote.body.length)
                    )
                )
            }
            val undoStack = remember(editingNote.id) { mutableStateListOf<TextFieldValue>() }
            val redoStack = remember(editingNote.id) { mutableStateListOf<TextFieldValue>() }

            fun applyBodyDirect(tfv: TextFieldValue) {
                bodyFieldValue = tfv
                if (!editingNote.trashed && tfv.text != editingNote.body) {
                    val updated = appState.notes.map {
                        if (it.id == editingNote.id) it.copy(body = tfv.text, updatedAt = System.currentTimeMillis()) else it
                    }
                    updateState(appState.copy(notes = updated))
                }
            }

            fun saveBodyValue(tfv: TextFieldValue) {
                if (tfv.text != bodyFieldValue.text) {
                    undoStack.add(bodyFieldValue)
                    if (undoStack.size > 50) undoStack.removeAt(0)
                    redoStack.clear()
                }
                applyBodyDirect(tfv)
            }

            BackHandler {
                if (editingNote.title.isBlank() && editingNote.body.isBlank() && !editingNote.trashed) {
                    updateState(appState.copy(notes = appState.notes.filterNot { it.id == editingNote.id }))
                }
                editingNoteId = null
            }

            val canvasColor = noteBgColor(editingNote.colorId, appState.isDark)
            Scaffold(
                containerColor = canvasColor,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = AppBarIndigo,
                            titleContentColor = Color.White,
                            navigationIconContentColor = Color.White,
                            actionIconContentColor = Color.White
                        ),
                        navigationIcon = {
                            IconButton(onClick = {
                                if (editingNote.title.isBlank() && editingNote.body.isBlank() && !editingNote.trashed) {
                                    updateState(appState.copy(notes = appState.notes.filterNot { it.id == editingNote.id }))
                                }
                                editingNoteId = null
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                            }
                        },
                        title = {
                            Text(if (editingNote.trashed) "Çöp Kutusu" else "", fontSize = 18.sp)
                        },
                        actions = {
                            if (!editingNote.trashed) {
                                IconButton(onClick = {
                                    if (editingNote.reminderAt != null) {
                                        showAlarmOptionsDialog = true
                                    } else {
                                        pickDateTimeAndSetAlarm(editingNote)
                                    }
                                }) {
                                    Icon(
                                        imageVector = if (editingNote.reminderAt != null) Icons.Filled.NotificationsActive else Icons.Outlined.AlarmAdd,
                                        contentDescription = "Alarm",
                                        tint = if (editingNote.reminderAt != null) Color(0xFFFFD54F) else Color.White
                                    )
                                }
                                IconButton(onClick = {
                                    val updated = appState.notes.map {
                                        if (it.id == editingNote.id) it.copy(starred = !it.starred) else it
                                    }
                                    updateState(appState.copy(notes = updated))
                                }) {
                                    Icon(
                                        imageVector = if (editingNote.starred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                        contentDescription = "Yıldızla",
                                        tint = if (editingNote.starred) Color(0xFFF4C430) else Color.White
                                    )
                                }
                                IconButton(onClick = { showColorDialog = true }) {
                                    Icon(Icons.Filled.Palette, contentDescription = "Renk")
                                }
                                Box {
                                    IconButton(onClick = { showEditorMenu = true }) {
                                        Icon(Icons.Filled.MoreVert, contentDescription = "Seçenekler")
                                    }
                                    DropdownMenu(
                                        expanded = showEditorMenu,
                                        onDismissRequest = { showEditorMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Bu notu PDF olarak aktar") },
                                            leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null) },
                                            onClick = {
                                                showEditorMenu = false
                                                pendingPdfNotes = listOf(editingNote)
                                                val safeName = editingNote.title.ifBlank { "not" }
                                                    .replace(Regex("[^a-zA-Z0-9ğüşöçıİĞÜŞÖÇ_-]+"), "_")
                                                    .take(30)
                                                pdfLauncher.launch("$safeName.pdf")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Alarm kur / değiştir") },
                                            leadingIcon = { Icon(Icons.Filled.Alarm, contentDescription = null) },
                                            onClick = {
                                                showEditorMenu = false
                                                pickDateTimeAndSetAlarm(editingNote)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Çöp kutusuna taşı") },
                                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                            onClick = {
                                                showEditorMenu = false
                                                AlarmReceiver.cancel(context, editingNote.id)
                                                val updated = appState.notes.map {
                                                    if (it.id == editingNote.id) it.copy(trashed = true, reminderAt = null, updatedAt = System.currentTimeMillis()) else it
                                                }
                                                updateState(appState.copy(notes = updated))
                                                editingNoteId = null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .background(canvasColor)
                ) {
                    if (editingNote.reminderAt != null && !editingNote.trashed) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x33FFD54F))
                                .clickable { showAlarmOptionsDialog = true }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.Alarm,
                                contentDescription = null,
                                tint = if (appState.isDark) Color(0xFFFFD54F) else Color(0xFF7A5900),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                "Alarm: ${formatDateTr(editingNote.reminderAt)}",
                                fontSize = 12.5.sp,
                                color = if (appState.isDark) Color(0xFFFFE082) else Color(0xFF5C4300)
                            )
                        }
                    }

                    BasicTextField(
                        value = editingNote.title,
                        onValueChange = { newTitle ->
                            if (!editingNote.trashed) {
                                val updated = appState.notes.map {
                                    if (it.id == editingNote.id) it.copy(title = newTitle, updatedAt = System.currentTimeMillis()) else it
                                }
                                updateState(appState.copy(notes = updated))
                            }
                        },
                        readOnly = editingNote.trashed,
                        textStyle = TextStyle(color = fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(fg),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (editingNote.title.isEmpty()) Text("Başlık", color = muted, fontSize = 20.sp)
                            inner()
                        }
                    )

                    // Kullanışlı Kes - Kopyala - Yapıştır - Tümünü Seç Araç Çubuğu
                    if (!editingNote.trashed) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (appState.isDark) Color(0xFF18201B) else Color(0xFFE7EDE9))
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorChipBtn("Geri Al", Icons.AutoMirrored.Filled.Undo, appState.isDark) {
                                if (undoStack.isNotEmpty()) {
                                    redoStack.add(bodyFieldValue)
                                    val prev = undoStack.removeAt(undoStack.lastIndex)
                                    applyBodyDirect(prev)
                                } else {
                                    Toast.makeText(context, "Geri alınacak değişiklik yok", Toast.LENGTH_SHORT).show()
                                }
                            }
                            EditorChipBtn("Yinele", Icons.AutoMirrored.Filled.Redo, appState.isDark) {
                                if (redoStack.isNotEmpty()) {
                                    undoStack.add(bodyFieldValue)
                                    val next = redoStack.removeAt(redoStack.lastIndex)
                                    applyBodyDirect(next)
                                }
                            }
                            EditorChipBtn("Tümü", Icons.Filled.SelectAll, appState.isDark) {
                                bodyFieldValue = bodyFieldValue.copy(
                                    selection = TextRange(0, bodyFieldValue.text.length)
                                )
                            }
                            EditorChipBtn("Kes", Icons.Filled.ContentCut, appState.isDark) {
                                val sel = bodyFieldValue.selection
                                val txt = bodyFieldValue.text
                                if (!sel.collapsed) {
                                    val min = minOf(sel.start, sel.end)
                                    val max = maxOf(sel.start, sel.end)
                                    clipboard.setText(AnnotatedString(txt.substring(min, max)))
                                    val newText = txt.removeRange(min, max)
                                    saveBodyValue(TextFieldValue(newText, TextRange(min)))
                                    Toast.makeText(context, "Seçili metin kesildi", Toast.LENGTH_SHORT).show()
                                } else if (txt.isNotEmpty()) {
                                    clipboard.setText(AnnotatedString(txt))
                                    saveBodyValue(TextFieldValue("", TextRange(0)))
                                    Toast.makeText(context, "Tüm metin kesildi", Toast.LENGTH_SHORT).show()
                                }
                            }
                            EditorChipBtn("Kopyala", Icons.Filled.ContentCopy, appState.isDark) {
                                val sel = bodyFieldValue.selection
                                val txt = bodyFieldValue.text
                                val copied = if (!sel.collapsed) {
                                    val min = minOf(sel.start, sel.end)
                                    val max = maxOf(sel.start, sel.end)
                                    txt.substring(min, max)
                                } else txt
                                if (copied.isNotEmpty()) {
                                    clipboard.setText(AnnotatedString(copied))
                                    Toast.makeText(
                                        context,
                                        if (!sel.collapsed) "Seçili metin kopyalandı" else "Tüm metin kopyalandı",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            EditorChipBtn("Yapıştır", Icons.Filled.ContentPaste, appState.isDark) {
                                val clipText = clipboard.getText()?.text ?: ""
                                if (clipText.isNotEmpty()) {
                                    val sel = bodyFieldValue.selection
                                    val txt = bodyFieldValue.text
                                    val min = minOf(sel.start, sel.end)
                                    val max = maxOf(sel.start, sel.end)
                                    val newText = txt.replaceRange(min, max, clipText)
                                    val cursor = min + clipText.length
                                    saveBodyValue(TextFieldValue(newText, TextRange(cursor)))
                                } else {
                                    Toast.makeText(context, "Pano boş", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = divider.copy(alpha = 0.4f))

                    BasicTextField(
                        value = bodyFieldValue,
                        onValueChange = { newVal -> saveBodyValue(newVal) },
                        readOnly = editingNote.trashed,
                        textStyle = TextStyle(
                            color = fg,
                            fontSize = appState.fontSizeSp.sp,
                            lineHeight = (appState.fontSizeSp + 8).sp
                        ),
                        cursorBrush = SolidColor(fg),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (bodyFieldValue.text.isEmpty()) Text("Notunuzu buraya yazın...", color = muted, fontSize = appState.fontSizeSp.sp)
                            inner()
                        }
                    )

                    if (editingNote.trashed) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = AppBarIndigo),
                                onClick = {
                                    val updated = appState.notes.map {
                                        if (it.id == editingNote.id) it.copy(trashed = false) else it
                                    }
                                    updateState(appState.copy(notes = updated))
                                    editingNoteId = null
                                }
                            ) {
                                Text("Geri Yükle")
                            }
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    AlarmReceiver.cancel(context, editingNote.id)
                                    updateState(appState.copy(notes = appState.notes.filterNot { it.id == editingNote.id }))
                                    editingNoteId = null
                                }
                            ) {
                                Text("Kalıcı Sil", color = Color(0xFFE05252))
                            }
                        }
                    }
                }
            }

            if (showAlarmOptionsDialog && editingNote.reminderAt != null) {
                AlertDialog(
                    onDismissRequest = { showAlarmOptionsDialog = false },
                    title = { Text("Alarm Ayarı") },
                    text = {
                        Text("Kurulu alarm: ${formatDateTr(editingNote.reminderAt)}")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showAlarmOptionsDialog = false
                            pickDateTimeAndSetAlarm(editingNote)
                        }) { Text("Değiştir") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            showAlarmOptionsDialog = false
                            AlarmReceiver.cancel(context, editingNote.id)
                            updateState(appState.copy(notes = appState.notes.map {
                                if (it.id == editingNote.id) it.copy(reminderAt = null) else it
                            }))
                            Toast.makeText(context, "Alarm iptal edildi", Toast.LENGTH_SHORT).show()
                        }) { Text("Alarmı İptal Et", color = Color(0xFFE05252)) }
                    }
                )
            }

            if (showColorDialog) {
                AlertDialog(
                    onDismissRequest = { showColorDialog = false },
                    title = { Text("Not arka plan rengi") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            NoteColors.chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    row.forEach { opt ->
                                        val c = if (appState.isDark) opt.dark else opt.light
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(c)
                                                .border(
                                                    width = if (editingNote.colorId == opt.id) 2.5.dp else 1.dp,
                                                    color = if (editingNote.colorId == opt.id) FabPeriwinkle else Color.Gray,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clickable {
                                                    val updated = appState.notes.map {
                                                        if (it.id == editingNote.id) it.copy(colorId = opt.id) else it
                                                    }
                                                    updateState(appState.copy(notes = updated))
                                                    showColorDialog = false
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showColorDialog = false }) { Text("Kapat") }
                    }
                )
            }
        } else {
            val allCount = appState.notes.count { !it.trashed }
            val starCount = appState.notes.count { !it.trashed && it.starred }
            val trashCount = appState.notes.count { it.trashed }

            val visibleNotes = appState.notes.filter { n ->
                val matchesFilter = when (activeFilter) {
                    "trash" -> n.trashed
                    "starred" -> !n.trashed && n.starred
                    "all" -> !n.trashed
                    else -> !n.trashed && n.folderId == activeFilter
                }
                val q = searchQuery.trim().lowercase(Locale("tr", "TR"))
                val matchesSearch = q.isEmpty() ||
                    n.title.lowercase(Locale("tr", "TR")).contains(q) ||
                    n.body.lowercase(Locale("tr", "TR")).contains(q)
                matchesFilter && matchesSearch
            }.sortedByDescending { it.updatedAt }

            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = if (appState.isDark) Color(0xFFE5E5E5) else Color.White,
                        drawerContentColor = Color(0xFF1C1C1E)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .background(AppBarIndigo)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text("Not Defteri", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(6.dp))
                        DrawerRow("Notlarım", allCount, Icons.Filled.Folder, activeFilter == "all") {
                            activeFilter = "all"
                            scope.launch { drawerState.close() }
                        }
                        DrawerRow("Yıldızlılar", starCount, Icons.Filled.Star, activeFilter == "starred") {
                            activeFilter = "starred"
                            scope.launch { drawerState.close() }
                        }
                        DrawerRow("Çöp Kutusu", trashCount, Icons.Filled.Delete, activeFilter == "trash") {
                            activeFilter = "trash"
                            scope.launch { drawerState.close() }
                        }
                        if (appState.folders.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            appState.folders.forEach { f ->
                                val fc = appState.notes.count { !it.trashed && it.folderId == f.id }
                                DrawerRow(f.name, fc, Icons.Filled.FolderOpen, activeFilter == f.id) {
                                    activeFilter = f.id
                                    scope.launch { drawerState.close() }
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        DrawerRow("Yeni klasör", null, Icons.Filled.CreateNewFolder, false) {
                            scope.launch { drawerState.close() }
                            showNewFolderDialog = true
                        }
                        DrawerRow("PDF'ye Aktar", null, Icons.Filled.PictureAsPdf, false) {
                            scope.launch { drawerState.close() }
                            showPdfSelectDialog = true
                        }
                        DrawerRow(if (appState.isDark) "Açık Tema" else "Koyu Tema", null, Icons.Filled.Palette, false) {
                            updateState(appState.copy(isDark = !appState.isDark))
                            scope.launch { drawerState.close() }
                        }
                        DrawerRow("Ayarlar", null, Icons.Filled.Settings, false) {
                            scope.launch { drawerState.close() }
                            showSettingsDialog = true
                        }
                    }
                }
            ) {
                Scaffold(
                    containerColor = bg,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = AppBarIndigo,
                                titleContentColor = Color.White,
                                navigationIconContentColor = Color.White,
                                actionIconContentColor = Color.White
                            ),
                            navigationIcon = {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(Icons.Filled.Menu, contentDescription = "Menü")
                                }
                            },
                            title = {
                                if (searchOpen) {
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                                        cursorBrush = SolidColor(Color.White),
                                        modifier = Modifier.fillMaxWidth(),
                                        decorationBox = { inner ->
                                            if (searchQuery.isEmpty()) Text("Notlarda ara...", color = Color.White.copy(alpha = 0.7f))
                                            inner()
                                        }
                                    )
                                } else {
                                    val title = when (activeFilter) {
                                        "starred" -> "Yıldızlılar"
                                        "trash" -> "Çöp Kutusu"
                                        "all" -> "Notlarım"
                                        else -> appState.folders.find { it.id == activeFilter }?.name ?: "Notlarım"
                                    }
                                    Text(title, fontSize = 20.sp)
                                }
                            },
                            actions = {
                                IconButton(onClick = {
                                    searchOpen = !searchOpen
                                    if (!searchOpen) searchQuery = ""
                                }) {
                                    Icon(if (searchOpen) Icons.Filled.Close else Icons.Filled.Search, contentDescription = "Ara")
                                }
                            }
                        )
                    },
                    floatingActionButton = {
                        if (activeFilter != "trash") {
                            FloatingActionButton(
                                onClick = {
                                    val newId = "n_${System.currentTimeMillis()}"
                                    val folderId = if (activeFilter !in listOf("all", "starred", "trash")) activeFilter else null
                                    val note = NoteItem(
                                        id = newId,
                                        title = "",
                                        body = "",
                                        folderId = folderId,
                                        colorId = "default",
                                        starred = activeFilter == "starred",
                                        trashed = false,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                    updateState(appState.copy(notes = listOf(note) + appState.notes))
                                    editingNoteId = newId
                                },
                                shape = CircleShape,
                                containerColor = FabPeriwinkle,
                                contentColor = Color.White
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Yeni not", modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                ) { padding ->
                    if (visibleNotes.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Henüz not yok.", color = muted, fontSize = 15.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                        ) {
                            items(visibleNotes, key = { it.id }) { note ->
                                val titleText = note.title.ifBlank {
                                    note.body.lineSequence().firstOrNull()?.ifBlank { "Başlıksız not" } ?: "Başlıksız not"
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(noteBgColor(note.colorId, appState.isDark))
                                        .clickable { editingNoteId = note.id }
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = titleText,
                                            color = fg,
                                            fontSize = 18.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (note.reminderAt != null && !note.trashed) {
                                            Icon(
                                                Icons.Filled.Alarm,
                                                contentDescription = "Alarm var",
                                                tint = Color(0xFFFFD54F),
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .padding(end = 2.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        if (note.starred) {
                                            Icon(
                                                Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = Color(0xFFF4C430),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (note.reminderAt != null && !note.trashed) {
                                            Text(
                                                "Alarm: ${formatDateTr(note.reminderAt)}",
                                                color = Color(0xFFFFD54F).copy(alpha = 0.85f),
                                                fontSize = 11.5.sp
                                            )
                                        } else {
                                            Spacer(Modifier.width(1.dp))
                                        }
                                        Text(formatDateTr(note.updatedAt), color = muted, fontSize = 12.sp)
                                    }
                                }
                                HorizontalDivider(color = divider)
                            }
                        }
                    }
                }
            }

            // PDF Seçim Penceresi (Tümü veya seçili notlar)
            if (showPdfSelectDialog) {
                val activeNotes = appState.notes.filter { !it.trashed }.sortedByDescending { it.updatedAt }
                val selectedIds = remember { mutableStateListOf<String>().apply { addAll(activeNotes.map { it.id }) } }

                AlertDialog(
                    onDismissRequest = { showPdfSelectDialog = false },
                    title = { Text("PDF'ye Aktar") },
                    text = {
                        if (activeNotes.isEmpty()) {
                            Text("Aktarılacak not bulunmuyor.")
                        } else {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    TextButton(onClick = {
                                        selectedIds.clear()
                                        selectedIds.addAll(activeNotes.map { it.id })
                                    }) { Text("Tümünü Seç") }
                                    TextButton(onClick = { selectedIds.clear() }) { Text("Temizle") }
                                }
                                HorizontalDivider()
                                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                                    items(activeNotes, key = { it.id }) { n ->
                                        val label = n.title.ifBlank {
                                            n.body.lineSequence().firstOrNull()?.ifBlank { "Başlıksız not" } ?: "Başlıksız not"
                                        }
                                        val checked = selectedIds.contains(n.id)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (checked) selectedIds.remove(n.id) else selectedIds.add(n.id)
                                                }
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = {
                                                    if (it) { if (!selectedIds.contains(n.id)) selectedIds.add(n.id) }
                                                    else selectedIds.remove(n.id)
                                                }
                                            )
                                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = {
                                pendingPdfNotes = activeNotes.filter { selectedIds.contains(it.id) }
                                showPdfSelectDialog = false
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                pdfLauncher.launch("Notlarim_$stamp.pdf")
                            }
                        ) { Text("PDF Oluştur (${selectedIds.size})") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showPdfSelectDialog = false }) { Text("İptal") }
                    }
                )
            }

            if (showNewFolderDialog) {
                var folderName by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { showNewFolderDialog = false },
                    title = { Text("Yeni klasör") },
                    text = {
                        OutlinedTextField(
                            value = folderName,
                            onValueChange = { folderName = it },
                            placeholder = { Text("Klasör adı") },
                            singleLine = true
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val trimmed = folderName.trim()
                            if (trimmed.isNotEmpty()) {
                                val f = FolderItem("f_${System.currentTimeMillis()}", trimmed)
                                updateState(appState.copy(folders = appState.folders + f))
                            }
                            showNewFolderDialog = false
                        }) { Text("Oluştur") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showNewFolderDialog = false }) { Text("İptal") }
                    }
                )
            }

            if (showSettingsDialog) {
                AlertDialog(
                    onDismissRequest = { showSettingsDialog = false },
                    title = { Text("Ayarlar") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Yazı boyutu: ${appState.fontSizeSp} sp")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(14, 16, 18, 20).forEach { sz ->
                                    FilterChip(
                                        selected = appState.fontSizeSp == sz,
                                        onClick = { updateState(appState.copy(fontSizeSp = sz)) },
                                        label = { Text("$sz") }
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val hasPerm = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (!hasPerm) {
                                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            return@OutlinedButton
                                        }
                                    }
                                    AlarmReceiver.showNotification(
                                        context,
                                        99999,
                                        "Not Defteri — Test Alarmı",
                                        "Bildirim ve ses ayarlarınız sorunsuz çalışıyor."
                                    )
                                }
                            ) {
                                Text("Test Bildirimi Gönder")
                            }
                            Text(
                                "Güvenlik: Notlar Android Keystore AES-256-GCM ile şifreli saklanır. İnternet erişimi ve ekran görüntüsü kapalıdır.",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showSettingsDialog = false }) { Text("Tamam") }
                    }
                )
            }
        }
    }
}

@Composable
private fun EditorChipBtn(
    label: String,
    icon: ImageVector,
    isDark: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (isDark) Color(0xFF223028) else Color(0xFFFFFFFF),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                modifier = Modifier.size(15.dp),
                tint = if (isDark) Color(0xFFB7DEC9) else Color(0xFF1B4332)
            )
            Text(
                label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDark) Color(0xFFE8ECE9) else Color(0xFF1B241E)
            )
        }
    }
}

@Composable
private fun DrawerRow(
    label: String,
    count: Int?,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Color(0xFFCFCFD4) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) AppBarIndigo else Color(0xFF4D4D52), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(
            label,
            color = if (selected) AppBarIndigo else Color(0xFF1C1C1E),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 16.sp,
            modifier = Modifier.weight(1f)
        )
        if (count != null) {
            Text(count.toString(), color = Color(0xFF4A4A4F), fontSize = 15.sp)
        }
    }
}
