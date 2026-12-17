@file:OptIn(ExperimentalMaterial3Api::class)

package ma.juris.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import ma.juris.core.ArabicText
import ma.juris.data.ArticleHead
import ma.juris.ui.theme.brand

/** صف في تبويب القوانين: عنوان تصنيف (عند التجميع) أو بطاقة قانون. */
private sealed class LawsListRow(val key: String) {
    class Header(val id: String, val title: String) : LawsListRow("hdr-$id")
    class Item(val law: ma.juris.data.LawEntity) : LawsListRow("law-${law.id}")
}

@Composable
fun LawsScreen(nav: NavHostController) {
    val app = rememberApp()
    val laws by app.lawsState.collectAsState()
    val settings by app.settingsState.collectAsState()
    var q by remember { mutableStateOf("") }
    // الترتيب المختار في الإعدادات (افتراضي / الأكثر مواداً / يدوي) ثم، إن فُعِّل، التجميع حسب التصنيفات.
    val rows = remember(laws, q, settings.lawsSort, settings.lawsManualOrder, settings.lawsGroupByCategory) {
        val filtered = if (q.isBlank()) laws else {
            val n = ArabicText.normalize(q)
            laws.filter { ArabicText.normalize(it.title).contains(n) }
        }
        val ordered = ma.juris.core.LawOrdering.order(
            filtered, settings.lawsSort, ma.juris.core.LawOrdering.parse(settings.lawsManualOrder),
            { it.id }, { it.articleCount },
        )
        if (settings.lawsGroupByCategory) {
            ma.juris.core.groupByCategory(ordered) { it.id }.flatMap { (c, list) ->
                listOf<LawsListRow>(LawsListRow.Header(c.id, c.title)) + list.map { LawsListRow.Item(it) }
            }
        } else ordered.map { LawsListRow.Item(it) }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHero("القوانين", "تصفح القوانين المغربية المتوفرة دون إنترنت", Icons.Filled.Balance) {
            HeroSearchField(q, { q = it }, "بحث عن قانون...")
        }
        when {
            laws.isEmpty() -> EmptyState("لا توجد قوانين محمّلة في التطبيق بعد. استورد حزمة نص قانوني من الإعدادات.", icon = Icons.Filled.Gavel) {
                Button(onClick = { nav.navigate("settings") }) { Text("فتح الإعدادات") }
            }
            rows.isEmpty() -> EmptyState("لا يوجد قانون بهذا الاسم.", icon = Icons.Filled.Search)
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(rows, key = { it.key }, contentType = { it is LawsListRow.Header }) { row ->
                    when (row) {
                        is LawsListRow.Header -> Row(
                            Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(categoryIconVector(row.id), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                row.title, style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        is LawsListRow.Item -> LawCard(row.law, onClick = { nav.navigate("law/${row.law.id}") }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
fun LawScreen(nav: NavHostController, lawId: String) {
    val app = rememberApp()
    val ctx = LocalContext.current
    val law by app.lawsState.collectAsState()
    val current = law.firstOrNull { it.id == lawId }
    val heads by app.repo.heads(lawId).collectAsState(initial = emptyList<ArticleHead>())
    var goTo by remember { mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(lawId) { app.settings.bumpLawUse(lawId) }

    fun jump() {
        val key = ArabicText.articleKey(goTo)
        val h = heads.firstOrNull { it.numberKey == key }
        if (h == null) Toast.makeText(ctx, "لم يتم العثور على هذه المادة في هذا القانون", Toast.LENGTH_SHORT).show()
        else nav.navigate("reader/$lawId/${h.ordinal}")
    }

    val rows = remember(heads, current?.articleLabel) { buildLawRows(heads, current?.articleLabel ?: "المادة") }

    Column(Modifier.fillMaxSize()) {
        if (current == null) {
            AppTopBar("القانون", onBack = { nav.popBackStack() })
            return@Column
        }
        ScreenHero(
            title = current.title,
            subtitle = "اختر ${current.articleLabel} الذي تريد مراجعته",
            icon = Icons.Filled.Balance,
            iconTint = MaterialTheme.brand.accent,
            iconSize = 64,
            trailing = {
                val isFav by app.repo.isFavorite(lawId, FavKeys.LAW).collectAsState(initial = false)
                val scopeFav = rememberCoroutineScope()
                IconButton(onClick = { scopeFav.launch { app.repo.toggleFavorite(lawId, FavKeys.LAW) } }) {
                    Icon(
                        if (isFav) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (isFav) "إزالة القانون من المفضلة" else "إضافة القانون إلى المفضلة",
                        tint = if (isFav) Color(0xFFFFC107) else Color.White,
                    )
                }
            },
        ) {
            if (heads.isNotEmpty()) {
                HeroSearchField(
                    goTo, { goTo = it }, "انتقل إلى ${current.articleLabel} رقم…",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { jump() }),
                )
            }
        }
        if (heads.isEmpty()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
                item {
                    EmptyState("لا توجد مواد محمّلة لهذا القانون بعد. استورد حزمة النص الرسمي من الإعدادات (انظر README).") {
                        Button(onClick = { nav.navigate("settings") }) { Text("فتح الإعدادات") }
                    }
                }
            }
        } else {
            // الصفوف مُجهَّزة مرة واحدة (لا تُعاد عند كل ضغطة مفتاح في خانة الانتقال)، ولكل صف مفتاح ثابت ونوع محتوى.
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rows, key = { it.key }, contentType = { it is LawRow.Heading }) { row ->
                    when (row) {
                        is LawRow.Heading -> Text(
                            row.text,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp, start = 4.dp),
                        )
                        is LawRow.Article -> LawArticleRow(row) { nav.navigate("reader/$lawId/${row.ordinal}") }
                    }
                }
            }
        }
    }
}

/** صف في قائمة مواد القانون: عنوان باب أو مادة، بنصوص جاهزة لا تُبنى أثناء الرسم. */
private sealed class LawRow(val key: String) {
    class Heading(id: Long, val text: String) : LawRow("h-$id")
    class Article(id: Long, val ordinal: Int, val title: String, val preview: String) : LawRow("a-$id")
}

private fun buildLawRows(heads: List<ArticleHead>, label: String): List<LawRow> {
    val out = ArrayList<LawRow>(heads.size + 16)
    var last = ""
    for (h in heads) {
        if (h.heading.isNotBlank() && h.heading != last) {
            last = h.heading
            out.add(LawRow.Heading(h.id, h.heading))
        }
        out.add(LawRow.Article(h.id, h.ordinal, articleTitle(label, h.number), h.preview))
    }
    return out
}

@Composable
private fun LawArticleRow(row: LawRow.Article, onClick: () -> Unit) {
    FlatCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArticleBadge(row.title, Modifier.widthIn(min = 92.dp))
            Text(
                row.preview,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CircleChevron()
        }
    }
}
