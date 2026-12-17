@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ma.juris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ma.juris.core.ArabicText
import ma.juris.core.TextDiff
import ma.juris.data.ArticleEntity

/** مصدر أحد النصين: مادة من التطبيق (قانون + رقم)، أو نص حرّ يلصقه المستخدم (مثلاً نسخة قديمة من المادة). */
private class CompareSlot {
    var mode by mutableIntStateOf(0)
    var lawId by mutableStateOf("")
    var number by mutableStateOf("")
    var free by mutableStateOf("")
    var article by mutableStateOf<ArticleEntity?>(null)

    val text: String get() = if (mode == 1) free else article?.text.orEmpty()

    fun swapWith(o: CompareSlot) {
        val m = mode; mode = o.mode; o.mode = m
        val l = lawId; lawId = o.lawId; o.lawId = l
        val n = number; number = o.number; o.number = n
        val f = free; free = o.free; o.free = f
        val a = article; article = o.article; o.article = a
    }
}

/**
 * «مقارنة نصين» (ميزة اختيارية تُفعَّل من الإعدادات): نصان من مواد التطبيق أو نص ملصوق،
 * فتظهر الكلمات المختلفة مبرزة في كل نص مع نسبة التشابه.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CompareScreen(nav: NavHostController, lawId: String, ordinal: Int) {
    val app = rememberApp()
    val s by app.settingsState.collectAsState()
    val laws by app.lawsState.collectAsState()
    val a = remember { CompareSlot() }
    val b = remember { CompareSlot() }

    LaunchedEffect(lawId, ordinal) {
        if (lawId.isNotEmpty() && ordinal >= 0) {
            app.repo.articleAt(lawId, ordinal)?.let { art -> a.lawId = lawId; a.number = art.number; a.article = art }
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("مقارنة نصين", onBack = { nav.popBackStack() })
        if (!s.compareEnabled) {
            EmptyState("ميزة المقارنة معطّلة. فعّلها من الإعدادات ← ميزات إضافية.", icon = Icons.Filled.SwapVert)
            return@Column
        }
        val ta = a.text
        val tb = b.text
        val result by produceState<TextDiff.Result?>(null, ta, tb) {
            value = if (ta.isBlank() || tb.isBlank()) null else withContext(Dispatchers.Default) { TextDiff.diff(ta, tb) }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SlotCard("النص السابق", a, laws, app)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = { a.swapWith(b) }) {
                    Icon(Icons.Filled.SwapVert, contentDescription = null)
                    Text("  تبديل النصين")
                }
            }
            SlotCard("النص الجديد", b, laws, app)

            val r = result
            when {
                ta.isBlank() || tb.isBlank() -> EmptyState("اختر النصين لتظهر الاختلافات بينهما.", icon = Icons.Filled.SwapVert)
                r == null -> Text("جارٍ المقارنة…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> DiffResult(r, ta)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SlotCard(title: String, slot: CompareSlot, laws: List<ma.juris.data.LawEntity>, app: ma.juris.JurisApp) {
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }

    // تحليل الرقم المكتوب إلى مادة (بعد توقف قصير عن الكتابة)
    LaunchedEffect(slot.mode, slot.lawId, slot.number) {
        if (slot.mode != 0) return@LaunchedEffect
        if (slot.lawId.isEmpty() || slot.number.isBlank()) { slot.article = null; return@LaunchedEffect }
        if (slot.article?.number == slot.number && slot.article?.lawId == slot.lawId) return@LaunchedEffect
        delay(250)
        slot.article = app.repo.searchNumber(slot.lawId, slot.number).firstOrNull()
    }

    FlatCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = cs.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = slot.mode == 0, onClick = { slot.mode = 0 }, label = { Text("مادة من التطبيق") })
                FilterChip(selected = slot.mode == 1, onClick = { slot.mode = 1 }, label = { Text("نص ملصوق") })
            }
            if (slot.mode == 0) {
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            laws.firstOrNull { it.id == slot.lawId }?.title ?: "اختر القانون…",
                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = menu, onDismissRequest = { menu = false },
                        modifier = Modifier.heightIn(max = 320.dp), shape = RoundedCornerShape(20.dp),
                    ) {
                        laws.forEach { l ->
                            DropdownMenuItem(
                                text = { Text(l.title, fontWeight = if (l.id == slot.lawId) FontWeight.Bold else FontWeight.Normal) },
                                onClick = { slot.lawId = l.id; menu = false },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = slot.number, onValueChange = { slot.number = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                    label = { Text("رقم المادة أو الفصل (مثال: 12 أو 12 مكرر)") },
                )
                val art = slot.article
                val law = laws.firstOrNull { it.id == slot.lawId }
                if (art != null && law != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArticleBadge(articleTitle(law.articleLabel, art.number))
                        Text(
                            art.text.replace('\n', ' '), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                    }
                } else if (slot.lawId.isNotEmpty() && slot.number.isNotBlank()) {
                    Text("لا توجد مادة بهذا الرقم في هذا القانون.", style = MaterialTheme.typography.bodySmall, color = cs.error)
                }
            } else {
                OutlinedTextField(
                    value = slot.free, onValueChange = { slot.free = it },
                    modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10, shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("الصق النص هنا (مثلاً نسخة قديمة من المادة)…") },
                )
            }
        }
    }
}

@Composable
private fun DiffResult(r: TextDiff.Result, oldText: String) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.luminance() < 0.5f
    val add = if (dark) Color(0xFF1B4D2A) to Color(0xFFA5D6A7) else Color(0xFFC8E6C9) to Color(0xFF1B5E20)
    val rep = if (dark) Color(0xFF5A3300) to Color(0xFFFFCC80) else Color(0xFFFFE0B2) to Color(0xFF8A4B00)
    val del = cs.surfaceVariant to cs.onSurfaceVariant
    fun colors(k: TextDiff.Kind) = when (k) {
        TextDiff.Kind.ADDED -> add
        TextDiff.Kind.REPLACED -> rep
        else -> del
    }
    var showFull by remember(r) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlatCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (r.identical) "النصان متطابقان (مع تجاهل التشكيل وعلامات الترقيم)"
                    else "عدد الاختلافات: ${r.changes.size}  •  نسبة التشابه ${r.similarity}%",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { showFull = !showFull }) {
                    Text(if (showFull) "إخفاء النصين الكاملين" else "عرض النصين كاملين")
                }
            }
        }

        r.changes.forEachIndexed { index, ch ->
            val (bg, fg) = colors(ch.kind)
            val label = when (ch.kind) {
                TextDiff.Kind.ADDED -> "إضافة"
                TextDiff.Kind.REPLACED -> "استبدال"
                else -> "حذف"
            }
            FlatCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${index + 1}. $label", color = fg, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    if (ch.context.isNotEmpty()) {
                        Text("بعد: «…${ch.context}»", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    ChangeBlock(
                        if (ch.kind == TextDiff.Kind.DELETED) "النص السابق (العبارة المحذوفة)" else "النص السابق",
                        ch.before.ifEmpty { "لا توجد عبارة مقابلة" }, cs.surfaceVariant, cs.onSurface,
                    )
                    ChangeBlock(
                        "النص الجديد",
                        ch.after.ifEmpty { "حُذفت العبارة" }, bg, fg,
                    )
                }
            }
        }

        if (showFull) {
            val newText = buildAnnotatedString {
                for (part in r.newParts) {
                    if (part.kind == TextDiff.Kind.SAME) append(part.text)
                    else {
                        val (bg, fg) = colors(part.kind)
                        withStyle(SpanStyle(background = bg, color = fg, fontWeight = FontWeight.Bold)) { append(part.text) }
                    }
                }
            }
            FullPane("النص السابق", AnnotatedString(oldText.trim()))
            FullPane("النص الجديد", newText)
        }
    }
}

@Composable
private fun ChangeBlock(title: String, body: String, bg: Color, fg: Color) {
    Column(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(10.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.Bold)
        SelectionContainer { Text(body, style = MaterialTheme.typography.bodyLarge, color = fg) }
    }
}

@Composable
private fun FullPane(title: String, text: AnnotatedString) {
    FlatCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge, lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.25f) }
        }
    }
}
