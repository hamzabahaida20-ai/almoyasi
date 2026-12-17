package ma.juris.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ma.juris.JurisApp
import ma.juris.MainActivity
import ma.juris.R
import ma.juris.core.ArabicText
import ma.juris.data.SettingsStore
import ma.juris.ui.ArticleBadge
import ma.juris.ui.ArticleBody
import ma.juris.ui.articleTitle
import ma.juris.ui.digitsOnly
import ma.juris.ui.theme.JurisTheme
import ma.juris.ui.theme.brand
import ma.juris.ui.theme.widgetPalette

/**
 * ودجت البحث السريع: شريط بحث وزرّان (كلمات وعبارات / رقم المادة). الضغط يفتح [QuickSearchActivity]،
 * وهي نافذة صغيرة تعرض النتائج والمادة كاملة دون فتح التطبيق. ألوانه من لوحة التطبيق وسمته المعتمدتين.
 */
class SearchWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // قراءة الإعدادات خارج الخيط الرئيسي؛ في أسوأ الأحوال نعود للافتراضي.
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val s = runCatching { (context.applicationContext as JurisApp).settings.current() }.getOrNull()
                val theme = s?.themeMode ?: 0
                val accent = s?.accent ?: 3
                val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                val dark = when (theme) { 1 -> false; 2 -> true; else -> systemDark }
                val pal = widgetPalette(accent, dark)
                val app = context.applicationContext as JurisApp
                val lawName = s?.widgetLawId?.takeIf { it.isNotEmpty() }?.let { runCatching { app.repo.law(it)?.shortName }.getOrNull() }
                val hint = if (lawName != null) "ابحث في: $lawName…" else "ابحث في كل القوانين…"
                for (id in ids) manager.updateAppWidget(id, build(context, pal.hero, pal.surface, pal.onVariant, hint))
            } finally {
                pending.finish()
            }
        }
    }

    private fun build(ctx: Context, hero: Int, pill: Int, hint: Int, hintText: String): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_search)
        v.setInt(R.id.w_bg, "setColorFilter", hero)
        v.setInt(R.id.w_pill_bg, "setColorFilter", pill)
        v.setInt(R.id.w_search_ic, "setColorFilter", hint)
        v.setTextColor(R.id.w_hint, hint)
        v.setTextViewText(R.id.w_hint, hintText)
        v.setOnClickPendingIntent(R.id.w_pill, open(ctx, 0, 10))
        v.setOnClickPendingIntent(R.id.w_btn_words, open(ctx, 0, 11))
        v.setOnClickPendingIntent(R.id.w_btn_num, open(ctx, 1, 12))
        return v
    }

    private fun open(ctx: Context, mode: Int, code: Int): PendingIntent {
        val i = Intent(ctx, QuickSearchActivity::class.java)
            .putExtra(QuickSearchActivity.EXTRA_MODE, mode)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        /** يُستدعى عند تغيير المظهر في التطبيق ليتبدّل لون الودجت فوراً. */
        fun refreshAll(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, SearchWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                ctx.sendBroadcast(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                        .setClass(ctx, SearchWidgetProvider::class.java)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                )
            }
        }
    }
}

/** نتيجة بحث سريع: مادة كاملة مع مواضع إبراز عبارة البحث. */
private class QHit(
    val lawId: String, val lawTitle: String, val label: String, val number: String,
    val ordinal: Int, val text: String, val highlights: List<IntRange>,
)

/**
 * البحث السريع من الودجت: نافذة صغيرة فوق الشاشة الرئيسية للهاتف.
 * يبحث برقم المادة أو بعبارة في كل القوانين، ويعرض المادة كاملة بإبراز العبارة، دون فتح التطبيق.
 * زر «فتح في التطبيق» اختياري للانتقال إلى القارئ.
 */
class QuickSearchActivity : ComponentActivity() {
    private val juris: JurisApp get() = application as JurisApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startMode = if (intent?.action == ACTION_NUMBER) 1 else intent?.getIntExtra(EXTRA_MODE, 0) ?: 0
        setContent {
            var s by remember { mutableStateOf<SettingsStore.Settings?>(null) }
            LaunchedEffect(Unit) { s = juris.settings.current() }
            val st = s
            if (st != null) {
                // قفل التطبيق مفعّل ولم يُفتح بعد: نحوّل المستخدم إلى شاشة القفل الأصلية بدل كشف النصوص.
                if (st.appLock && !juris.unlocked) {
                    LaunchedEffect(Unit) {
                        startActivity(Intent(this@QuickSearchActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                } else {
                    JurisTheme(themeMode = st.themeMode, accent = st.accent) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            QuickSearchContent(st, startMode, onClose = { finish() }, onOpenApp = { lawId, ordinal, q -> openInApp(lawId, ordinal, q) })
                        }
                    }
                }
            }
        }
    }

