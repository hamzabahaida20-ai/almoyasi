package ma.juris.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ma.juris.core.ArabicText
import org.json.JSONArray
import org.json.JSONObject

/**
 * ملاحظة شخصية. numberKey فارغ = ملاحظة عامة، و lawId فارغ = دون قانون.
 * الحقول الأربعة الأخيرة اختيارية وقيمها الافتراضية تجعل الملاحظات القديمة المحفوظة تُقرأ كما هي دون فقد.
 * معرّف الملاحظة هو وقت إنشائها (يُنشأ بـ currentTimeMillis)، فهو تاريخ الإضافة لكل الملاحظات القديمة والجديدة.
 */
data class Note(
    val id: Long, val title: String, val body: String,
    val lawId: String = "", val numberKey: String = "", val number: String = "",
    val updated: Long = System.currentTimeMillis(),
    val category: String = "", val pinned: Boolean = false,
    /** وقت تذكير المراجعة (0 = بلا تذكير). */
    val reminderAt: Long = 0L,
) {
    /** تاريخ الإنشاء. */
    val created: Long get() = id
}

/** تُحفظ الملاحظات في ملف مستقل، فلا تتأثر بإعادة استيراد القوانين. */
object NotesStore {
    private val state = MutableStateFlow<List<Note>>(emptyList())
    val notes = state.asStateFlow()
    private var file: AtomicFile? = null

    @Synchronized
    fun load(ctx: Context) {
        if (file != null) return
        val f = AtomicFile(File(ctx.applicationContext.filesDir, "notes.json"))
        file = f
        if (!f.baseFile.exists()) return
        // نسخة احتياطية تُؤخذ مرة واحدة قبل أول حفظ بالصيغة الموسّعة، فلا تُفقد ملاحظاتك القديمة مهما حدث.
        runCatching {
            val bak = File(ctx.applicationContext.filesDir, "notes.v1.bak")
            if (!bak.exists()) f.baseFile.copyTo(bak)
        }
        runCatching {
            val a = JSONArray(String(f.readFully(), Charsets.UTF_8))
            state.value = List(a.length()) { i -> noteFromJson(a.getJSONObject(i)) }
        }.onFailure { f.baseFile.copyTo(File(f.baseFile.path + ".bak"), overwrite = true) }
    }

    /** نسخة من الملاحظات الحالية (للنسخ الاحتياطي). */
    fun snapshot(): List<Note> = state.value

    /** يدمج ملاحظات نسخة احتياطية دون حذف أي ملاحظة محلية؛ يرجع عدد الملاحظات التي أُضيفت أو حُدِّثت. */
    @Synchronized
    fun merge(incoming: List<Note>): Int {
        val merged = mergeNotes(state.value, incoming)
        val changed = merged.count { m -> state.value.none { it == m } }
        if (changed > 0) write(merged)
        return changed
    }

    @Synchronized
    fun save(n: Note) = write(listOf(n) + state.value.filter { it.id != n.id })

    @Synchronized
    fun delete(id: Long) = write(state.value.filter { it.id != id })

    private fun write(list: List<Note>) {
        val f = file ?: return
        val a = JSONArray()
        list.forEach { a.put(noteToJson(it)) }
        val out = f.startWrite()
        try { out.write(a.toString().toByteArray()); f.finishWrite(out); state.value = list }
        catch (e: Exception) { f.failWrite(out) }
    }
}

fun noteToJson(it: Note): JSONObject = JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)
    .put("lawId", it.lawId).put("key", it.numberKey).put("number", it.number).put("updated", it.updated)
    .put("cat", it.category).put("pin", it.pinned).put("remind", it.reminderAt)

fun noteFromJson(o: JSONObject): Note = o.run {
    Note(
        getLong("id"), getString("title"), getString("body"), optString("lawId"), optString("key"), optString("number"), getLong("updated"),
        category = optString("cat"), pinned = optBoolean("pin", false), reminderAt = optLong("remind", 0L),
    )
}

/** دمج آمن: كل ملاحظات الجهاز تبقى، وملاحظة النسخة تحلّ محل المحلية بنفس المعرّف فقط إذا كانت أحدث. */
fun mergeNotes(local: List<Note>, incoming: List<Note>): List<Note> {
    val byId = LinkedHashMap<Long, Note>()
    local.forEach { byId[it.id] = it }
    incoming.forEach { n -> val cur = byId[n.id]; if (cur == null || n.updated > cur.updated) byId[n.id] = n }
    return byId.values.sortedByDescending { it.updated }
}

