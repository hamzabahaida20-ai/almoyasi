@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ma.juris.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ma.juris.JurisApp
import ma.juris.R
import ma.juris.core.ArabicText
import ma.juris.core.groupByCategory
import ma.juris.core.shortenLawTitle
import ma.juris.data.LawEntity
import ma.juris.ui.theme.brand

// ───────────────────────── نموذج البحث (يعمل في الرئيسية فقط) ─────────────────────────

class SearchHit(
    val lawId: String,
    val lawTitle: String,
    val label: String,
    val number: String,
    val ordinal: Int,
    /** نص المادة كاملاً */
    val text: String,
    val highlights: List<IntRange>,
)

/** يحوّل الأرقام العربية-الهندية (٠-٩ و۰-۹) إلى الفرنسية/اللاتينية (0-9) ويُبقي الأرقام وحدها. */
fun digitsOnly(s: String): String {
    val sb = StringBuilder()
    for (c in s) {
        when (c) {
            in '0'..'9' -> sb.append(c)
            in '\u0660'..'\u0669' -> sb.append('0' + (c - '\u0660'))
            in '\u06F0'..'\u06F9' -> sb.append('0' + (c - '\u06F0'))
        }
    }
    return sb.toString()
}

class SearchViewModel(private val app: JurisApp) : ViewModel() {
    var query by mutableStateOf("")
    /** true = جميع القوانين، false = قانون محدد يختاره المستخدم من القوانين المدرجة فعلاً */
    var scopeAll by mutableStateOf(true)
    var lawId by mutableStateOf("")
    /** 0 = كلمات وعبارات، 1 = رقم المادة */
    var mode by mutableStateOf(0)
    var hits by mutableStateOf<List<SearchHit>>(emptyList())
    var partial by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var searched by mutableStateOf(false)
    private var job: Job? = null

    init {
        viewModelScope.launch { mode = app.settings.current().searchMode }
    }

    fun changeMode(m: Int) {
        if (m == mode) return
        mode = m
        clear()
    }

    private var lastSig = ""

    fun trigger() {
        // العودة إلى الرئيسية بنفس الاستعلام لا تعيد البحث: النتائج محفوظة في النموذج.
        if (searched && "$query|$lawId|$scopeAll|$mode" == lastSig) return
        job?.cancel()
        job = viewModelScope.launch {
            delay(250)
            run()
        }
    }

    fun clear() {
        lastSig = ""
        job?.cancel()
        query = ""
        hits = emptyList()
        partial = false
        searched = false
        loading = false
    }

    private suspend fun run() {
        val sig = "$query|$lawId|$scopeAll|$mode"
        val q = query.trim()
        if (q.isEmpty() || (!scopeAll && lawId.isEmpty())) {
            hits = emptyList()
            partial = false
            searched = false
            loading = false
            return
        }
        loading = true
        val laws = app.repo.lawsNow().associateBy { it.id }
        val lawOrder = laws.keys.withIndex().associate { it.value to it.index }
        val currentMode = mode
        val scopeLaw = if (scopeAll) "" else lawId
        var isPartial = false
        val result = withContext(Dispatchers.Default) {
            if (currentMode == 1) {
                app.repo.searchNumber(scopeLaw, q)
                    .filter { laws.containsKey(it.lawId) }
                    .map { a ->
                        val l = laws[a.lawId]
                        SearchHit(
                            a.lawId, l?.title ?: a.lawId, l?.articleLabel ?: "المادة", a.number, a.ordinal,
                            a.text, emptyList(),
                        )
                    }
            } else {
                val terms = ArabicText.terms(q)
                val phrase = ArabicText.normalize(q)
                var found = app.repo.searchRows(scopeLaw, terms, any = false)
                if (found.isEmpty() && terms.size > 1) {
                    found = app.repo.searchRows(scopeLaw, terms, any = true)
                    isPartial = found.isNotEmpty()
                }
                // المرحلة 1: ترتيب بأعمدة خفيفة. المرحلة 2: النص الكامل لأفضل 300 نتيجة فقط.
                val top = found
                    .filter { laws.containsKey(it.lawId) }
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
                    .take(300)
                    .map { it.first }
                    // العرض بترتيب القوانين ثم بترتيب المواد (الأولى فالتي تليها)
                    .sortedWith(compareBy<ma.juris.data.SearchRow>({ lawOrder[it.lawId] ?: Int.MAX_VALUE }, { it.ordinal }))
                val texts = app.repo.textsFor(top.map { it.id })
                top.map { a ->
                    val l = laws[a.lawId]
                    val full = texts[a.id].orEmpty()
                    SearchHit(
                        a.lawId, l?.title ?: a.lawId, l?.articleLabel ?: "المادة", a.number, a.ordinal,
                        full, ArabicText.highlights(full, terms),
                    )
                }
            }
        }
        lastSig = sig
        hits = result
        partial = isPartial
        searched = true
        loading = false
    }

