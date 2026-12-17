@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ma.juris.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import ma.juris.core.LawOrdering
import ma.juris.data.BackupManager
import ma.juris.data.DriveBackup
import ma.juris.data.SettingsStore
import ma.juris.ui.theme.AccentNames
import ma.juris.ui.theme.AccentPreview
import ma.juris.work.AutoBackup

@Composable
fun SettingsScreen(nav: NavHostController) {
    val app = rememberApp()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.flow.collectAsState(initial = SettingsStore.Settings())
    val premium by ma.juris.data.Premium.isPremium.collectAsState()
    val laws by app.lawsState.collectAsState()
    val versionName = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHero("الإعدادات", "خصّص التطبيق كما يناسبك", Icons.Filled.Settings, iconSize = 56)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ───────── Premium ─────────
            SettingsGroup("Premium", Icons.Filled.Star) {
                if (premium) {
                    Text("Premium مفعّل — شكراً لدعمك!", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("افتح الميزات الإضافية مدى الحياة بشراء واحد.", style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = { nav.navigate("premium") }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (premium) "إدارة Premium" else "ترقية إلى Premium")
                }
            }

            // ───────── المظهر ─────────
            SettingsGroup("المظهر", Icons.Filled.Palette) {
                Text("الوضع", style = MaterialTheme.typography.labelLarge)
                ChoiceDropdown(
                    options = listOf(0 to "حسب النظام", 1 to "فاتح", 2 to "ليلي"),
                    selected = s.themeMode,
                ) { scope.launch { app.settings.setTheme(it) } }
                Text("لوحة الألوان", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AccentNames.forEachIndexed { i, name ->
                        AccentOption(
                            name = name,
                            primary = AccentPreview[i].first,
                            secondary = AccentPreview[i].second,
                            selected = s.accent == i,
                            modifier = Modifier.weight(1f),
                        ) { scope.launch { app.settings.setAccent(i) } }
                    }
                }
            }

            // ───────── القراءة ─────────
            SettingsGroup("القراءة", Icons.Filled.TextFields) {
                ReadingPreview(s.fontScale, s.lineSpacing, remember(s.readerFont) { ReaderFonts.resolve(ctx, s.readerFont) }, s.warmMode, s.warmStrength)
                SliderRow("حجم الخط", "${(s.fontScale * 100).toInt()}%", s.fontScale, 0.8f..1.8f) {
                    scope.launch { app.settings.setFontScale(it) }
                }
                SliderRow("المسافة بين الأسطر", String.format("%.1f", s.lineSpacing), s.lineSpacing, 1.4f..2.4f) {
                    scope.launch { app.settings.setLineSpacing(it) }
                }
                if (premium) {
                Text("نوع الخط", style = MaterialTheme.typography.labelLarge)
                // قائمة منسدلة: تظهر الخطوط عند الضغط وتختفي القائمة فور اختيار خط
                var fontMenuOpen by remember { mutableStateOf(false) }
                val fontChoices = ReaderFonts.available(ctx)
                val currentFont = fontChoices.firstOrNull { it.key == s.readerFont } ?: fontChoices.first()
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { fontMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(currentFont.label, fontFamily = ReaderFonts.resolve(ctx, currentFont.key), modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "اختيار الخط")
                    }
                    androidx.compose.material3.DropdownMenu(expanded = fontMenuOpen, onDismissRequest = { fontMenuOpen = false }) {
                        fontChoices.forEach { f ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Text(
                                        f.label,
                                        fontFamily = ReaderFonts.resolve(ctx, f.key),
                                        fontWeight = if (s.readerFont == f.key) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                leadingIcon = { if (s.readerFont == f.key) Icon(Icons.Filled.Check, contentDescription = "محدد", tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    scope.launch { app.settings.setReaderFont(f.key) }
                                    fontMenuOpen = false
                                },
                            )
                        }
                    }
                }
                } else {
                    LockedRow("نوع الخط", "اختر من 5 خطوط عربية — ميزة Premium") { nav.navigate("premium") }
                }
                SwitchRow("إبقاء الشاشة مضاءة أثناء القراءة", "لا ينطفئ الهاتف وأنت تقرأ مادة", s.keepScreenOn) {
                    scope.launch { app.settings.setKeepScreenOn(it) }
                }
                Text("القراءة الدافئة (تخفيف الضوء الأزرق)", style = MaterialTheme.typography.labelLarge)
                ChoiceDropdown(
                    options = listOf(0 to "إيقاف", 1 to "في الوضع الليلي", 2 to "دائماً"),
                    selected = s.warmMode,
                ) { scope.launch { app.settings.setWarmMode(it) } }
                if (s.warmMode != 0) {
                    SliderRow("شدة الدفء", "${(s.warmStrength * 100).toInt()}%", s.warmStrength, 0.1f..1f) {
                        scope.launch { app.settings.setWarmStrength(it) }
                    }
                }
            }

            // ───────── البحث ─────────
            SettingsGroup("البحث القانوني", Icons.Filled.ManageSearch) {
                Text("نوع البحث عند فتح التطبيق", style = MaterialTheme.typography.labelLarge)
                ChoiceDropdown(
                    options = listOf(0 to "كلمات وعبارات", 1 to "رقم المادة"),
                    selected = s.searchMode,
                ) { scope.launch { app.settings.setSearchMode(it) } }
            }

            // ───────── ترتيب القوانين ─────────
            SettingsGroup("ترتيب القوانين", Icons.Filled.Sort) {
                // قائمة الترتيب اليدوي تُفتح عند اختيار «ترتيبي اليدوي» ويمكن إخفاؤها بعد الانتهاء كي لا تطول الصفحة
                var manualOpen by remember { mutableStateOf(true) }
                Text("ترتيب القوانين في تبويب «القوانين»", style = MaterialTheme.typography.labelLarge)
                ChoiceDropdown(
                    options = listOf(
                        LawOrdering.DEFAULT to "الافتراضي",
                        LawOrdering.BY_COUNT to "الأكثر مواداً فالأقل",
                        LawOrdering.MANUAL to "ترتيبي اليدوي",
                    ),
                    selected = s.lawsSort,
                ) { v ->
                    if (v == LawOrdering.MANUAL) manualOpen = true
                    scope.launch { app.settings.setLawsSort(v) }
                }
                SwitchRow(
                    "تجميع حسب التصنيفات",
                    "تتتابع قوانين كل تصنيف معاً (العقار، الأسرة، الجنائي…) وفوق كل مجموعة عنوان تصنيفها",
                    s.lawsGroupByCategory,
                ) { scope.launch { app.settings.setLawsGroupByCategory(it) } }
                if (s.lawsSort == LawOrdering.MANUAL && laws.isNotEmpty()) {
                    val manual = LawOrdering.effectiveManual(laws.map { it.id }, LawOrdering.parse(s.lawsManualOrder))
                    val byId = laws.associateBy { it.id }
                    if (!manualOpen) {
                        Text(
                            "ترتيبك اليدوي محفوظ (${manual.size} قانوناً) ويُطبَّق في تبويب «القوانين».",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = { manualOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("عرض القائمة وتعديل الترتيب") }
                    } else {
                        Text(
                            "استعمل السهمين لرفع القانون للأعلى أو إنزاله للأسفل، ثم اضغط «تم» لإخفاء القائمة:",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { manualOpen = false }, modifier = Modifier.fillMaxWidth()) { Text("تم — إخفاء القائمة") }
                        manual.forEachIndexed { i, id ->
                            val l = byId[id] ?: return@forEachIndexed
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("${i + 1}", modifier = Modifier.width(28.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text(l.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconButton(
                                    enabled = i > 0,
                                    onClick = { scope.launch { app.settings.setLawsManualOrder(LawOrdering.move(manual, id, -1)) } },
                                ) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "رفع ${l.title} للأعلى") }
                                IconButton(
                                    enabled = i < manual.lastIndex,
                                    onClick = { scope.launch { app.settings.setLawsManualOrder(LawOrdering.move(manual, id, 1)) } },
                                ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "إنزال ${l.title} للأسفل") }
                            }
                        }
                        TextButton(onClick = { scope.launch { app.settings.setLawsManualOrder(emptyList()) } }) { Text("إعادة الترتيب الافتراضي") }
                        Button(onClick = { manualOpen = false }, modifier = Modifier.fillMaxWidth()) { Text("تم — إخفاء القائمة") }
                    }
                }
            }

            // ───────── ميزات إضافية (اختيارية، معطّلة افتراضياً) ─────────
            SettingsGroup("ميزات إضافية", Icons.Filled.Tune) {
                Text(
                    "ميزات اختيارية لا تعمل ولا تظهر في التطبيق إلا بعد تفعيلها هنا.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PremiumSwitchRow(premium, { nav.navigate("premium") }, "ملاحظاتي القانونية", "دفتر ملاحظات شخصي: ملاحظات على المواد وملاحظات عامة", s.notesEnabled) {
                    scope.launch { app.settings.setNotesEnabled(it) }
                }
                PremiumSwitchRow(premium, { nav.navigate("premium") }, "مقارنة نصين قانونيين", "قارن مادتين أو نسختين من مادة واحدة مع إبراز الاختلافات (زر «مقارنة» في القارئ)", s.compareEnabled) {
                    scope.launch { app.settings.setCompareEnabled(it) }
                }
                if (s.compareEnabled) {
                    TextButton(onClick = { nav.navigate("compare") }) { Text("فتح شاشة المقارنة") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                // قائمة اختيار قوانين الاختصارات تُفتح عند اختيار «يدوي» ويمكن إخفاؤها بعد الانتهاء
                var pickerOpen by remember { mutableStateOf(true) }
                PremiumSwitchRow(premium, { nav.navigate("premium") }, "اختصارات القوانين في الرئيسية", "بطاقات صغيرة للقوانين الأكثر استعمالاً أسفل خانة البحث", s.shortcutsEnabled) {
                    scope.launch { app.settings.setShortcutsEnabled(it) }
                }
                if (s.shortcutsEnabled) {
                    Text("اختيار القوانين", style = MaterialTheme.typography.labelLarge)
                    ChoiceDropdown(
                        options = listOf(true to "تلقائي (الأكثر استعمالاً)", false to "يدوي"),
                        selected = s.shortcutsAuto,
                    ) { auto ->
                        if (!auto) pickerOpen = true
                        scope.launch { app.settings.setShortcutsAuto(auto) }
                    }
                    Text("عدد البطاقات", style = MaterialTheme.typography.labelLarge)
                    // خياران جاهزان (2 و3) ومربع يكتب فيه المستخدم الرقم الذي يريده
                    var countText by remember(s.shortcutsCount) { mutableStateOf(s.shortcutsCount.toString()) }
                    val typed = countText.toIntOrNull()
                    val invalid = typed == null || typed !in ma.juris.core.LawShortcuts.MIN_COUNT..ma.juris.core.LawShortcuts.MAX_COUNT
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        listOf(2, 3).forEach { n ->
                            FilterChip(
                                selected = s.shortcutsCount == n,
                                onClick = { countText = n.toString(); scope.launch { app.settings.setShortcutsCount(n) } },
                                label = { Text("$n") },
                            )
                        }
                        androidx.compose.material3.OutlinedTextField(
                            value = countText,
                            onValueChange = { v ->
                                val d = v.filter { it.isDigit() }.take(2)
                                countText = d
                                val n = d.toIntOrNull()
                                if (n != null && n in ma.juris.core.LawShortcuts.MIN_COUNT..ma.juris.core.LawShortcuts.MAX_COUNT) {
                                    scope.launch { app.settings.setShortcutsCount(n) }
                                }
                            },
                            modifier = Modifier.width(120.dp),
                            singleLine = true,
                            isError = invalid,
                            label = { Text("رقم آخر") },
                            supportingText = { Text("من ${ma.juris.core.LawShortcuts.MIN_COUNT} إلى ${ma.juris.core.LawShortcuts.MAX_COUNT}") },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        )
                    }
                    if (s.shortcutsAuto) {
                        TextButton(onClick = { scope.launch { app.settings.resetLawUse() } }) { Text("إعادة ضبط الأكثر استعمالاً") }
                    } else {
                        val pinned = s.shortcutsPinned.split(',').filter { it.isNotEmpty() }
                        val titles = laws.associate { it.id to it.shortName }
                        if (!pickerOpen) {
                            Text(
                                if (pinned.isEmpty()) "لم تختر قوانين بعد."
                                else "اختصاراتك: " + pinned.mapNotNull { titles[it] }.joinToString("، "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = { pickerOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("تعديل اختيار القوانين") }
                        } else {
                            Text(
                                "اضغط على القانون لإضافته أو إزالته من الاختصارات (حتى ${s.shortcutsCount} قوانين، ويدل الرقم على ترتيب ظهورها):",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = { pickerOpen = false }, modifier = Modifier.fillMaxWidth()) { Text("تم — إخفاء القائمة") }
                            laws.forEach { l ->
                                val idx = pinned.indexOf(l.id)
                                val on = idx >= 0
                                Surface(
                                    onClick = {
                                        val next = if (on) pinned - l.id else if (pinned.size < s.shortcutsCount) pinned + l.id else pinned
                                        if (next.size == pinned.size && !on) Toast.makeText(ctx, "بلغتَ الحد الأقصى للبطاقات", Toast.LENGTH_SHORT).show()
                                        scope.launch { app.settings.setShortcutsPinned(next) }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                    color = if (on) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Surface(
                                            shape = androidx.compose.foundation.shape.CircleShape,
                                            color = if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                                            border = if (on) null else androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                                            modifier = Modifier.size(26.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (on) Text("${idx + 1}", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        Text(
                                            l.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                            Button(onClick = { pickerOpen = false }, modifier = Modifier.fillMaxWidth()) { Text("تم — إخفاء القائمة") }
                        }
                    }
                }
            }

            // ───────── الأمان ─────────
            SettingsGroup("الأمان", Icons.Filled.Lock) {
                SwitchRow("قفل التطبيق", "يطلب البصمة أو رمز الهاتف عند الفتح وبعد 30 ثانية في الخلفية", s.appLock) { on ->
                    val act = ctx.findFragmentActivity()
                    if (!on) {
                        scope.launch { app.settings.setAppLock(false) }
                    } else if (act == null || !AppLock.available(ctx)) {
                        Toast.makeText(ctx, "فعّل قفل الشاشة أو البصمة في إعدادات الهاتف أولاً", Toast.LENGTH_LONG).show()
                    } else {
                        // نتحقق مرة واحدة قبل التفعيل حتى لا يُقفل المستخدم خارج تطبيقه.
                        AppLock.prompt(act, "تفعيل قفل التطبيق", onSuccess = {
                            app.unlocked = true
                            scope.launch { app.settings.setAppLock(true) }
                        })
                    }
                }
            }

            // ───────── حول ─────────
            // ───────── حساب جوجل والنسخ الاحتياطي ─────────
            GoogleBackupGroup(s)

            SettingsGroup("حول التطبيق", Icons.Filled.Info) {
                if (versionName.isNotBlank()) Text("الإصدار $versionName", fontWeight = FontWeight.Bold)
                Text(
                    "«الميسر» — تيسير الوصول إلى النصوص القانونية. أداة مساعدة للدراسة والبحث، ولا تغني عن الرجوع إلى النصوص المنشورة في الجريدة الرسمية. " +
                        "النصوص القانونية مضمّنة داخل التطبيق، ويعمل كاملاً دون إنترنت.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ───────────────────────── مكوّنات الإعدادات ─────────────────────────

@Composable
internal fun SettingsGroup(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    FlatCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconBadge(icon, size = 36)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(title: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(valueLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun AccentOption(
    name: String,
    primary: androidx.compose.ui.graphics.Color,
    secondary: androidx.compose.ui.graphics.Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    FlatCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(primary))
                Box(Modifier.size(14.dp).clip(CircleShape).background(secondary))
            }
            Text(
                name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) cs.primary else cs.onSurfaceVariant,
            )
            if (selected) Icon(Icons.Filled.Check, contentDescription = "محدد", tint = cs.primary, modifier = Modifier.size(16.dp))
            else Spacer(Modifier.size(16.dp))
        }
    }
}

/** معاينة مباشرة لتأثير حجم الخط والمسافة والنوع. النص مجرّد مثال وليس نصاً قانونياً. */
@Composable
private fun ReadingPreview(fontScale: Float, lineSpacing: Float, family: FontFamily, warmMode: Int, warmStrength: Float) {
    val size = 18f * fontScale
    Box(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .warmFilter(warmMode, warmStrength)
            .padding(14.dp),
    ) {
        Text(
            "هكذا سيظهر نص المادة أثناء القراءة؛ اضبط الحجم والمسافة حتى تجد ما يريح عينيك.",
            fontSize = size.sp,
            lineHeight = (size * lineSpacing).sp,
            fontFamily = family,
        )
    }
}

/**
 * ربط حساب جوجل لحفظ نسخة احتياطية من الإعدادات والملاحظات والمفضلة في Google Drive واستعادتها
 * على أي جهاز (مثلاً بعد تغيير الهاتف أو إعادة تثبيت التطبيق).
 */
@Composable
internal fun GoogleBackupGroup(s: SettingsStore.Settings) {
    val app = rememberApp()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(suspend (String) -> Unit)?>(null) }

    fun fail(e: Throwable) { busy = false; msg = DriveBackup.explain(e) + "\n\n" + DriveBackup.diagnostics(ctx) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val action = pending
        pending = null
        if (action != null) {
            if (r.resultCode != Activity.RESULT_OK) { busy = false; msg = "لم تكتمل الموافقة على ربط الحساب. إن ظهرت لك صفحة خطأ من جوجل فالسبب غالباً أن بصمة التطبيق غير مسجّلة في Google Cloud، أو أن حسابك ليس ضمن مستخدمي الاختبار.\n\n" + DriveBackup.diagnostics(ctx) }
            else scope.launch {
                try { action(DriveBackup.resultFromIntent(ctx, r.data).accessToken ?: error("تعذّر الحصول على إذن الوصول.")) }
                catch (e: Throwable) { fail(e) }
            }
        }
    }

    /** ينفّذ [action] بعد الحصول على إذن الوصول (وتظهر شاشة موافقة جوجل أول مرة فقط). */
    fun withToken(action: suspend (String) -> Unit) {
        busy = true; msg = null
        scope.launch {
            try {
                val ar = DriveBackup.authorize(ctx)
                if (ar.hasResolution()) {
                    pending = action
                    launcher.launch(IntentSenderRequest.Builder(ar.pendingIntent!!.intentSender).build())
                } else action(ar.accessToken ?: error("تعذّر الحصول على إذن الوصول."))
            } catch (e: Throwable) { fail(e) }
        }
    }

    suspend fun doLink(token: String) {
        val email = DriveBackup.email(token)
        app.settings.setGoogleEmail(email.ifEmpty { "حسابك في جوجل" })
        busy = false
        msg = "تم ربط الحساب. يمكنك الآن حفظ نسخة احتياطية أو استعادة بياناتك."
    }

    suspend fun doBackup(token: String) {
        val json = BackupManager.build(app)
        DriveBackup.upload(token, json)
        app.settings.setLastBackup(System.currentTimeMillis())
        app.settings.setBackupHash(BackupManager.fingerprint(json))
        app.settings.setAutoBackupError("")
        busy = false
        msg = "تم حفظ النسخة الاحتياطية في حسابك."
    }

    suspend fun doRestore(token: String) {
        val json = DriveBackup.download(token)
        if (json == null) { busy = false; msg = "لا توجد نسخة احتياطية في هذا الحساب بعد."; return }
        val r = BackupManager.restore(app, json)
        busy = false
        msg = "تمت الاستعادة: ${r.settings} إعداد، ${r.notes} ملاحظة جديدة أو محدّثة، ${r.favorites} من المفضلة."
    }

    SettingsGroup("حساب جوجل والنسخ الاحتياطي", Icons.Filled.CloudSync) {
        if (s.googleEmail.isEmpty()) {
            Text(
                "اربط حسابك في جوجل لتحفظ إعداداتك وتفضيلاتك وملاحظاتك ومفضلتك، وتستعيدها على أي هاتف. " +
                    "تُحفظ النسخة في مجلد خاص بالتطبيق داخل Google Drive لا يظهر في ملفاتك ولا يصل إليه أي تطبيق آخر.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { withToken { doLink(it) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("ربط حساب جوجل") }
        } else {
            Text("الحساب المرتبط: ${s.googleEmail}", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (s.lastBackupAt > 0) "آخر نسخة احتياطية: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.lastBackupAt))
                else "لم تُحفظ نسخة احتياطية من هذا الجهاز بعد.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { withToken { doBackup(it) } }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("نسخ احتياطي الآن") }
                OutlinedButton(onClick = { confirmRestore = true }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("استعادة بياناتي") }
            }
            SwitchRow(
                "نسخ احتياطي تلقائي",
                "يحفظ نسخة جديدة مرة يومياً عند توفر الإنترنت، وفقط إذا تغيّرت بياناتك",
                s.autoBackup,
            ) { on ->
                scope.launch {
                    app.settings.setAutoBackup(on)
                    if (on) AutoBackup.schedule(ctx) else AutoBackup.cancel(ctx)
                }
            }
            if (s.autoBackup && s.autoBackupError.isNotEmpty()) {
                Text(s.autoBackupError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            TextButton(
                onClick = { scope.launch { AutoBackup.cancel(ctx); app.settings.setAutoBackup(false); app.settings.setGoogleEmail(""); msg = "تم فصل الحساب عن هذا الجهاز. نسختك تبقى في حسابك، ويمكنك إلغاء صلاحية التطبيق من إعدادات حسابك في جوجل." } },
                enabled = !busy,
            ) { Text("فصل الحساب عن هذا الجهاز") }
        }
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        msg?.let { androidx.compose.foundation.text.selection.SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) } }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("استعادة البيانات") },
            text = { Text("ستُطبَّق إعدادات النسخة المحفوظة، وتُضاف ملاحظاتها ومفضلتها إلى ما في هاتفك. لن يُحذف شيء من بياناتك الحالية، وإن وُجدت ملاحظة بنفس المعرّف تُعتمد الأحدث.") },
            confirmButton = { TextButton(onClick = { confirmRestore = false; withToken { doRestore(it) } }) { Text("استعادة") } },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("إلغاء") } },
        )
    }
}

/** قائمة منسدلة عامة: تُظهر الخيار الحالي، وتفتح القائمة عند الضغط، وتُغلق فور اختيار خيار. */
@Composable
private fun <T> ChoiceDropdown(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: options.first().second
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(current, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, label) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(label, fontWeight = if (v == selected) FontWeight.Bold else FontWeight.Normal) },
                    leadingIcon = { if (v == selected) Icon(Icons.Filled.Check, contentDescription = "محدد", tint = MaterialTheme.colorScheme.primary) },
                    onClick = { onSelect(v); open = false },
                )
            }
        }
    }
}

/** صف ميزة مقفلة (Premium): يعرض أيقونة قفل ويفتح شاشة الترقية عند الضغط. */
@Composable
private fun LockedRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.Lock, contentDescription = "ميزة Premium", tint = MaterialTheme.colorScheme.primary)
    }
}

/** مفتاح تبديل لميزة مدفوعة: مفتاح عادي لمن فعّل Premium، وصف مقفل لغيره. */
@Composable
private fun PremiumSwitchRow(premium: Boolean, onUpgrade: () -> Unit, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    if (premium) SwitchRow(title, subtitle, checked, onChange) else LockedRow(title, "$subtitle — ميزة Premium", onUpgrade)
}
