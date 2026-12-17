@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package ma.juris.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import ma.juris.core.ArabicText
import ma.juris.data.DEFAULT_NOTE_CATEGORIES
import ma.juris.data.Note
import ma.juris.data.NoteFormat
import ma.juris.data.NoteSort
import ma.juris.data.NotesStore
import ma.juris.data.NotesView
import ma.juris.ui.theme.brand
import ma.juris.work.NoteReminders
import java.io.File
import java.util.Calendar
import java.util.Locale

// ───────────────────────── الشاشة ─────────────────────────

@Composable
fun NotesScreen(nav: NavHostController) {
    val app = rememberApp()
    val ctx = LocalContext.current
    remember { NotesStore.load(ctx) }
    val notes by NotesStore.notes.collectAsState()
    val laws by app.lawsState.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val b = MaterialTheme.brand

    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    // null = كل القوانين، "" = ملاحظات بلا قانون
    var lawFilter by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(NoteSort.NEWEST) }
    var byUpdated by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Note?>(null) }
    var deleting by remember { mutableStateOf<Note?>(null) }

    fun lawTitle(id: String) = laws.firstOrNull { it.id == id }?.title ?: ""
    fun lawShort(id: String) = laws.firstOrNull { it.id == id }?.shortName?.ifEmpty { null } ?: lawTitle(id)

    val cats = NotesView.categories(notes)
    val usedLaws = notes.map { it.lawId }.filter { it.isNotEmpty() }.distinct()
    val activeCat = category?.takeIf { it in cats }
    val activeLaw = lawFilter?.takeIf { it.isEmpty() || it in usedLaws }
    val shown = NotesView.apply(notes, query, activeCat, activeLaw, sort, byUpdated) { lawTitle(it) }

    Column(Modifier.fillMaxSize()) {
        ScreenHero(
            title = "ملاحظاتي القانونية",
            subtitle = "مرجعك في الملاحظات…",
            icon = Icons.Filled.EditNote,
            iconTint = b.accent,
            iconSize = 56,
            trailing = {
                IconButton(
                    onClick = {
                        if (shown.isEmpty()) Toast.makeText(ctx, "لا توجد ملاحظات لتصديرها", Toast.LENGTH_SHORT).show()
                        else exportNotesFile(ctx, NoteFormat.exportAll(shown) { lawTitle(it) })
                    },
                ) { Icon(Icons.Filled.IosShare, contentDescription = "تصدير الملاحظات", tint = b.onHero) }
            },
        )

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // الإحصائيات: أرقام حقيقية من الملاحظات المحفوظة
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(notes.size, "كل الملاحظات", Icons.Filled.Description, Color(0xFF64B5F6), Modifier.weight(1f))
                    StatCard(NotesView.linkedCount(notes), "المرتبطة بقوانين", Icons.Filled.Balance, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    StatCard(NotesView.pinnedCount(notes), "المثبتة", Icons.Filled.PushPin, Color(0xFFF2B01E), Modifier.weight(1f))
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    placeholder = { Text("البحث في ملاحظاتك…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "مسح") }
                    },
                )
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill("تصنيف: ${activeCat ?: "الكل"}", Icons.Filled.Sell) { close ->
                        DropdownMenuItem(text = { Text("الكل") }, onClick = { category = null; close() })
                        if (cats.isEmpty()) DropdownMenuItem(text = { Text("لا توجد تصنيفات بعد") }, enabled = false, onClick = {})
                        cats.forEach { c -> DropdownMenuItem(text = { Text(c) }, onClick = { category = c; close() }) }
                    }
                    FilterPill(
                        "القانون: " + when (activeLaw) { null -> "الكل"; "" -> "دون قانون"; else -> lawShort(activeLaw) },
                        Icons.Filled.Balance,
                    ) { close ->
                        DropdownMenuItem(text = { Text("كل القوانين") }, onClick = { lawFilter = null; close() })
                        DropdownMenuItem(text = { Text("دون قانون") }, onClick = { lawFilter = ""; close() })
                        usedLaws.forEach { id -> DropdownMenuItem(text = { Text(lawTitle(id)) }, onClick = { lawFilter = id; close() }) }
                    }
                    FilterPill("ترتيب حسب: ${sort.label}", Icons.Filled.SwapVert) { close ->
                        NoteSort.values().forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { sort = s; close() }) }
                    }
                    FilterPill(if (byUpdated) "تاريخ التعديل" else "تاريخ الإضافة", Icons.Filled.CalendarMonth) { close ->
                        DropdownMenuItem(text = { Text("تاريخ الإضافة") }, onClick = { byUpdated = false; close() })
                        DropdownMenuItem(text = { Text("تاريخ التعديل") }, onClick = { byUpdated = true; close() })
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = { editing = Note(System.currentTimeMillis(), "", "") },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("إضافة ملاحظة جديدة", fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (shown.isEmpty()) item {
                EmptyState(
                    message = if (notes.isEmpty()) "لا توجد ملاحظات بعد. أضف ملاحظتك الأولى، أو افتح أي مادة وأضف ملاحظة عليها." else "لا توجد نتائج مطابقة.",
                    icon = Icons.Filled.EditNote,
                )
            }
            items(shown, key = { it.id }) { n ->
                NoteCard(
                    n = n,
                    lawName = lawTitle(n.lawId),
                    onOpen = {
                        if (n.numberKey.isEmpty()) editing = n
                        else scope.launch {
                            val art = app.repo.article(n.lawId, n.numberKey)
                            if (art != null) nav.navigate("reader/${n.lawId}/${art.ordinal}") else editing = n
                        }
                    },
                    onCopy = {
                        clipboard.setText(AnnotatedString(NoteFormat.toText(n, lawTitle(n.lawId))))
                        Toast.makeText(ctx, "تم نسخ الملاحظة", Toast.LENGTH_SHORT).show()
                    },
                    onShare = { shareNoteText(ctx, NoteFormat.toText(n, lawTitle(n.lawId))) },
                    onEdit = { editing = n },
                    onDelete = { deleting = n },
                    onPin = { NotesStore.save(n.copy(pinned = !n.pinned)) },
                    onOpenArticle = {
                        scope.launch {
                            val art = app.repo.article(n.lawId, n.numberKey)
                            if (art != null) nav.navigate("reader/${n.lawId}/${art.ordinal}")
                            else Toast.makeText(ctx, "تعذّر العثور على المادة", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }
    }

    editing?.let { n -> NoteEditor(n) { editing = null } }
    deleting?.let { n ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف الملاحظة؟") },
            text = { Text(n.title.ifEmpty { n.body.take(60) }) },
            confirmButton = {
                TextButton(onClick = {
                    NoteReminders.cancel(ctx, n.id)
                    NotesStore.delete(n.id)
                    deleting = null
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } },
        )
    }
}

// ───────────────────────── مكوّنات ─────────────────────────

@Composable
private fun StatCard(value: Int, label: String, icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(vertical = 14.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
            Text(NoteFormat.count2(value), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** زر بيضاوي بحدّ يفتح قائمة منسدلة (تصنيف / قانون / ترتيب / نوع التاريخ). */
@Composable
private fun FilterPill(label: String, icon: ImageVector, menu: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(50),
            color = Color.Transparent,
            border = BorderStroke(1.dp, cs.outline.copy(alpha = 0.7f)),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurface, maxLines = 1)
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
    }
}

@Composable
private fun TagBadge(text: String, icon: ImageVector, tint: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.6f)),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun NoteCard(
    n: Note,
    lawName: String,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onPin: () -> Unit,
    onOpenArticle: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val linked = n.lawId.isNotEmpty()
    val dark = cs.surface.luminance() < 0.5f
    val green = if (dark) Color(0xFF7DDC8B) else Color(0xFF1B6B2E)
    val blue = if (dark) Color(0xFF8FB8FF) else Color(0xFF1F4FB5)
    val gold = Color(0xFFF2B01E)
    var menu by remember { mutableStateOf(false) }

    FlatCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Box {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (linked) TagBadge("مرتبطة بقانون", Icons.Filled.Balance, green)
                            else TagBadge("ملاحظة عامة", Icons.Filled.Description, blue)
                            if (n.category.isNotEmpty()) TagBadge(n.category, Icons.Filled.Sell, cs.secondary)
                        }
                        Text(
                            n.title.ifEmpty { "دون عنوان" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (linked) {
                            Text(
                                lawName.ifEmpty { n.lawId } + if (n.number.isEmpty()) "" else " • ${n.number}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    VerticalDivider(Modifier.height(64.dp), color = cs.outlineVariant)
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(cs.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (linked) Icons.Filled.Balance else Icons.Filled.MenuBook,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
                if (n.body.isNotEmpty()) {
                    HorizontalDivider(color = cs.outlineVariant)
                    Text(n.body, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider(color = cs.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = cs.error, modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Filled.Edit, contentDescription = "تعديل", tint = cs.primary, modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = onCopy, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ", tint = cs.primary, modifier = Modifier.size(22.dp))
                    }
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "المزيد", tint = cs.onSurfaceVariant, modifier = Modifier.size(22.dp))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (n.pinned) "إلغاء التثبيت" else "تثبيت في الأعلى") },
                                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                                onClick = { menu = false; onPin() },
                            )
                            DropdownMenuItem(
                                text = { Text("مشاركة / تصدير") },
                                leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null) },
                                onClick = { menu = false; onShare() },
                            )
                            if (n.numberKey.isNotEmpty()) DropdownMenuItem(
                                text = { Text("فتح المادة") },
                                leadingIcon = { Icon(Icons.Filled.MenuBook, contentDescription = null) },
                                onClick = { menu = false; onOpenArticle() },
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    VerticalDivider(Modifier.height(28.dp), color = cs.outlineVariant)
                    Spacer(Modifier.width(10.dp))
                    if (n.reminderAt > System.currentTimeMillis()) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = "تذكير مفعّل", tint = gold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(NoteFormat.date(n.created), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            // شريط التثبيت في الزاوية العليا اليسرى (طرف النهاية في الاتجاه من اليمين لليسار)
            if (n.pinned) {
                Box(Modifier.size(46.dp).align(Alignment.TopEnd)) {
                    Canvas(Modifier.fillMaxSize()) {
                        val p = Path().apply {
                            moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(0f, size.height); close()
                        }
                        drawPath(p, gold)
                    }
                    Icon(
                        Icons.Filled.PushPin, contentDescription = "مثبتة", tint = Color(0xFF3A2500),
                        modifier = Modifier.padding(start = 6.dp, top = 6.dp).size(16.dp).rotate(-45f),
                    )
                }
            }
        }
    }
}

// ───────────────────────── المحرر ─────────────────────────

/**
 * نافذة إنشاء/تعديل ملاحظة. حين تُفتح من صفحة المادة تأتي مرجعيتها (القانون + رقم المادة) معبّأة تلقائياً،
 * وفي الملاحظة العامة يمكن اختيار قانون ورقم مادة اختياري لربطها بها.
 */
@Composable
fun NoteEditor(note: Note, onClose: () -> Unit) {
    val app = rememberApp()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val laws by app.lawsState.collectAsState()
    val all by NotesStore.notes.collectAsState()

    var title by remember(note.id) { mutableStateOf(note.title) }
    var body by remember(note.id) { mutableStateOf(note.body) }
    var category by remember(note.id) { mutableStateOf(note.category) }
    var lawId by remember(note.id) { mutableStateOf(note.lawId) }
    var artNo by remember(note.id) { mutableStateOf("") }
    var pinned by remember(note.id) { mutableStateOf(note.pinned) }
    var remind by remember(note.id) { mutableStateOf(note.reminderAt) }
    var error by remember(note.id) { mutableStateOf<String?>(null) }
    var lawMenu by remember { mutableStateOf(false) }

    val linkedToArticle = note.numberKey.isNotEmpty()
    val lawName = laws.firstOrNull { it.id == lawId }?.title
    val cats = (NotesView.categories(all) + DEFAULT_NOTE_CATEGORIES).distinct()
    val isExisting = note.title.isNotEmpty() || note.body.isNotEmpty()

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun commit(numberKey: String, number: String) {
        val saved = note.copy(
            title = title.trim(), body = body.trim(),
            lawId = lawId, numberKey = numberKey, number = number,
            updated = System.currentTimeMillis(),
            category = category.trim(), pinned = pinned, reminderAt = remind,
        )
        NotesStore.save(saved)
        if (saved.reminderAt > System.currentTimeMillis()) NoteReminders.schedule(ctx, saved)
        else NoteReminders.cancel(ctx, saved.id)
        onClose()
    }

    AlertDialog(
        onDismissRequest = {}, // لا تضيع الكتابة بلمسة خارج النافذة
        title = {
            Text(
                when {
                    linkedToArticle -> "ملاحظة على ${note.number}"
                    isExisting -> "تعديل الملاحظة"
                    else -> "ملاحظة جديدة"
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // المرجع
                if (linkedToArticle) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Filled.Balance, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            Column {
                                Text("المرجع (يُعبَّأ تلقائياً)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(
                                    (lawName ?: "") + " • ${note.number}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                } else {
                    Box {
                        OutlinedButton(onClick = { lawMenu = true }) { Text(lawName ?: "ربط بقانون (اختياري)") }
                        DropdownMenu(expanded = lawMenu, onDismissRequest = { lawMenu = false }) {
                            DropdownMenuItem(text = { Text("دون قانون") }, onClick = { lawId = ""; artNo = ""; lawMenu = false })
                            laws.forEach { l -> DropdownMenuItem(text = { Text(l.title) }, onClick = { lawId = l.id; lawMenu = false }) }
                        }
                    }
                    if (lawId.isNotEmpty()) {
                        OutlinedTextField(
                            artNo, { artNo = it; error = null }, Modifier.fillMaxWidth(),
                            label = { Text("رقم المادة (اختياري)") }, singleLine = true,
                        )
                    }
                }
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("العنوان") }, singleLine = true)
                OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("المحتوى") }, minLines = 5)

                // التصنيف
                OutlinedTextField(category, { category = it }, Modifier.fillMaxWidth(), label = { Text("التصنيف (اختياري)") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    cats.forEach { c ->
                        FilterChip(
                            selected = category.trim() == c,
                            onClick = { category = if (category.trim() == c) "" else c },
                            label = { Text(c) },
                        )
                    }
                }

                // التثبيت
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("تثبيت في أعلى القائمة", Modifier.weight(1f))
                    Switch(checked = pinned, onCheckedChange = { pinned = it })
                }

                // التذكير (اختياري)
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("تذكير بمراجعة هذه الملاحظة")
                        Text("اختياري: يصلك إشعار في الوقت الذي تحدده", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = remind > 0L,
                        onCheckedChange = { on ->
                            error = null
                            if (on) { remind = atNine(1); askNotificationPermission() } else remind = 0L
                        },
                    )
                }
                if (remind > 0L) {
                    Text(NoteFormat.dateTime(remind), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AssistChip(onClick = { remind = atNine(1) }, label = { Text("غداً") })
                        AssistChip(onClick = { remind = atNine(3) }, label = { Text("بعد 3 أيام") })
                        AssistChip(onClick = { remind = atNine(7) }, label = { Text("بعد أسبوع") })
                        AssistChip(onClick = { pickDateTime(ctx, remind) { remind = it } }, label = { Text("تحديد…") })
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() || body.isNotBlank(), onClick = {
                if (remind > 0L && remind <= System.currentTimeMillis()) {
                    error = "اختر وقتاً للتذكير في المستقبل"
                    return@TextButton
                }
                if (!linkedToArticle && lawId.isNotEmpty() && artNo.isNotBlank()) {
                    scope.launch {
                        val art = app.repo.article(lawId, ArabicText.articleKey(artNo.trim()))
                        if (art == null) {
                            error = "لا توجد مادة بهذا الرقم في القانون المختار"
                        } else {
                            val label = laws.firstOrNull { it.id == lawId }?.articleLabel ?: "المادة"
                            commit(art.numberKey, articleTitle(label, art.number))
                        }
                    }
                } else {
                    commit(if (linkedToArticle) note.numberKey else "", if (linkedToArticle) note.number else "")
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("إلغاء") } },
    )
}

// ───────────────────────── مساعدات ─────────────────────────

/** التاسعة صباحاً بعد [days] يوماً من الآن. */
private fun atNine(days: Int): Long =
    Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, days)
        set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

/** اختيار تاريخ ثم وقت بحواري النظام. */
private fun pickDateTime(ctx: Context, initial: Long, onPicked: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = if (initial > 0L) initial else System.currentTimeMillis() + 3_600_000L }
    DatePickerDialog(
        ctx,
        { _, y, m, d ->
            TimePickerDialog(
                ctx,
                { _, h, min ->
                    val cal = Calendar.getInstance().apply {
                        set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0)
                    }
                    onPicked(cal.timeInMillis)
                },
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true,
            ).show()
        },
        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH),
    ).show()
}

private fun shareNoteText(ctx: Context, text: String) {
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    ctx.startActivity(Intent.createChooser(i, "مشاركة الملاحظة"))
}

/** تصدير الملاحظات المعروضة في ملف نصي واحد قابل للمشاركة (FileProvider). */
private fun exportNotesFile(ctx: Context, text: String) {
    runCatching {
        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(java.util.Date())
        val f = File(dir, "notes-$stamp.txt")
        f.writeText(text, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "ملاحظاتي القانونية")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "تصدير الملاحظات"))
    }.onFailure { shareNoteText(ctx, text) }
}
