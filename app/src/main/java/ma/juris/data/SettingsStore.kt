package ma.juris.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDs by preferencesDataStore(name = "settings")

class SettingsStore(private val ctx: Context) {

    data class Settings(
        // ---- المظهر ----
        /** 0 = حسب النظام، 1 = فاتح، 2 = ليلي */
        val themeMode: Int = 0,
        /** لوحة الألوان: 0 = نيلي مراكشي، 1 = زمردي، 2 = عنابي */
        val accent: Int = 3,
        // ---- القراءة ----
        val fontScale: Float = 1f,
        val lineSpacing: Float = 1.8f,
        /** نوع خط القراءة: "default" أو "serif" أو اسم ملف خط من assets/fonts */
        val readerFont: String = "default",
        /** القراءة الدافئة (تخفيف الأزرق): 0 = إيقاف، 1 = في الوضع الليلي فقط، 2 = دائماً */
        val warmMode: Int = 0,
        val warmStrength: Float = 0.5f,
        val keepScreenOn: Boolean = false,
        // ---- البحث ----
        /** 0 = كلمات وعبارات، 1 = رقم المادة */
        val searchMode: Int = 0,
        // ---- متابعة القراءة ----
        val lastLawId: String = "",
        val lastOrdinal: Int = 0,
        /** الحزم المضمّنة التي استُوردت: اسم الملف|البصمة|معرّف القانون */
        val bundled: Set<String> = emptySet(),
        /** بصمة آخر فحص ناجح للحزم المضمّنة (وقت تحديث الـAPK + إصدار التطبيع): إن لم تتغير نتجاوز قراءة ملفات assets عند الإقلاع */
        val bundledStamp: String = "",
        /** قفل التطبيق بالبصمة أو رمز الهاتف */
        val appLock: Boolean = false,
        /** true بعد عرض شاشة الافتتاح المتحركة مرة واحدة */
        val splashSeen: Boolean = false,
        /** القانون الذي يبحث فيه ودجت البحث السريع: فارغ = كل القوانين */
        val widgetLawId: String = "",
        // ---- ميزات اختيارية (معطّلة افتراضياً، تُفعَّل من الإعدادات) ----
        /** مقارنة نصين قانونيين */
        val compareEnabled: Boolean = false,
        val notesEnabled: Boolean = false,
        /** بطاقات اختصار للقوانين الأكثر استعمالاً في الشاشة الرئيسية */
        val shortcutsEnabled: Boolean = false,
        /** true = حسب كثرة الاستخدام، false = اختيار يدوي */
        val shortcutsAuto: Boolean = true,
        /** معرّفات القوانين المختارة يدوياً مفصولة بفاصلة */
        val shortcutsPinned: String = "",
        /** عدد البطاقات (1..20) */
        val shortcutsCount: Int = ma.juris.core.LawShortcuts.DEFAULT_COUNT,
        /** عدّاد فتح كل قانون «id:n,id:n» (يُسجَّل فقط حين تكون الاختصارات مفعّلة) */
        val lawUse: String = "",
        // ---- ترتيب القوانين في تبويب «القوانين» ----
        /** 0 = الافتراضي، 1 = حسب عدد المواد (الأكبر فالأقل)، 2 = ترتيب يدوي */
        val lawsSort: Int = 0,
        /** الترتيب اليدوي: معرّفات القوانين مفصولة بفاصلة */
        val lawsManualOrder: String = "",
        /** تجميع القوانين المتتابعة حسب التصنيفات (العقار، الأسرة…) */
        val lawsGroupByCategory: Boolean = false,
        // ---- ربط حساب جوجل (خاص بالجهاز ولا يدخل في النسخة الاحتياطية) ----
        val googleEmail: String = "",
        val lastBackupAt: Long = 0L,
        /** نسخ احتياطي تلقائي يومي عند الاتصال بالإنترنت (خاص بالجهاز) */
        val autoBackup: Boolean = false,
        val lastBackupHash: String = "",
        /** سبب توقف النسخ التلقائي إن وُجد (مثل انتهاء صلاحية الربط) */
        val autoBackupError: String = "",
    )