/** طرق فرز الملاحظات. المثبّتة تظهر دائماً في الأعلى مهما كان الفرز. */
enum class NoteSort(val label: String) {
    NEWEST("الأحدث"),
    OLDEST("الأقدم"),
    LAW("حسب القانون"),
    CATEGORY("حسب التصنيف"),
    TITLE("حسب العنوان"),
}

/** تصنيفات مقترحة عند الكتابة (يمكن للمستخدم كتابة أي تصنيف آخر). */
val DEFAULT_NOTE_CATEGORIES = listOf("دراسة", "مراجعة", "اجتهاد قضائي", "مسطرة", "هام")

/** البحث والتصفية والفرز: دوال خالصة بلا أي اعتماد على أندرويد فيسهل اختبارها. */
object NotesView {
    /**
     * @param category null = كل التصنيفات.
     * @param lawId null = كل القوانين، و"" = الملاحظات التي بلا قانون.
     * @param byUpdated true: يُعتمد تاريخ آخر تعديل في الفرز، وإلا تاريخ الإضافة.
     */
    fun apply(
        all: List<Note>,
        query: String,
        category: String?,
        lawId: String?,
        sort: NoteSort,
        byUpdated: Boolean,
        lawTitle: (String) -> String,
    ): List<Note> {
        val q = ArabicText.normalize(query.trim())
        val filtered = all.filter { n ->
            (category == null || n.category == category) &&
                (lawId == null || n.lawId == lawId) &&
                (q.isEmpty() || ArabicText.normalize(
                    "${n.title} ${n.body} ${n.number} ${n.category} ${if (n.lawId.isEmpty()) "" else lawTitle(n.lawId)}"
                ).contains(q))
        }
        fun time(n: Note) = if (byUpdated) n.updated else n.created
        val newestFirst = compareByDescending<Note> { time(it) }
        val order: Comparator<Note> = when (sort) {
            NoteSort.NEWEST -> newestFirst
            NoteSort.OLDEST -> compareBy<Note> { time(it) }
            NoteSort.LAW -> compareBy<Note> { if (it.lawId.isEmpty()) LAST else ArabicText.normalize(lawTitle(it.lawId)) }.then(newestFirst)
            NoteSort.CATEGORY -> compareBy<Note> { if (it.category.isEmpty()) LAST else ArabicText.normalize(it.category) }.then(newestFirst)
            NoteSort.TITLE -> compareBy<Note> { ArabicText.normalize(it.title.ifEmpty { it.body }) }.then(newestFirst)
        }
        return filtered.sortedWith(compareByDescending<Note> { it.pinned }.then(order))
    }

    fun categories(all: List<Note>): List<String> =
        all.map { it.category }.filter { it.isNotEmpty() }.distinct().sorted()

    fun linkedCount(all: List<Note>): Int = all.count { it.lawId.isNotEmpty() }

    fun pinnedCount(all: List<Note>): Int = all.count { it.pinned }

    private const val LAST = "\uFFFF"
}

/** تنسيق التاريخ والنص المنسوخ/المصدَّر. */
object NoteFormat {
    private val MONTHS = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )

    /** «14 ديسمبر 2026» بأرقام لاتينية. */
    fun date(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return "${c.get(Calendar.DAY_OF_MONTH)} ${MONTHS[c.get(Calendar.MONTH)]} ${c.get(Calendar.YEAR)}"
    }

    /** «14 ديسمبر 2026 — 09:00». */
    fun dateTime(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return date(ms) + " — " + String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }

    /** رقمان على الأقل: 3 ← «03». */
    fun count2(n: Int): String = String.format(Locale.US, "%02d", n)

    /** نص ملاحظة واحدة للنسخ والمشاركة. */
    fun toText(n: Note, lawTitle: String): String {
        val sb = StringBuilder()
        sb.append(n.title.ifEmpty { "دون عنوان" }).append('\n')
        if (n.lawId.isNotEmpty()) {
            sb.append("المرجع: ").append(lawTitle.ifEmpty { n.lawId })
            if (n.number.isNotEmpty()) sb.append(" • ").append(n.number)
            sb.append('\n')
        }
        if (n.category.isNotEmpty()) sb.append("التصنيف: ").append(n.category).append('\n')
        sb.append("تاريخ الإنشاء: ").append(date(n.created)).append('\n')
        if (n.body.isNotEmpty()) sb.append('\n').append(n.body)
        return sb.toString().trimEnd()
    }

    /** تصدير مجموعة ملاحظات في ملف نصي واحد. */
    fun exportAll(notes: List<Note>, lawTitle: (String) -> String): String =
        "ملاحظاتي القانونية — ${notes.size} ملاحظة\n\n" +
            notes.joinToString("\n\n————————————\n\n") { toText(it, lawTitle(it.lawId)) }
}
