package ma.juris.core



/** تصنيف قانوني يضم قوانين متقاربة الموضوع، يظهر في الرئيسية عند اختيار «قانون محدد». */
data class LawCategory(val id: String, val title: String, val lawIds: List<String>)

/**
 * التصنيفات المعروضة في الرئيسية (ترتيب الظهور كما هنا). كل قانون في تصنيف واحد.
 * لإضافة قانون جديد إلى تصنيف يكفي إدراج معرّفه (law.id) في قائمة التصنيف المناسب.
 * القوانين غير المدرجة في أي تصنيف تُجمع تلقائياً في «قوانين أخرى».
 */
val LAW_CATEGORIES: List<LawCategory> = listOf(
    LawCategory(
        "real-estate", "القوانين العقارية",
        listOf(
            "land-registration-dahir", "real-rights-code", "urbanisme-12-90", "co-ownership-law",
            "lease-to-own-law", "rental-law", "expropriation-law",
            "decree-2-19-409-urbanism-control", "decree-2-23-101-agency-register", "soulalyate-guardianship-decree",
        ),
    ),
    LawCategory("criminal", "القوانين الجنائية", listOf("penal-code", "criminal-procedure")),
    LawCategory("family", "قوانين الأسرة", listOf("family-code", "civil-status-law")),
    LawCategory("civil-commercial", "القوانين المدنية والتجارية", listOf("obligations-contracts", "commercial-code", "insurance-code")),
    LawCategory("procedure-professions", "المسطرة والمهن القانونية", listOf("civil-procedure", "advocacy-law", "adoul-profession-law", "notary-profession-law")),
    LawCategory("other", "قوانين أخرى", listOf("labor-code", "constitution", "highway-code-law-52-05", "public-procurement-decree-2-22-431")),
)

/** التصنيفات مع قوانينها الموجودة فعلاً بالترتيب المعرَّف أعلاه؛ وما لا تصنيف له يذهب إلى «قوانين أخرى». */
fun <T> groupByCategory(items: List<T>, idOf: (T) -> String): List<Pair<LawCategory, List<T>>> {
    val byId = items.associateBy(idOf)
    val classified = LAW_CATEGORIES.flatMap { it.lawIds }.toSet()
    val orphans = items.filter { idOf(it) !in classified }
    return LAW_CATEGORIES.map { c ->
        val list = c.lawIds.mapNotNull { byId[it] } + if (c.id == "other") orphans else emptyList()
        c to list
    }.filter { it.second.isNotEmpty() }
}

/**
 * عدد المواد/الفصول المعروض لكل قانون = أعلى رقم رسمي للمادة فيه (الترقيم الرسمي للقانون):
 *  - «12 مكرر» و«12-1» و«2.1» تتبع المادة 12 ولا تُحتسب مادة مستقلة، مهما كثرت.
 *  - الأقسام غير الرقمية (مثل «تصدير» في الدستور) لا تُحتسب.
 *  - مثال: الالتزامات والعقود آخر فصل فيها 1250 فيُعرض 1250 (وإن وُجدت فصول فرعية مثل 65-1).
 *  - لا نُرجع صفراً أبداً لقانون فيه مواد، كي لا يُخفى عن القوائم.
 */
object ArticleCounter {
    private val lead = Regex("^(\\d+)\\s*(.*)$")
    private const val arabicDigits = "٠١٢٣٤٥٦٧٨٩"

    private fun latin(s: String): String = buildString {
        for (c in s.trim()) {
            val i = arabicDigits.indexOf(c)
            append(if (i >= 0) ('0' + i) else c)
        }
    }

    fun count(numbers: List<String>): Int {
        var max = 0
        for (raw in numbers) {
            val n = lead.find(latin(raw))?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (n > max) max = n
        }
        return maxOf(max, if (numbers.isEmpty()) 0 else 1)
    }

    /** الرقم الأساسي لمادة («12 مكرر» ← 12) أو null للأقسام غير الرقمية. */
    fun baseNumber(number: String): String? = lead.find(latin(number))?.groupValues?.get(1)
}

/**
 * ترتيب القوانين في تبويب «القوانين» (منطق خالص بلا اعتماد على Android فيمكن اختباره):
 *  - [DEFAULT]: ترتيب التطبيق المعتاد.
 *  - [BY_COUNT]: الأكثر مواداً أولاً ثم الأقل (وعند التساوي يبقى الترتيب المعتاد).
 *  - [MANUAL]: ترتيب يحدده المستخدم برفع القانون أو إنزاله؛ وما لا ذكر له (قانون جديد) يُلحق في آخر القائمة.
 * وبصورة مستقلة يمكن تجميع القوانين حسب التصنيفات ([groupByCategory]) فتتتابع قوانين كل تصنيف.
 */