    private object K {
        val theme = intPreferencesKey("theme")
        val accent = intPreferencesKey("accent")
        val font = floatPreferencesKey("font_scale")
        val line = floatPreferencesKey("line_spacing")
        val serif = booleanPreferencesKey("serif_reader")
        val readerFont = stringPreferencesKey("reader_font")
        val warmMode = intPreferencesKey("warm_mode")
        val warmStrength = floatPreferencesKey("warm_strength")
        val appLock = booleanPreferencesKey("app_lock")
        val splashSeen = booleanPreferencesKey("splash_seen")
        val widgetLaw = stringPreferencesKey("widget_law")
        val compareOn = booleanPreferencesKey("feature_compare")
        val notesOn = booleanPreferencesKey("feature_notes")
        val shortcutsOn = booleanPreferencesKey("feature_shortcuts")
        val shortcutsAuto = booleanPreferencesKey("shortcuts_auto")
        val shortcutsPinned = stringPreferencesKey("shortcuts_pinned")
        val shortcutsCount = intPreferencesKey("shortcuts_count")
        val lawUse = stringPreferencesKey("law_use")
        val lawsSort = intPreferencesKey("laws_sort")
        val lawsManual = stringPreferencesKey("laws_manual_order")
        val lawsGroup = booleanPreferencesKey("laws_group_by_category")
        val googleEmail = stringPreferencesKey("google_email")
        val lastBackup = longPreferencesKey("last_backup_at")
        val autoBackup = booleanPreferencesKey("auto_backup")
        val backupHash = stringPreferencesKey("last_backup_hash")
        val autoBackupError = stringPreferencesKey("auto_backup_error")
        val keepOn = booleanPreferencesKey("keep_screen_on")
        val searchMode = intPreferencesKey("search_mode")
        val lastLaw = stringPreferencesKey("last_law")
        val lastOrd = intPreferencesKey("last_ordinal")
        val bundled = stringSetPreferencesKey("bundled_packs")
        val bundledStamp = stringPreferencesKey("bundled_stamp")
    }

    private companion object {
    }

    private val rawFlow: Flow<Settings> = ctx.settingsDs.data.map { p ->
        Settings(
            themeMode = p[K.theme] ?: 0,
            accent = p[K.accent] ?: 3,
            fontScale = p[K.font] ?: 1f,
            lineSpacing = p[K.line] ?: 1.8f,
            // ترحيل الإعداد القديم (Serif) إلى الاختيار الجديد
            readerFont = p[K.readerFont] ?: if (p[K.serif] == true) "serif" else "default",
            warmMode = p[K.warmMode] ?: 0,
            warmStrength = p[K.warmStrength] ?: 0.5f,
            appLock = p[K.appLock] ?: false,
            splashSeen = p[K.splashSeen] ?: false,
            widgetLawId = p[K.widgetLaw] ?: "",
            compareEnabled = p[K.compareOn] ?: false,
            notesEnabled = p[K.notesOn] ?: false,
            shortcutsEnabled = p[K.shortcutsOn] ?: false,
            shortcutsAuto = p[K.shortcutsAuto] ?: true,
            shortcutsPinned = p[K.shortcutsPinned] ?: "",
            shortcutsCount = (p[K.shortcutsCount] ?: ma.juris.core.LawShortcuts.DEFAULT_COUNT).coerceIn(ma.juris.core.LawShortcuts.MIN_COUNT, ma.juris.core.LawShortcuts.MAX_COUNT),
            lawUse = p[K.lawUse] ?: "",
            lawsSort = (p[K.lawsSort] ?: 0).coerceIn(0, 2),
            lawsManualOrder = p[K.lawsManual] ?: "",
            lawsGroupByCategory = p[K.lawsGroup] ?: false,
            googleEmail = p[K.googleEmail] ?: "",
            lastBackupAt = p[K.lastBackup] ?: 0L,
            autoBackup = p[K.autoBackup] ?: false,
            lastBackupHash = p[K.backupHash] ?: "",
            autoBackupError = p[K.autoBackupError] ?: "",
            keepScreenOn = p[K.keepOn] ?: false,
            searchMode = p[K.searchMode] ?: 0,
            lastLawId = p[K.lastLaw] ?: "",
            lastOrdinal = p[K.lastOrd] ?: 0,
            bundled = p[K.bundled] ?: emptySet(),
            bundledStamp = p[K.bundledStamp] ?: "",
        )
    }

