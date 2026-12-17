package ma.juris.core

/**
 * مقارنة نصين قانونيين على مستوى الكلمات مع إبراز الاختلافات.
 * المطابقة تتجاهل التشكيل وفروق الألف والياء والتاء المربوطة وعلامات الترقيم الطرفية (نفس تطبيع البحث)،
 * فلا يُعدّ «الْتَّقَادُم» و«التقادم.» اختلافاً. الناتج قطع نصية بنص الأصل نفسه، علامتها changed للكلمات
 * المحذوفة (في النص الأول) أو المضافة (في النص الثاني).
 */
object TextDiff {
    class Seg(val text: String, val changed: Boolean)

    enum class Kind { SAME, ADDED, REPLACED, DELETED }

    /** اختلاف واحد: العبارة السابقة والجديدة، مع بضع كلمات تسبقه لتحديد موضعه. */
    class Change(val kind: Kind, val before: String, val after: String, val context: String)

    class Part(val text: String, val kind: Kind)

    class Result(
        val left: List<Seg>,
        val right: List<Seg>,
        /** كلمات في النص الأول غير موجودة في الثاني */
        val removed: Int,
        /** كلمات في النص الثاني غير موجودة في الأول */
        val added: Int,
        val same: Int,
        /** نسبة التشابه 0..100 (معامل Dice على الكلمات) */
        val similarity: Int,
        val changes: List<Change>,
        /** النص الجديد كاملاً مقسماً حسب نوع كل قطعة */
        val newParts: List<Part>,
    ) {
        val identical: Boolean get() = removed == 0 && added == 0
    }

    private class Tok(val text: String, val key: String)

    /** أقصى حجم لجدول المطابقة (كلمات النص الأول × الثاني)؛ ما فوقه يُعامل الجزء الأوسط كتغيير واحد. */
    private const val MAX_CELLS = 4_000_000

    private val word = Regex("\\S+")

    private fun tokenize(s: String): List<Tok> {
        val out = ArrayList<Tok>()
        var last = 0
        for (m in word.findAll(s)) {
            // نحتفظ بالفاصل (مسافة أو سطر جديد) الذي يسبق الكلمة كي يُعاد بناء النص كما هو
            val raw = m.value
            val k = ArabicText.normalize(raw).trim { !it.isLetterOrDigit() }.ifEmpty { raw }
            out.add(Tok(s.substring(last, m.range.last + 1), k))
            last = m.range.last + 1
        }
        return out
    }

    fun diff(a: String, b: String): Result {
        val ta = tokenize(a.trim())
        val tb = tokenize(b.trim())
        var pre = 0
        while (pre < ta.size && pre < tb.size && ta[pre].key == tb[pre].key) pre++
        var suf = 0
        while (suf < ta.size - pre && suf < tb.size - pre && ta[ta.size - 1 - suf].key == tb[tb.size - 1 - suf].key) suf++
        val ma = ta.size - pre - suf
        val mb = tb.size - pre - suf

        // keepA/keepB: هل الكلمة مشتركة (تبقى بلا إبراز)
        val keepA = BooleanArray(ta.size)
        val keepB = BooleanArray(tb.size)
        for (i in 0 until pre) { keepA[i] = true; keepB[i] = true }
        for (i in 0 until suf) { keepA[ta.size - 1 - i] = true; keepB[tb.size - 1 - i] = true }

        if (ma > 0 && mb > 0 && ma.toLong() * mb <= MAX_CELLS) {
            val w = mb + 1
            val dp = IntArray((ma + 1) * w)
            for (i in ma - 1 downTo 0) for (j in mb - 1 downTo 0) {
                dp[i * w + j] =
                    if (ta[pre + i].key == tb[pre + j].key) dp[(i + 1) * w + j + 1] + 1
                    else maxOf(dp[(i + 1) * w + j], dp[i * w + j + 1])
            }
            var i = 0
            var j = 0
            while (i < ma && j < mb) {
                if (ta[pre + i].key == tb[pre + j].key) { keepA[pre + i] = true; keepB[pre + j] = true; i++; j++ }
                else if (dp[(i + 1) * w + j] >= dp[i * w + j + 1]) i++ else j++
            }
        }

        val same = keepA.count { it }
        val removed = ta.size - same
        val added = tb.size - same
        val total = ta.size + tb.size
        val sim = if (total == 0) 100 else Math.round(200.0 * same / total).toInt()
        val changes = ArrayList<Change>()
        val parts = ArrayList<Part>()
        var i = 0
        var j = 0
        while (i < ta.size || j < tb.size) {
            if (i < ta.size && j < tb.size && keepA[i] && keepB[j]) {
                parts.add(Part(tb[j].text, Kind.SAME)); i++; j++
                continue
            }
            val i0 = i
            val j0 = j
            while (i < ta.size && !keepA[i]) i++
            while (j < tb.size && !keepB[j]) j++
            val old = ta.subList(i0, i).joinToString("") { it.text }.trim()
            val new = tb.subList(j0, j).joinToString("") { it.text }.trim()
            val kind = when {
                old.isEmpty() -> Kind.ADDED
                new.isEmpty() -> Kind.DELETED
                else -> Kind.REPLACED
            }
            val context = ta.subList(maxOf(0, i0 - 5), i0).joinToString("") { it.text }.trim()
            changes.add(Change(kind, old, new, context))
            for (k in j0 until j) parts.add(Part(tb[k].text, kind))
        }
        return Result(segs(ta, keepA), segs(tb, keepB), removed, added, same, sim, changes, parts)
    }

    /** يدمج الكلمات المتتالية من النوع نفسه في قطعة واحدة. */
    private fun segs(t: List<Tok>, keep: BooleanArray): List<Seg> {
        val out = ArrayList<Seg>()
        val sb = StringBuilder()
        var cur = false
        var started = false
        for (i in t.indices) {
            val changed = !keep[i]
            if (started && changed != cur) { out.add(Seg(sb.toString(), cur)); sb.setLength(0) }
            sb.append(t[i].text); cur = changed; started = true
        }
        if (started) out.add(Seg(sb.toString(), cur))
        return out
    }
}
