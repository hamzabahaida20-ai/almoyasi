@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package ma.juris.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ma.juris.JurisApp
import ma.juris.core.ArabicText
import ma.juris.data.ArticleEntity
import ma.juris.data.ArticleHead
import ma.juris.data.LawEntity
import ma.juris.data.SettingsStore
import ma.juris.ui.theme.brand

@Composable
fun ReaderScreen(nav: NavHostController, lawId: String, startOrdinal: Int, query: String = "") {
    val app = rememberApp()
    // كلمات البحث القادمة من نتائج الرئيسية: تُبرَز في نص المادة.
    val highlightTerms = remember(query) { ArabicText.terms(query) }
    val settings by app.settings.flow.collectAsState(initial = SettingsStore.Settings())
    var law by remember { mutableStateOf<LawEntity?>(null) }
    // رؤوس المواد فقط (بلا النصوص الكاملة): النص يُحمَّل لكل صفحة عند ظهورها.
    var articles by remember { mutableStateOf<List<ArticleHead>?>(null) }
    LaunchedEffect(lawId) {
        law = app.repo.law(lawId)
        articles = app.repo.headsNow(lawId)
        app.settings.bumpLawUse(lawId) // للاختصارات الأكثر استعمالاً (لا يسجّل شيئاً إن كانت الميزة معطّلة)
    }
    val list = articles
    val l = law

    Column(Modifier.fillMaxSize()) {
        when {
            list == null || l == null -> {
                AppTopBar("…", onBack = { nav.popBackStack() })
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            list.isEmpty() -> {
                AppTopBar(l.title, onBack = { nav.popBackStack() })
                EmptyState("لا توجد مواد في هذا القانون.")
            }
            else -> ReaderContent(nav, app, l, list, startOrdinal, settings, highlightTerms)
        }
    }
}

@Composable
private fun ColumnScope.ReaderContent(
    nav: NavHostController,
    app: JurisApp,
    law: LawEntity,
    list: List<ArticleHead>,
    startOrdinal: Int,
    settings: SettingsStore.Settings,
    highlightTerms: List<String>,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val pager = rememberPagerState(initialPage = startOrdinal.coerceIn(0, list.lastIndex)) { list.size }
    val cur = list[pager.currentPage]
    val darkUi = MaterialTheme.colorScheme.background.luminance() < 0.5f

    // نافذة صغيرة من المواد المحمّلة (الحالية وجارتاها) بدل تحميل القانون كاملاً في الذاكرة.
    val cache = remember(law.id) { mutableStateMapOf<Int, ArticleEntity>() }
    LaunchedEffect(law.id, pager.currentPage) {
        val p = pager.currentPage
        for (q in intArrayOf(p, p + 1, p - 1)) {
            if (q in list.indices && cache[q] == null) {
                app.repo.articleAt(law.id, list[q].ordinal)?.let { cache[q] = it }
            }
        }
        cache.keys.filter { kotlin.math.abs(it - p) > 3 }.forEach { cache.remove(it) }
    }

    // «تابع القراءة» في الرئيسية
    LaunchedEffect(pager.currentPage) { app.settings.setLastRead(law.id, pager.currentPage) }

    val readerFamily = remember(settings.readerFont) { ReaderFonts.resolve(ctx, settings.readerFont) }
    val view = LocalView.current
    DisposableEffect(settings.keepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = previous }
    }

    val favFlow = remember(law.id, cur.numberKey) { app.repo.isFavorite(law.id, cur.numberKey) }
    val fav by favFlow.collectAsState(initial = false)

    remember { ma.juris.data.NotesStore.load(ctx) }
    val allNotes by ma.juris.data.NotesStore.notes.collectAsState()
    val here = allNotes.filter { it.lawId == law.id && it.numberKey == cur.numberKey }
    var editing by remember { mutableStateOf<ma.juris.data.Note?>(null) }
    editing?.let { n -> NoteEditor(n) { editing = null } }

    fun articleText(): String? = cache[pager.currentPage]?.let { art ->
        "${articleTitle(law.articleLabel, art.number)} — ${law.title}\n\n${art.text}" +
            (if (law.source.isNotBlank()) "\n\nالمصدر: ${law.source}" else "")
    }

    AppTopBar(title = law.title, onBack = { nav.popBackStack() })

    // الترتيب الحقيقي للمواد كما استُورد (يشمل «مكرر» والمواد ذات الفقرات)؛ التنقل يتبع هذا الترتيب حرفياً.
    HorizontalPager(
        state = pager,
        modifier = Modifier.weight(1f).fillMaxWidth().warmFilter(settings.warmMode, settings.warmStrength),
        key = { list[it].id },
    ) { page ->
        // يُحمَّل نص الصفحة عند ظهورها إن لم يكن في النافذة بعد.
        LaunchedEffect(law.id, page) {
            if (cache[page] == null) app.repo.articleAt(law.id, list[page].ordinal)?.let { cache[page] = it }
        }
        ArticlePage(law, list[page], cache[page], page, law.articleCount, settings.fontScale, settings.lineSpacing, readerFamily, highlightTerms)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // ملاحظات هذه المادة تظهر تلقائياً
            if (settings.notesEnabled) {
                here.take(2).forEach { n ->
                    androidx.compose.material3.TextButton(onClick = { editing = n }, modifier = Modifier.fillMaxWidth()) {
                        Text("📝 " + n.title.ifEmpty { n.body }, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = {
                        editing = ma.juris.data.Note(System.currentTimeMillis(), "", "", law.id, cur.numberKey, articleTitle(law.articleLabel, cur.number))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("إضافة ملاحظة") }
            }
            // التنقل بين المواد بترتيب القانون الحقيقي
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                    enabled = pager.currentPage > 0,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("السابقة")
                }
                Button(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    enabled = pager.currentPage < list.lastIndex,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text("الموالية")
                    Spacer(Modifier.size(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                BarAction(
                    if (fav) Icons.Filled.Star else Icons.Filled.StarBorder,
                    if (fav) "إزالة من المفضلة" else "المفضلة", Modifier.weight(1f),
                    tint = if (fav) Color(0xFFFFC107) else MaterialTheme.colorScheme.onSurfaceVariant,
                ) { scope.launch { app.repo.toggleFavorite(law.id, cur.numberKey) } }
                if (settings.compareEnabled) {
                    BarAction(Icons.Filled.SwapVert, "مقارنة", Modifier.weight(1f)) {
                        nav.navigate("compare?lawId=${law.id}&ordinal=${cur.ordinal}")
                    }
                }
                BarAction(Icons.Filled.ContentCopy, "نسخ", Modifier.weight(1f)) {
                    articleText()?.let {
                        clipboard.setText(AnnotatedString(it))
                        Toast.makeText(ctx, "تم نسخ النص", Toast.LENGTH_SHORT).show()
                    }
                }
                BarAction(Icons.Filled.Share, "مشاركة", Modifier.weight(1f)) {
                    val art = cache[pager.currentPage] ?: return@BarAction
                    val pal = ma.juris.ui.theme.widgetPalette(settings.accent, darkUi)
                    val ttl = articleTitle(law.articleLabel, art.number)
                    scope.launch {
                        val uri = try {
                            withContext(Dispatchers.Default) {
                                ma.juris.share.ArticleImage.render(ctx, ttl, law.title, art.text, law.source, pal)
                            }
                        } catch (e: Exception) { null }
                        if (uri == null) {
                            Toast.makeText(ctx, "تعذّر إنشاء الصورة", Toast.LENGTH_SHORT).show()
                        } else {
                            val i = Intent(Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            ctx.startActivity(Intent.createChooser(i, "مشاركة المادة كصورة"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    val c = if (enabled) tint else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier.clip(MaterialTheme.shapes.medium).clickable(enabled = enabled, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = c, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1)
    }
}

@Composable
private fun ArticlePage(law: LawEntity, head: ArticleHead, art: ArticleEntity?, index: Int, total: Int, fontScale: Float, lineSpacing: Float, family: FontFamily, highlightTerms: List<String>) {
    // الترويسة تظهر فوراً من رأس المادة، والنص يظهر حال وصوله من القاعدة (ميلي ثوانٍ).
    val shell = art ?: remember(head.id) {
        ArticleEntity(
            id = head.id, lawId = law.id, ordinal = head.ordinal, number = head.number,
            numberKey = head.numberKey, heading = head.heading, text = "", searchText = "",
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ArticleHeader(law, shell, index, total)
        if (art != null) {
            FlatCard(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.FormatQuote, contentDescription = null, tint = MaterialTheme.brand.accent, modifier = Modifier.size(30.dp))
                        ArticleBody(art.text, fontScale, lineSpacing, family, highlightTerms = highlightTerms)
                    }
                }
            }
            SourceNote(law)
        }
        Spacer(Modifier.size(6.dp))
    }
}

class FontChoice(val key: String, val label: String)

/**
 * خطوط القراءة: «الافتراضي» و«Serif» من النظام، وأي خط تضعه في `app/src/main/assets/fonts/`
 * (ملفات .ttf أو .otf) يظهر تلقائياً في الإعدادات باسم الملف، دون أي تعديل في الكود.
 * مثال: `Sakkal_Majalla.ttf` يظهر باسم «Sakkal Majalla».
 */
object ReaderFonts {
    private val cache = HashMap<String, FontFamily>()

    fun available(ctx: Context): List<FontChoice> {
        val custom = (ctx.assets.list("fonts") ?: emptyArray())
            .filter { (it.endsWith(".ttf", true) || it.endsWith(".otf", true)) && !it.substringBeforeLast('.').endsWith("_Bold", true) }
            .sorted()
            .map { FontChoice(it, it.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()) }
        return listOf(FontChoice("default", "الافتراضي"), FontChoice("serif", "Serif (مزخرف)")) + custom
    }

    /** يرجع عائلة الخط؛ إن فُقد الملف أو تعذّر تحميله يرجع الخط الافتراضي دون أن ينهار التطبيق. */
    fun resolve(ctx: Context, key: String): FontFamily = synchronized(cache) {
        when (key) {
            "default" -> FontFamily.Default
            "serif" -> FontFamily.Serif
            else -> cache.getOrPut(key) {
                try {
                    // إن وُجد ملف «الاسم_Bold» بجانب الخط فيُستعمل للخط الغليظ (نسخ ثابتة أخف من الخط المتغيّر)
                    val base = key.substringBeforeLast('.')
                    val ext = key.substringAfterLast('.')
                    val bold = (ctx.assets.list("fonts") ?: emptyArray()).firstOrNull { it.equals("${base}_Bold.$ext", true) }
                    if (bold != null) {
                        FontFamily(
                            androidx.compose.ui.text.font.Font(
                                "fonts/$key",
                                ctx.assets,
                                androidx.compose.ui.text.font.FontWeight.Normal
                            ),
                            androidx.compose.ui.text.font.Font(
                                "fonts/$bold",
                                ctx.assets,
                                androidx.compose.ui.text.font.FontWeight.Bold
                            ),
                        )
                    } else {
                        FontFamily(Typeface.createFromAsset(ctx.assets, "fonts/$key"))
                    }
                } catch (e: Exception) {
                    FontFamily.Default
                }
            }
        }
    }
}