    /**
     * الإعدادات الفعّالة: الميزات المدفوعة (نوع الخط، الملاحظات، المقارنة، الاختصارات) تُعامَل كمعطّلة ما لم يكن Premium مفعّلاً.
     * القيم المحفوظة نفسها لا تُمسح (ولا تُمسّ النسخة الاحتياطية)، فتعود اختياراته كما كانت فور تفعيل Premium.
     */
    val flow: Flow<Settings> = rawFlow.combine(Premium.isPremium) { s, premium ->
        if (premium) s else s.copy(readerFont = "default", notesEnabled = false, compareEnabled = false, shortcutsEnabled = false)
    }

    suspend fun current(): Settings = flow.first()

    suspend fun setTheme(v: Int) { ctx.settingsDs.edit { it[K.theme] = v } }
    suspend fun setAccent(v: Int) { ctx.settingsDs.edit { it[K.accent] = v.coerceIn(0, 3) } }
    suspend fun setFontScale(v: Float) { ctx.settingsDs.edit { it[K.font] = v.coerceIn(0.8f, 1.8f) } }
    suspend fun setLineSpacing(v: Float) { ctx.settingsDs.edit { it[K.line] = v.coerceIn(1.4f, 2.4f) } }
    suspend fun setWarmMode(v: Int) { ctx.settingsDs.edit { it[K.warmMode] = v.coerceIn(0, 2) } }
    suspend fun setWarmStrength(v: Float) { ctx.settingsDs.edit { it[K.warmStrength] = v.coerceIn(0.1f, 1f) } }
    suspend fun setNotesEnabled(v: Boolean) { ctx.settingsDs.edit { it[K.notesOn] = v } }
    suspend fun setCompareEnabled(v: Boolean) { ctx.settingsDs.edit { it[K.compareOn] = v } }
    suspend fun setShortcutsEnabled(v: Boolean) { ctx.settingsDs.edit { it[K.shortcutsOn] = v } }
    suspend fun setShortcutsAuto(v: Boolean) { ctx.settingsDs.edit { it[K.shortcutsAuto] = v } }
    suspend fun setShortcutsPinned(ids: List<String>) { ctx.settingsDs.edit { it[K.shortcutsPinned] = ids.joinToString(",") } }
    suspend fun setShortcutsCount(v: Int) { ctx.settingsDs.edit { it[K.shortcutsCount] = v.coerceIn(ma.juris.core.LawShortcuts.MIN_COUNT, ma.juris.core.LawShortcuts.MAX_COUNT) } }
    suspend fun setLawsSort(v: Int) { ctx.settingsDs.edit { it[K.lawsSort] = v.coerceIn(0, 2) } }
    suspend fun setLawsManualOrder(ids: List<String>) { ctx.settingsDs.edit { it[K.lawsManual] = ma.juris.core.LawOrdering.encode(ids) } }
    suspend fun setLawsGroupByCategory(v: Boolean) { ctx.settingsDs.edit { it[K.lawsGroup] = v } }
    suspend fun setGoogleEmail(v: String) { ctx.settingsDs.edit { if (v.isEmpty()) it.remove(K.googleEmail) else it[K.googleEmail] = v } }
    suspend fun setLastBackup(v: Long) { ctx.settingsDs.edit { it[K.lastBackup] = v } }
    suspend fun setAutoBackup(v: Boolean) { ctx.settingsDs.edit { it[K.autoBackup] = v; it.remove(K.autoBackupError) } }
    suspend fun setBackupHash(v: String) { ctx.settingsDs.edit { it[K.backupHash] = v } }
    suspend fun setAutoBackupError(v: String) { ctx.settingsDs.edit { if (v.isEmpty()) it.remove(K.autoBackupError) else it[K.autoBackupError] = v } }

    /** مفاتيح خاصة بالجهاز لا تُنسخ ولا تُستعاد: حالة القوانين المضمّنة، وأمان القفل، وحساب جوجل نفسه. */
    private val deviceOnly = setOf("bundled_packs", "bundled_stamp", "splash_seen", "app_lock", "google_email", "last_backup_at", "auto_backup", "last_backup_hash", "auto_backup_error")