    companion object {
        fun factory(app: JurisApp): ViewModelProvider.Factory = viewModelFactory {
            initializer { SearchViewModel(app) }
        }
    }
}

// ───────────────────────── الشاشة الرئيسية ─────────────────────────
// الصفحة مضغوطة بحيث تظهر عناصرها كاملة دون تمرير عمودي؛ المنطقة السفلية وحدها تتمرر عند الضرورة القصوى
// (نتائج البحث، أو قائمة طويلة جداً).

/** تكبير الشاشة الرئيسية كلها (النصوص والأيقونات والمسافات معاً) فتبقى متناسقة: 1.0 = 100%، 1.2 = 120%. */
private const val HOME_ZOOM = 1.2f

/** عدد بطاقات التصنيف في الصف: ثلاث بعد التكبير حتى يتسع اسم التصنيف دون قطع. */
private const val CATS_PER_ROW = 3

@Composable
fun HomeScreen(nav: NavHostController) {
    val d = LocalDensity.current
    val zoomed = remember(d.density, d.fontScale) { Density(d.density * HOME_ZOOM, d.fontScale) }
    CompositionLocalProvider(LocalDensity provides zoomed) { HomeContent(nav) }
}

@Composable
private fun HomeContent(nav: NavHostController) {
    val app = rememberApp()
    val vm: SearchViewModel = viewModel(factory = SearchViewModel.factory(app))
    val laws by app.lawsState.collectAsState()
    val settings by app.settingsState.collectAsState()
    val focus = LocalFocusManager.current
    val cs = MaterialTheme.colorScheme
    val b = MaterialTheme.brand

    var typeMenu by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    var catsExpanded by remember { mutableStateOf(false) }
    val categories = remember(laws) { groupByCategory(laws) { it.id } }
    // لا يُفتح أي تصنيف تلقائياً: تظهر قوانين التصنيف عند الضغط عليه، ويخفيها الضغط الثاني عليه.
    var catId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vm.query, vm.lawId, vm.scopeAll, vm.mode) { vm.trigger() }

    val searching = vm.query.isNotBlank()
    val lastLaw = laws.firstOrNull { it.id == settings.lastLawId }
    val chosenLaw = laws.firstOrNull { it.id == vm.lawId }
    // التصنيفات لا تظهر إلا عند اختيار «قانون محدد»؛ وأثناء البحث تُطوى بعد اختيار القانون.
    val showPicker = !vm.scopeAll && (!searching || pickerOpen || vm.lawId.isEmpty())
    val hint = when {
        vm.mode == 1 -> "رقم المادة، مثال: 12"
        !vm.scopeAll && chosenLaw != null -> "ابحث في " + chosenLaw.shortName.ifEmpty { chosenLaw.title } + "…"
        else -> "ابحث عن قانون أو مادة…"
    }

    Column(Modifier.fillMaxSize()) {
        // ── الترويسة المضغوطة + لوحة البحث العائمة ──
        Box(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 22.dp)
                    .background(
                        Brush.verticalGradient(listOf(b.heroTop, b.heroBottom)),
                        RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
                    )
                    .statusBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 34.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.home_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = b.onHero, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            stringResource(R.string.home_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = b.onHero.copy(alpha = 0.88f),
                        )
                    }
                    HomeEmblem()
                }
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(24.dp),
                color = cs.surface,
                shadowElevation = 6.dp,
            ) {
                Row(
                    Modifier.fillMaxHeight().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    BasicTextField(
                        value = vm.query,
                        onValueChange = { vm.query = if (vm.mode == 1) digitsOnly(it) else it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
                        cursorBrush = SolidColor(cs.primary),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (vm.mode == 1) KeyboardType.Number else KeyboardType.Text,
                            imeAction = ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(onSearch = {
                            vm.trigger()
                            focus.clearFocus()
                        }),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (vm.query.isEmpty()) {
                                    Text(hint, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                inner()
                            }
                        },
                    )
                    if (vm.query.isNotEmpty()) {
                        IconButton(onClick = { vm.clear() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Clear, contentDescription = "مسح", modifier = Modifier.size(18.dp))
                        }
                    }
                    // نوع البحث: بالكلمات والعبارات، أو برقم المادة
                    Box {
                        IconButton(onClick = { typeMenu = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Tune, contentDescription = "نوع البحث", tint = cs.primary, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                            listOf("كلمات وعبارات", "رقم المادة").forEachIndexed { i, label ->
                                DropdownMenuItem(
                                    text = { Text(label, fontWeight = if (vm.mode == i) FontWeight.Bold else FontWeight.Normal) },
                                    leadingIcon = { if (vm.mode == i) Icon(Icons.Filled.Check, contentDescription = null, tint = cs.primary) },
                                    onClick = { vm.changeMode(i); typeMenu = false },
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── نطاق البحث: جميع القوانين / قانون محدد ──
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ScopePill("جميع القوانين", Icons.Filled.Balance, vm.scopeAll, Modifier.weight(1f)) {
                vm.scopeAll = true
                pickerOpen = false
            }
            ScopePill("قانون محدد", Icons.Filled.Description, !vm.scopeAll, Modifier.weight(1f)) { vm.scopeAll = false }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // ── شريط القانون المختار أثناء البحث ──
            if (!vm.scopeAll && searching && !pickerOpen && vm.lawId.isNotEmpty()) {
                item(key = "chosen-law") {
                    Surface(
                        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = cs.primaryContainer.copy(alpha = 0.5f),
                    ) {
                        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "البحث في: " + (chosenLaw?.title ?: ""),
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer,
                            )
                            TextButton(onClick = { pickerOpen = true }) { Text("تغيير") }
                        }
                    }
                }
            }

            // ── التصنيفات القانونية (ثلاثة في الصف بعد التكبير) وقوانين التصنيف المضغوط عليه فقط ──
            if (showPicker && categories.isNotEmpty()) {
                item(key = "cats-head") {
                    SectionHeader(
                        "التصنيفات القانونية", null,
                        if (categories.size > CATS_PER_ROW * 2) (if (catsExpanded) "عرض أقل" else "عرض الكل") else null,
                    ) { catsExpanded = !catsExpanded }
                }
                items(
                    (if (catsExpanded) categories else categories.take(CATS_PER_ROW * 2)).chunked(CATS_PER_ROW),
                    key = { row -> "cats-" + row.first().first.id },
                ) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (c, _) ->
                            CategoryCard(
                                c.title, selected = c.id == catId, modifier = Modifier.weight(1f),
                                icon = { CategoryIcon(c.id) },
                            ) { catId = if (catId == c.id) null else c.id }
                        }
                        repeat(CATS_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                val open = categories.firstOrNull { it.first.id == catId }
                if (open != null) {
                    item(key = "laws-head") { SectionHeader(open.first.title, categoryIconVector(open.first.id), null) {} }
                    item(key = "laws-grid") {
                        LawGrid(open.second, selectedId = vm.lawId) { l ->
                            vm.lawId = l.id
                            pickerOpen = false
                        }
                    }
                }
            }

            // ── اختصارات القوانين الأكثر استعمالاً (ميزة اختيارية؛ لا تظهر أثناء البحث) ──
            if (settings.shortcutsEnabled && !searching && laws.isNotEmpty()) {
                val ids = ma.juris.core.LawShortcuts.pick(
                    laws.map { it.id }, settings.shortcutsAuto, settings.shortcutsPinned, settings.lawUse, settings.shortcutsCount,
                )
                if (ids.isNotEmpty()) {
                    item(key = "law-shortcuts") {
                        LawShortcutsRow(
                            laws = ids.mapNotNull { id -> laws.firstOrNull { it.id == id } },
                            onOpen = { nav.navigate("law/$it") },
                            onCustomize = { nav.navigate("settings") },
                        )
                    }
                }
            }

        if (searching) {
            // ── نتائج البحث ──
            when {
                !vm.scopeAll && vm.lawId.isEmpty() -> item {
                    EmptyState("اختر القانون الذي تريد البحث فيه من القائمة أعلاه.", icon = Icons.Filled.Search)
                }
                vm.loading -> item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                vm.searched && vm.hits.isEmpty() -> item {
                    EmptyState(
                        if (vm.mode == 1) "لا توجد مادة بهذا الرقم في النطاق المحدد."
                        else "لا توجد نتائج مطابقة في النطاق المحدد. جرّب كلمات أقل أو أبسط.",
                        icon = Icons.Filled.Search,
                    )
                }
                vm.searched -> {
                    item {
                        Text(
                            (if (vm.partial) "لا توجد مادة تحوي كل الكلمات؛ هذه مواد تحوي بعضها — " else "") + "${vm.hits.size} نتيجة",
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }
                    items(vm.hits, key = { it.lawId + "|" + it.ordinal }) { h ->
                        HitCard(h, Modifier.padding(horizontal = 16.dp)) {
                            // في البحث بالكلمات نمرّر عبارة البحث لتُبرَز داخل المادة عند فتحها.
                            val q = if (vm.mode == 0) android.net.Uri.encode(vm.query.trim()) else ""
                            nav.navigate("reader/${h.lawId}/${h.ordinal}?q=$q")
                        }
                    }
                }
            }
        } else {
            // ── محتوى الرئيسية الافتراضي: بسيط ──
            if (laws.isEmpty() && app.preparing) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text("جارٍ تجهيز القوانين… (أول تشغيل فقط)", color = cs.onSurfaceVariant)
                    }
                }
            } else if (laws.isEmpty()) {
                item {
                    EmptyState(
                        "لا توجد قوانين في التطبيق بعد. استورد حزمة نص قانوني رسمي من الإعدادات لتبدأ البحث.",
                        icon = Icons.Filled.AutoStories,
                    ) {
                        TextButton(onClick = { nav.navigate("settings") }) { Text("فتح الإعدادات") }
                    }
                }
            }

            if (lastLaw != null && (vm.scopeAll || catId == null)) {
                item(key = "continue-reading") {
                    ContinueReadingCard(lastLaw.title.ifEmpty { lastLaw.shortName }) {
                        nav.navigate("reader/${lastLaw.id}/${settings.lastOrdinal}")
                    }
                }
            }
        }
        }
    }
}

// ───────────────────────── مكوّنات الرئيسية (مضغوطة) ─────────────────────────

/** شعار الترويسة: ميزان ذهبي داخل حلقة. */
@Composable
private fun HomeEmblem() {
    val b = MaterialTheme.brand
    Box(
        Modifier
            .size(52.dp)
            .border(2.dp, b.accent.copy(alpha = 0.9f), CircleShape)
            .background(Color.White.copy(alpha = 0.08f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Balance, contentDescription = null, tint = b.accent, modifier = Modifier.size(32.dp))
    }
}

@Composable
private fun ScopePill(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) cs.primary else cs.surface,
        border = if (selected) null else BorderStroke(1.dp, cs.outlineVariant),
        shadowElevation = if (selected) 4.dp else 0.dp,
    ) {
        Row(
            Modifier.padding(vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) cs.onPrimary else cs.primary, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (selected) cs.onPrimary else cs.onSurface, maxLines = 1)
        }
    }
}