    private fun openInApp(lawId: String, ordinal: Int, q: String) {
        val route = "reader/$lawId/$ordinal?q=" + android.net.Uri.encode(q)
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra("route", route)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        /** اختصار الضغط المطوّل «بحث برقم» */
        const val ACTION_NUMBER = "ma.juris.action.QUICK_NUMBER"
        /** اختصار الضغط المطوّل «بحث بكلمات أو عبارة» */
        const val ACTION_WORDS = "ma.juris.action.QUICK_WORDS"
    }
}

@Composable
private fun QuickSearchContent(
    settings: SettingsStore.Settings,
    startMode: Int,
    onClose: () -> Unit,
    onOpenApp: (lawId: String, ordinal: Int, query: String) -> Unit,
) {
    val app = LocalContext.current.applicationContext as JurisApp
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val b = MaterialTheme.brand
    var mode by remember { mutableStateOf(startMode) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<QHit>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<QHit?>(null) }
    // القانون المختار للبحث ("" = كل القوانين): يُحفظ فيتذكره الودجت في المرة القادمة.
    var scopeLaw by remember { mutableStateOf(settings.widgetLawId) }
    var scopeMenu by remember { mutableStateOf(false) }
    val allLaws by app.lawsState.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    LaunchedEffect(query, mode, scopeLaw, app.preparing) {
        val q = query.trim()
        if (q.isEmpty() || app.preparing) { hits = emptyList(); searched = false; loading = false; return@LaunchedEffect }
        loading = true
        delay(250)
        hits = withContext(Dispatchers.Default) { quickSearch(app, q, mode, scopeLaw) }
        searched = true
        loading = false
    }

    // تمرير النقر خارج اللوحة يغلقها
    Box(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (open != null) open = null else onClose()
            },
    ) {
        Surface(
            modifier = Modifier
                .statusBarsPadding()
                .imePadding()
                .padding(12.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            shape = RoundedCornerShape(28.dp),
            color = cs.surface,
            tonalElevation = 3.dp,
        ) {
            val current = open
            if (current != null) {
                ArticlePanel(
                    h = current, settings = settings, terms = if (mode == 0) ArabicText.terms(query) else emptyList(),
                    onBack = { open = null },
                    onCopy = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("article", "${articleTitle(current.label, current.number)} — ${current.lawTitle}\n\n${current.text}"))
                        Toast.makeText(ctx, "تم نسخ النص", Toast.LENGTH_SHORT).show()
                    },
                    onOpenApp = { onOpenApp(current.lawId, current.ordinal, if (mode == 0) query.trim() else "") },
                )
            } else {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("بحث سريع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = cs.onSurface, modifier = Modifier.weight(1f))
                        IconButton(onClick = onClose) { Icon(Icons.Filled.Clear, contentDescription = "إغلاق", tint = cs.onSurfaceVariant) }
                    }
                    Row(
                        Modifier.fillMaxWidth().background(b.heroTop, RoundedCornerShape(16.dp)).padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("كلمات وعبارات", "رقم المادة").forEachIndexed { i, label ->
                            val on = mode == i
                            Box(
                                Modifier.weight(1f)
                                    .background(if (on) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(12.dp))
                                    .clickable { if (mode != i) { mode = i; query = ""; open = null } }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(label, color = if (on) b.heroTop else androidx.compose.ui.graphics.Color.White, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                    Box {
                        val scopeName = allLaws.firstOrNull { it.id == scopeLaw }?.title
                        Row(
                            Modifier.fillMaxWidth().background(cs.primaryContainer.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                                .clickable { scopeMenu = true }.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("البحث في:", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                            Text(
                                " " + (scopeName ?: "كل القوانين"), color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = cs.primary)
                        }
                        DropdownMenu(expanded = scopeMenu, onDismissRequest = { scopeMenu = false }) {
                            val pick = { id: String ->
                                scopeLaw = id; scopeMenu = false
                                scope.launch {
                                    app.settings.setWidgetLaw(id)
                                    SearchWidgetProvider.refreshAll(app)
                                }
                                Unit
                            }
                            DropdownMenuItem(text = { Text("كل القوانين", fontWeight = if (scopeLaw.isEmpty()) FontWeight.Bold else FontWeight.Normal) }, onClick = { pick("") })
                            allLaws.forEach { l ->
                                DropdownMenuItem(
                                    text = { Text(l.title, fontWeight = if (scopeLaw == l.id) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = { pick(l.id) },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = if (mode == 1) digitsOnly(it) else it },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        placeholder = { Text(if (mode == 1) "رقم المادة، مثال: 12" else "كلمة أو عبارة قانونية…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "مسح") } },
                        keyboardOptions = KeyboardOptions(keyboardType = if (mode == 1) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { }),
                    )
                    when {
                        app.preparing -> Text("جارٍ تجهيز القوانين لأول مرة… لحظات من فضلك.", color = cs.onSurfaceVariant)
                        loading -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.padding(2.dp)) }
                        searched && hits.isEmpty() -> Text("لا توجد نتائج مطابقة. جرّب كلمات أقل أو أبسط.", color = cs.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                        hits.isNotEmpty() -> {
                            Text("${hits.size} نتيجة", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(hits, key = { "${it.lawId}:${it.ordinal}" }) { h -> QHitRow(h, if (mode == 0) ArabicText.terms(query) else emptyList()) { open = h } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QHitRow(h: QHit, terms: List<String>, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val b = MaterialTheme.brand
    val sn = remember(h, terms) { ArabicText.snippet(h.text, terms, before = 40, after = 120) }
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = cs.surfaceContainerLow, border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ArticleBadge(articleTitle(h.label, h.number))
                Text(h.lawTitle, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                remember(sn, b) {
                    buildAnnotatedString {
                        append(sn.text)
                        sn.highlights.forEach { r -> addStyle(SpanStyle(background = b.accentContainer, color = b.onAccentContainer, fontWeight = FontWeight.Bold), r.first, r.last + 1) }
                    }
                },
                style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArticlePanel(
    h: QHit, settings: SettingsStore.Settings, terms: List<String>,
    onBack: () -> Unit, onCopy: () -> Unit, onOpenApp: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArticleBadge(articleTitle(h.label, h.number))
            Text(h.lawTitle, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
            ArticleBody(
                text = h.text, fontScale = settings.fontScale, lineSpacing = settings.lineSpacing,
                family = FontFamily.Default, highlightTerms = terms,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("رجوع") }
            OutlinedButton(onClick = onCopy, modifier = Modifier.weight(1f)) { Text("نسخ") }
            Button(onClick = onOpenApp, modifier = Modifier.weight(1.4f)) { Text("فتح في التطبيق") }
        }
    }
}

/** بحث البحث السريع: حتى 40 نتيجة بترتيب القوانين ثم المواد، بنفس منطق البحث الرئيسي. */
private suspend fun quickSearch(app: JurisApp, q: String, mode: Int, lawId: String): List<QHit> {
    val laws = app.repo.lawsNow().associateBy { it.id }
    val order = laws.keys.withIndex().associate { it.value to it.index }
    if (mode == 1) {
        return app.repo.searchNumber(lawId, q).filter { laws.containsKey(it.lawId) }
            .sortedWith(compareBy({ order[it.lawId] ?: Int.MAX_VALUE }, { it.ordinal }))
            .take(40)
            .map { a -> QHit(a.lawId, laws[a.lawId]?.title ?: a.lawId, laws[a.lawId]?.articleLabel ?: "المادة", a.number, a.ordinal, a.text, emptyList()) }
    }
    val terms = ArabicText.terms(q)
    val phrase = ArabicText.normalize(q)
    var found = app.repo.searchRows(lawId, terms, any = false)
    if (found.isEmpty() && terms.size > 1) found = app.repo.searchRows(lawId, terms, any = true)
    val top = found.filter { laws.containsKey(it.lawId) }
        .map { a ->
            var score = if (a.searchText.contains(phrase)) 1000 else 0
            for (t in terms) {
                var i = a.searchText.indexOf(t)
                if (i >= 0) score += 10
                while (i >= 0) { score++; i = a.searchText.indexOf(t, i + t.length) }
            }
            a to score
        }
        .sortedByDescending { it.second }
        .take(40).map { it.first }
        .sortedWith(compareBy({ order[it.lawId] ?: Int.MAX_VALUE }, { it.ordinal }))
    val texts = app.repo.textsFor(top.map { it.id })
    return top.map { a ->
        val l = laws[a.lawId]
        val full = texts[a.id].orEmpty()
        QHit(a.lawId, l?.title ?: a.lawId, l?.articleLabel ?: "المادة", a.number, a.ordinal, full, ArabicText.highlights(full, terms))
    }
}