    /** كل الإعدادات القابلة للنقل بين الأجهزة، بنوع كل قيمة، لتُحفظ في النسخة الاحتياطية. */
    suspend fun exportPrefs(): org.json.JSONArray {
        val out = org.json.JSONArray()
        for ((k, v) in ctx.settingsDs.data.first().asMap().toSortedMap(compareBy<androidx.datastore.preferences.core.Preferences.Key<*>> { it.name })) {
            if (k.name in deviceOnly) continue
            val o = org.json.JSONObject().put("k", k.name)
            when (v) {
                is Int -> o.put("t", "i").put("v", v)
                is Long -> o.put("t", "l").put("v", v)
                is Float -> o.put("t", "f").put("v", v.toDouble())
                is Double -> o.put("t", "d").put("v", v)
                is Boolean -> o.put("t", "b").put("v", v)
                is String -> o.put("t", "s").put("v", v)
                is Set<*> -> o.put("t", "ss").put("v", org.json.JSONArray(v.map { it.toString() }))
                else -> continue
            }
            out.put(o)
        }
        return out
    }

    /** يطبّق إعدادات نسخة احتياطية فوق الحالية (ما لم يرد في النسخة يبقى كما هو). يرجع عدد الإعدادات المطبّقة. */
    suspend fun importPrefs(a: org.json.JSONArray): Int {
        var n = 0
        ctx.settingsDs.edit { p ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val k = o.getString("k")
                if (k in deviceOnly) continue
                when (o.getString("t")) {
                    "i" -> p[intPreferencesKey(k)] = o.getInt("v")
                    "l" -> p[longPreferencesKey(k)] = o.getLong("v")
                    "f" -> p[floatPreferencesKey(k)] = o.getDouble("v").toFloat()
                    "d" -> p[doublePreferencesKey(k)] = o.getDouble("v")
                    "b" -> p[booleanPreferencesKey(k)] = o.getBoolean("v")
                    "s" -> p[stringPreferencesKey(k)] = o.getString("v")
                    "ss" -> p[stringSetPreferencesKey(k)] = o.getJSONArray("v").let { arr -> List(arr.length()) { arr.getString(it) }.toSet() }
                    else -> continue
                }
                n++
            }
        }
        return n
    }

    suspend fun resetLawUse() { ctx.settingsDs.edit { it.remove(K.lawUse) } }

    /** يزيد عدّاد فتح قانون؛ لا يفعل شيئاً إن كانت الاختصارات معطّلة (لا تتبّع دون تفعيل الميزة). */
    suspend fun bumpLawUse(id: String) {
        ctx.settingsDs.edit {
            if (it[K.shortcutsOn] != true) return@edit
            val m = ma.juris.core.LawShortcuts.parseUse(it[K.lawUse] ?: "")
            m[id] = (m[id] ?: 0) + 1
            it[K.lawUse] = ma.juris.core.LawShortcuts.encodeUse(m)
        }
    }

    suspend fun setWidgetLaw(id: String) { ctx.settingsDs.edit { it[K.widgetLaw] = id } }
    suspend fun setSplashSeen() { ctx.settingsDs.edit { it[K.splashSeen] = true } }
    suspend fun setAppLock(v: Boolean) { ctx.settingsDs.edit { it[K.appLock] = v } }
    suspend fun setReaderFont(v: String) { ctx.settingsDs.edit { it[K.readerFont] = v } }
    suspend fun setKeepScreenOn(v: Boolean) { ctx.settingsDs.edit { it[K.keepOn] = v } }
    suspend fun setSearchMode(v: Int) { ctx.settingsDs.edit { it[K.searchMode] = v.coerceIn(0, 1) } }
    /** تنظيف لمرة واحدة: حذف مفاتيح إعدادات الاختبارات القديمة من التخزين (لا أثر لها بعد حذف الميزة). */
    suspend fun purgeLegacyQuizKeys() {
        val legacy = listOf(intPreferencesKey("quiz_count"), stringSetPreferencesKey("fav_questions"), intPreferencesKey("quiz_mode"))
        val present = ctx.settingsDs.data.first().asMap().keys.any { k -> legacy.any { it.name == k.name } }
        if (present) ctx.settingsDs.edit { p -> legacy.forEach { p.remove(it) } }
    }

    suspend fun setBundled(v: Set<String>) { ctx.settingsDs.edit { it[K.bundled] = v } }
    suspend fun setBundledStamp(v: String) { ctx.settingsDs.edit { it[K.bundledStamp] = v } }

    suspend fun setLastRead(lawId: String, ordinal: Int) {
        ctx.settingsDs.edit {
            it[K.lastLaw] = lawId
            it[K.lastOrd] = ordinal
        }
    }

}