object LawOrdering {
    const val DEFAULT = 0
    const val BY_COUNT = 1
    const val MANUAL = 2

    fun parse(s: String): List<String> = s.split(',').filter { it.isNotEmpty() }.distinct()

    fun encode(ids: List<String>): String = ids.joinToString(",")

    /** الترتيب اليدوي الفعلي: المحفوظ منه مقتصراً على القوانين الموجودة، ثم الباقي بترتيبه المعتاد. */
    fun effectiveManual(allIds: List<String>, saved: List<String>): List<String> {
        val present = allIds.toSet()
        val kept = saved.filter { it in present }.distinct()
        return kept + allIds.filter { it !in kept }
    }

    fun <T> order(items: List<T>, mode: Int, manual: List<String>, idOf: (T) -> String, countOf: (T) -> Int): List<T> = when (mode) {
        BY_COUNT -> items.sortedByDescending(countOf) // sortedBy مستقر: التساوي يحفظ الترتيب المعتاد
        MANUAL -> {
            val pos = effectiveManual(items.map(idOf), manual).withIndex().associate { it.value to it.index }
            items.sortedBy { pos[idOf(it)] ?: Int.MAX_VALUE }
        }
        else -> items
    }

    /** يحرّك [id] خطوة واحدة: delta = -1 للأعلى، +1 للأسفل. لا يغيّر شيئاً عند الحدّين. */
    fun move(ids: List<String>, id: String, delta: Int): List<String> {
        val i = ids.indexOf(id)
        val j = i + delta
        if (i < 0 || j < 0 || j >= ids.size) return ids
        val m = ids.toMutableList()
        val t = m[i]; m[i] = m[j]; m[j] = t
        return m
    }
}

/**
 * منطق اختصارات القوانين الأكثر استعمالاً (بلا اعتماد على Android فيمكن اختباره):
 *  - عدّاد الاستخدام يُخزَّن نصاً «id:n,id:n».
 *  - الوضع التلقائي: الأكثر فتحاً أولاً ثم تكملة بترتيب القوانين المعتاد حتى يبلغ العدد المطلوب.
 *  - الوضع اليدوي: ما اختاره المستخدم بترتيبه، مقتصراً على القوانين الموجودة.
 */
object LawShortcuts {
    /** الحدّان الأدنى والأقصى لعدد بطاقات الاختصارات (الرقم الافتراضي 3، ويمكن للمستخدم كتابة رقمه). */
    const val MIN_COUNT = 1
    const val MAX_COUNT = 20
    const val DEFAULT_COUNT = 3

    fun parseUse(s: String): MutableMap<String, Int> {
        val m = LinkedHashMap<String, Int>()
        for (part in s.split(',')) {
            val i = part.lastIndexOf(':')
            if (i <= 0) continue
            val n = part.substring(i + 1).toIntOrNull() ?: continue
            m[part.substring(0, i)] = n
        }
        return m
    }

    fun encodeUse(m: Map<String, Int>): String = m.entries.joinToString(",") { "${it.key}:${it.value}" }

    /** [orderedIds]: معرّفات القوانين بترتيب العرض المعتاد. */
    fun pick(orderedIds: List<String>, auto: Boolean, pinned: String, use: String, count: Int): List<String> {
        val n = count.coerceIn(MIN_COUNT, MAX_COUNT)
        if (!auto) {
            val pins = pinned.split(',').filter { it.isNotEmpty() && it in orderedIds }.distinct()
            return pins.take(n)
        }
        val u = parseUse(use)
        val used = orderedIds.filter { (u[it] ?: 0) > 0 }.sortedByDescending { u[it] ?: 0 }
        return (used + orderedIds.filter { it !in used }).take(n)
    }
}

/**
 * عنوان القانون كما يُعرض داخل التصنيفات في الرئيسية: إن كان العنوان طويلاً تُحذف من مقدمته كلمة
 * «قانون» أو «مرسوم» ويبقى العنوان وحده، فيتّسع الاسم كاملاً دون أن يُقطع بنقاط.
 * العناوين القصيرة (مثل «قانون الكراء») تبقى كما هي.
 */
const val LONG_TITLE_MIN = 16

private val PREFIXES = listOf("قانون ", "مرسوم ")

fun shortenLawTitle(title: String): String {
    val t = title.trim()
    if (t.length < LONG_TITLE_MIN) return t
    for (p in PREFIXES) {
        if (t.startsWith(p)) {
            val rest = t.removePrefix(p).trim()
            if (rest.isNotEmpty()) return rest
        }
    }
    return t
}