/** عنوان قسم مضغوط: شريط لون عمودي + (أيقونة) + عنوان، و«عرض الكل» في الطرف المقابل. */
@Composable
private fun SectionHeader(title: String, icon: ImageVector?, actionText: String?, onAction: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(cs.primary))
        Spacer(Modifier.width(8.dp))
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = cs.onSurface, modifier = Modifier.weight(1f))
        if (actionText != null) {
            TextButton(onClick = onAction, modifier = Modifier.height(28.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(actionText, style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.SemiBold)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** بطاقة تصنيف صغيرة (أربع في الصف): الضغط يفتح قوانينها، والضغط الثاني يغلقها. */
@Composable
private fun CategoryCard(title: String, selected: Boolean, modifier: Modifier = Modifier, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp),
        color = if (selected) cs.primaryContainer else cs.surface, shadowElevation = 3.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(8.dp))
            icon()
            Spacer(Modifier.height(4.dp))
            Text(
                title, modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 32.dp),
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (selected) cs.onPrimaryContainer else cs.onSurface,
            )
            Box(
                Modifier.fillMaxWidth(0.7f).height(3.dp).clip(RoundedCornerShape(2.dp))
                    .background(cs.primary.copy(alpha = if (selected) 1f else 0.35f)),
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

internal fun categoryIconVector(id: String): ImageVector = when (id) {
    "real-estate" -> Icons.Filled.Home
    "criminal" -> Icons.Filled.Shield
    "family" -> Icons.Filled.Groups
    "civil-commercial" -> Icons.Filled.AccountBalance
    "procedure-professions" -> Icons.Filled.Gavel
    else -> Icons.Filled.MenuBook
}

@Composable
private fun CategoryIcon(id: String) {
    val cs = MaterialTheme.colorScheme
    if (id == "criminal") {
        // درع بنجمة بيضاء كما في التصميم
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = cs.primary, modifier = Modifier.size(30.dp))
            Icon(Icons.Filled.Star, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        }
    } else {
        Icon(categoryIconVector(id), contentDescription = null, tint = cs.primary, modifier = Modifier.size(30.dp))
    }
}

/**
 * قوانين التصنيف المفتوح في شبكة من عمودين. يظهر اسم القانون كاملاً (يلتف على أكثر من سطر دون نقاط)،
 * وإن كان العنوان طويلاً تُحذف من مقدمته كلمة «قانون» أو «مرسوم» ليبقى العنوان وحده.
 */
@Composable
private fun LawGrid(items: List<LawEntity>, selectedId: String, onPick: (LawEntity) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth(),
        shape = RoundedCornerShape(18.dp), color = cs.surface, shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items.chunked(2).forEach { pair ->
                // الصفّ بارتفاع أطول بطاقتيه حتى تتساوى البطاقتان مهما التفّ الاسم
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pair.forEach { l ->
                        val on = l.id == selectedId
                        Surface(
                            onClick = { onPick(l) }, modifier = Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(12.dp),
                            color = if (on) cs.primaryContainer.copy(alpha = 0.6f) else Color.Transparent,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 8.dp, vertical = 8.dp).heightIn(min = 40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(cs.primary),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Filled.Description, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(17.dp)) }
                                Text(
                                    shortenLawTitle(l.title), modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = cs.onSurface,
                                )
                                if (on) Icon(Icons.Filled.Check, contentDescription = "مختار", tint = cs.primary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    if (pair.size < 2) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** «تابع القراءة» مضغوطة: دائرة كتاب يميناً، العنوان، وبطاقة «آخر قراءة» يساراً. */
@Composable
private fun ContinueReadingCard(lawTitle: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cs.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(42.dp).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.AutoStories, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(22.dp))
            }
            VerticalDivider(Modifier.height(32.dp), color = cs.primary.copy(alpha = 0.3f))
            Column(Modifier.weight(1f)) {
                Text("تابع القراءة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = cs.primary)
                Text("الاطلاع على آخر قانون أو فصل قرأته", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(shape = RoundedCornerShape(14.dp), color = cs.surface.copy(alpha = 0.85f)) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 5.dp).widthIn(max = 120.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = cs.primary, modifier = Modifier.size(12.dp))
                        Text("آخر قراءة", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                    Text(lawTitle, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun HitCard(h: SearchHit, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val b = MaterialTheme.brand
    FlatCard(modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ArticleBadge(articleTitle(h.label, h.number))
                Text(h.lawTitle, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
            Text(
                remember(h, b) {
                    buildAnnotatedString {
                        append(h.text)
                        h.highlights.forEach { r ->
                            addStyle(
                                SpanStyle(background = b.accentContainer, color = b.onAccentContainer, fontWeight = FontWeight.Bold),
                                r.first, r.last + 1,
                            )
                        }
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/**
 * بطاقات صغيرة لاختصارات القوانين الأكثر استعمالاً (ميزة اختيارية من الإعدادات). الضغط يفتح القانون،
 * و«تخصيص» يفتح الإعدادات لتغيير الاختيار (تلقائي حسب الاستخدام أو يدوي) وعدد البطاقات.
 */
@Composable
fun LawShortcutsRow(laws: List<LawEntity>, onOpen: (String) -> Unit, onCustomize: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "اختصارات القوانين", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = cs.onSurface, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCustomize) { Text("تخصيص") }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(laws, key = { it.id }) { l ->
                FlatCard(Modifier.width(104.dp), onClick = { onOpen(l.id) }) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LawIconSquare(l.id, size = 40)
                        Text(
                            l.shortName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
