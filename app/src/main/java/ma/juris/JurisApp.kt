package ma.juris

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ma.juris.data.BundledLaws
import ma.juris.data.LegalDatabase
import ma.juris.data.PackImporter
import ma.juris.data.Repository
import ma.juris.data.SettingsStore
import ma.juris.data.UserDatabase

class JurisApp : Application() {
    lateinit var legalDb: LegalDatabase
    lateinit var userDb: UserDatabase
    lateinit var settings: SettingsStore
    lateinit var repo: Repository
    lateinit var importer: PackImporter
    /** حالة قفل التطبيق: تبقى في العملية فلا يُعاد القفل عند تدوير الشاشة. */
    var unlocked by mutableStateOf(false)
    var lastStopAt = 0L
    /** الشعار المتحرك مطلوب عرضه (true عند بدء العملية، ويُصفَّر بعد العرض). */
    @Volatile var splashPending = true
    /** انطفأت الشاشة (أُقفل الهاتف) منذ آخر مرة فُتح فيها التطبيق. */
    @Volatile var screenWasOff = false
    /** true أثناء استيراد القوانين المضمّنة عند أول تشغيل */
    var preparing by mutableStateOf(true)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** قائمة القوانين والإعدادات محفوظتان في الذاكرة: الشاشات تعرض بياناتها من أول إطار عند التبديل بين التبويبات بدل البدء فارغة. */
    val lawsState by lazy { repo.laws.stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyList<ma.juris.data.LawEntity>()) }
    val settingsState by lazy { settings.flow.stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, ma.juris.data.SettingsStore.Settings()) }

    override fun onCreate() {
        super.onCreate()
        // القاعدة القانونية قابلة لإعادة البناء من الحزم، أما قاعدة المستخدم فلا تُمسح أبداً.
        legalDb = Room.databaseBuilder(this, LegalDatabase::class.java, "legal.db")
            .addMigrations(ma.juris.data.LEGAL_MIGRATION_1_2)
            .fallbackToDestructiveMigration()
            .build()
        userDb = Room.databaseBuilder(this, UserDatabase::class.java, "user.db")
            .addMigrations(ma.juris.data.USER_MIGRATION_1_2)
            .build()
        settings = SettingsStore(this)
        repo = Repository(legalDb, userDb, settings)
        importer = PackImporter(legalDb)
        // حالة Premium تُحمَّل قبل الإعدادات لأن الميزات المدفوعة تعتمد عليها
        ma.juris.data.Premium.init(this, appScope)

        // المسار الحرج للإقلاع: الإعدادات والقوانين تُحمَّلان فوراً (Eagerly) فتجهز الواجهة أسرع؛ كل ما عداهما يُؤجَّل.
        lawsState; settingsState
        // قفل الهاتف = انطفاء الشاشة: يُسجَّل ليظهر الشعار المتحرك عند الرجوع إلى التطبيق.
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context?, i: android.content.Intent?) { screenWasOff = true }
            },
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        appScope.launch { publishQuickShortcuts() }
        appScope.launch { deferredStartup() }
        appScope.launch {
            repo.ensureSeed()
            // لا نصوص تجريبية: يُحذف ما بقي منها من نسخ قديمة.
            repo.purgeSamples()
            // القوانين المضمّنة داخل التطبيق (assets/laws): جاهزة دون رفع يدوي.
            val bundled = BundledLaws(this@JurisApp, importer, legalDb, settings) { repo.clearLaw(it) }
            try {
                bundled.run()
            } finally {
                preparing = false
            }
            // إعادة العدّ تقرأ أرقام كل المواد: لا لزوم لها حين لم يتغير شيء منذ آخر تشغيل.
            if (!bundled.fastPath) repo.recountLaws()
        }
    }

    /**
     * أعمال ثانوية لا تحتاجها الشاشة الأولى: تُشغَّل بعد ثوانٍ من الإقلاع كي لا تزاحم استيراد القوانين وأول رسم.
     */
    private suspend fun deferredStartup() = kotlinx.coroutines.coroutineScope {
        kotlinx.coroutines.delay(3500)
        // تنظيف بقايا الاختبارات القديمة (سجلات الأسئلة المطروحة ومفاتيح الإعدادات).
        launch {
            java.io.File(filesDir, "quiz_history").deleteRecursively()
            settings.purgeLegacyQuizKeys()
        }
        // لون الودجت يتبع المظهر ولوحة الألوان: يُحدَّث عند تغييرهما في الإعدادات.
        launch {
            settings.flow.map { it.themeMode to it.accent }.distinctUntilChanged().drop(1).collect {
                ma.juris.widget.SearchWidgetProvider.refreshAll(this@JurisApp)
            }
        }
        // تذكيرات مراجعة الملاحظات: تُعاد جدولتها (لا شيء يعمل إن لم يفعّل المستخدم تذكيراً على ملاحظة).
        launch { runCatching { ma.juris.work.NoteReminders.rescheduleAll(this@JurisApp) } }
        // يُعاد ضمان جدولة النسخ التلقائي (KEEP: لا يكرر المهمة إن كانت مجدولة)
        launch { runCatching { val st = settings.current(); if (st.autoBackup && st.googleEmail.isNotEmpty()) ma.juris.work.AutoBackup.schedule(this@JurisApp) } }
        // اختصار «تابع القراءة» عند الضغط المطوّل على الأيقونة: يتبع آخر مادة قُرئت.
        launch {
            settings.flow.map { it.lastLawId to it.lastOrdinal }.distinctUntilChanged().collectLatest { (lawId, idx) ->
                if (lawId.isEmpty()) return@collectLatest
                kotlinx.coroutines.delay(2000)
                runCatching {
                    val law = repo.law(lawId) ?: return@runCatching
                    val head = repo.headsNow(lawId).getOrNull(idx) ?: return@runCatching
                    val intent = android.content.Intent(this@JurisApp, MainActivity::class.java)
                        .setAction(android.content.Intent.ACTION_VIEW)
                        .putExtra("route", "reader/$lawId/$idx")
                    val sc = androidx.core.content.pm.ShortcutInfoCompat.Builder(this@JurisApp, "continue")
                        .setShortLabel(getString(R.string.sc_continue_short))
                        .setLongLabel("تابع: " + ma.juris.ui.articleTitle(law.articleLabel, head.number) + " — " + law.title)
                        .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this@JurisApp, R.drawable.ic_sc_search))
                        .setIntent(intent)
                        .setRank(2)
                        .build()
                    androidx.core.content.pm.ShortcutManagerCompat.pushDynamicShortcut(this@JurisApp, sc)
                }
            }
        }
    }

    /**
     * اختصارا «بحث برقم المادة» و«بحث بكلمات أو عبارة» عند الضغط المطوّل على الأيقونة.
     * تُبنى برمجياً بالـ Intent الصريح (اسم الحزمة الحقيقي للتطبيق)، فتعمل أياً كان applicationId؛
     * الاختصارات الثابتة في XML كانت تشير إلى اسم حزمة خاطئ فلا تفتح شيئاً.
     */
    private fun publishQuickShortcuts() {
        runCatching {
            fun sc(id: String, short: Int, long: Int, icon: Int, action: String, rank: Int) =
                androidx.core.content.pm.ShortcutInfoCompat.Builder(this, id)
                    .setShortLabel(getString(short))
                    .setLongLabel(getString(long))
                    .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, icon))
                    .setRank(rank)
                    .setIntent(
                        android.content.Intent(this, ma.juris.widget.QuickSearchActivity::class.java)
                            .setAction(action)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    )
                    .build()
            androidx.core.content.pm.ShortcutManagerCompat.addDynamicShortcuts(
                this,
                listOf(
                    sc("search_number", R.string.sc_number_short, R.string.sc_number_long, R.drawable.ic_sc_number, ma.juris.widget.QuickSearchActivity.ACTION_NUMBER, 0),
                    sc("search_words", R.string.sc_words_short, R.string.sc_words_long, R.drawable.ic_sc_search, ma.juris.widget.QuickSearchActivity.ACTION_WORDS, 1),
                ),
            )
        }
    }
}
