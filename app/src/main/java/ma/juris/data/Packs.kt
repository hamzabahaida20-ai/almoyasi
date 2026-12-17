package ma.juris.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import androidx.room.withTransaction
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ma.juris.core.ArabicText
import ma.juris.core.ArticleCounter
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class PackException(message: String) : Exception(message)

/**
 * يستورد «حزمة قانون» JSON إلى القاعدة القانونية داخل معاملة واحدة: إما أن تنجح كاملة أو تبقى
 * النسخة المحلية السابقة كما هي. لا يمسّ بيانات المستخدم (المفضلة، المراجعة، الملاحظات، النتائج).
 *
 * صيغة الحزمة (schema = 1) موثّقة في README.md.
 */
class PackImporter(private val db: LegalDatabase) {

    class ImportResult(val lawId: String, val title: String, val articles: Int)

    suspend fun importJson(json: String): ImportResult = withContext(Dispatchers.IO) {
        val parsed = try {
            parse(json)
        } catch (e: JSONException) {
            throw PackException("ملف الحزمة غير صالح: ${e.message}")
        }
        db.withTransaction {
            val existing = db.laws().getLaw(parsed.law.id)
            val law = parsed.law.copy(sortOrder = existing?.sortOrder ?: parsed.law.sortOrder)
            db.articles().deleteByLaw(law.id)
            db.laws().upsertLaw(law)
            parsed.articles.chunked(500).forEach { db.articles().insertAll(it) }
        }
        ImportResult(parsed.law.id, parsed.law.title, parsed.articles.size)
    }

    /**
     * استيراد متدرّج من تدفق (مثل ملف في assets) دون تحميله كله في الذاكرة: تُقرأ المواد دفعات من 300 وتُكتب فوراً.
     * المعاملة واحدة: أي خطأ في أي موضع يُلغي كل شيء وتبقى النسخة السابقة كما هي.
     */
    suspend fun importStream(open: () -> java.io.InputStream): ImportResult = withContext(Dispatchers.IO) {
        try {
            db.withTransaction {
                open().use { ins ->
                    android.util.JsonReader(java.io.InputStreamReader(ins, Charsets.UTF_8).buffered(16 * 1024)).use { reader ->
                        val parser = PackStreamParser(reader)
                        val header = parser.readHeader()
                        val existing = db.laws().getLaw(header.id)
                        val law = header.copy(sortOrder = existing?.sortOrder ?: header.sortOrder)
                        db.articles().deleteByLaw(law.id)
                        db.laws().upsertLaw(law)
                        while (true) {
                            val batch = parser.nextBatch(300)
                            if (batch.isEmpty()) break
                            db.articles().insertAll(batch)
                        }
                        val count = parser.countArticles()
                        db.laws().setCount(law.id, count)
                        ImportResult(law.id, law.title, parser.articlesRead)
                    }
                }
            }
        } catch (e: java.io.IOException) {
            throw PackException("ملف الحزمة غير صالح: ${e.message}")
        } catch (e: IllegalStateException) {
            throw PackException("ملف الحزمة غير صالح: ${e.message}")
        }
    }

    private class Parsed(val law: LawEntity, val articles: List<ArticleEntity>)

    private fun parse(json: String): Parsed {
        val root = JSONObject(json)
        if (root.optInt("schema", 0) != 1) throw PackException("إصدار صيغة الحزمة غير مدعوم (المطلوب schema = 1)")
        val lj = root.optJSONObject("law") ?: throw PackException("الحقل law مفقود")
        val id = lj.optString("id").trim()
        if (!Regex("[a-z0-9_-]{2,40}").matches(id)) {
            throw PackException("معرّف القانون (law.id) يجب أن يتكوّن من أحرف لاتينية صغيرة وأرقام وشرطات")
        }
        val title = lj.optString("title").trim()
        if (title.isEmpty()) throw PackException("عنوان القانون (law.title) مفقود")
        val arts = root.optJSONArray("articles") ?: throw PackException("الحقل articles مفقود")
        if (arts.length() == 0) throw PackException("لا توجد مواد داخل الحزمة")

        val label = lj.optString("articleLabel").trim().ifEmpty { "المادة" }
        val seen = HashMap<String, Int>()
        val articles = ArrayList<ArticleEntity>(arts.length())
        for (i in 0 until arts.length()) {
            val a = arts.getJSONObject(i)
            val num = a.optString("n").trim()
            val text = a.optString("text").trim()
            if (num.isEmpty() || text.isEmpty()) throw PackException("مادة غير مكتملة في الموضع ${i + 1}")
            var key = ArabicText.articleKey(num)
            if (key.isEmpty()) throw PackException("رقم مادة غير صالح في الموضع ${i + 1}: $num")
            val c = (seen[key] ?: 0) + 1
            seen[key] = c
            if (c > 1) key = "$key ($c)"
            articles.add(
                ArticleEntity(
                    lawId = id, ordinal = i, number = num, numberKey = key,
                    heading = a.optString("heading").trim(), text = text,
                    searchText = ArabicText.normalize(text),
                )
            )
        }

        val law = LawEntity(
            id = id,
            title = title,
            shortName = lj.optString("shortName").trim().ifEmpty { title },
            articleLabel = label,
            sortOrder = lj.optInt("sortOrder", 100),
            officialNumber = lj.optString("officialNumber").trim(),
            issueDate = lj.optString("issueDate").trim(),
            publicationDate = lj.optString("publicationDate").trim(),
            effectiveDate = lj.optString("effectiveDate").trim(),
            amendments = lj.optString("amendments").trim(),
            source = lj.optString("source").trim(),
            sourceUrl = lj.optString("sourceUrl").trim(),
            lastVerified = lj.optString("lastVerified").trim(),
            version = lj.optString("version").trim(),
            isSample = lj.optBoolean("isSample", false),
            articleCount = ArticleCounter.count(articles.map { it.number }),
        )
        return Parsed(law, articles)
    }
}

/**
 * قارئ متدرّج (streaming) لحزمة قانون JSON: يقرأ الملف قطعة قطعة من التدفق بدل تحميله كله كنص ثم شجرة JSON،
 * فلا تبقى في الذاكرة إلا دفعة صغيرة من المواد. يلزم ترتيب الحقول: schema ثم law ثم articles (كل حزم التطبيق كذلك).
 * الصيغة والتحققات مطابقة لـ [PackImporter.importJson]. لا يستدعي قاعدة البيانات: المستورِد هو من يكتب الدفعات.
 */
class PackStreamParser(private val r: JsonReader) {
    private var schema = 0
    private var done = false
    private lateinit var lawId: String
    private var ordinal = 0
    private val seen = HashMap<String, Int>()
    private val numbers = ArrayList<String>()

    /** عدد المواد التي قُرئت حتى الآن. */
    val articlesRead: Int get() = ordinal

    /** أرقام المواد المقروءة (نصوص قصيرة) لحساب عدد المواد بعد انتهاء القراءة. */
    fun countArticles(): Int = ArticleCounter.count(numbers)

    /** يقرأ schema وlaw ويقف داخل مصفوفة articles جاهزاً لـ [nextBatch]. */
    fun readHeader(): LawEntity {
        r.beginObject()
        var law: LawEntity? = null
        while (r.hasNext()) {
            when (r.nextName()) {
                "schema" -> schema = str().trim().toIntOrNull() ?: 0
                "law" -> law = readLaw()
                "articles" -> {
                    if (schema != 1) throw PackException("إصدار صيغة الحزمة غير مدعوم (المطلوب schema = 1)")
                    val l = law ?: throw PackException("الحقل law مفقود أو يأتي بعد articles")
                    if (r.peek() != JsonToken.BEGIN_ARRAY) throw PackException("الحقل articles يجب أن يكون مصفوفة")
                    r.beginArray()
                    lawId = l.id
                    return l
                }
                else -> r.skipValue()
            }
        }
        throw PackException(if (law == null) "الحقل law مفقود" else "الحقل articles مفقود")
    }

    /** يعيد حتى [max] مادة؛ قائمة فارغة تعني انتهاء المصفوفة. */
    fun nextBatch(max: Int): List<ArticleEntity> {
        val out = ArrayList<ArticleEntity>(max)
        while (out.size < max && r.hasNext()) out.add(readArticle())
        if (!done && !r.hasNext()) {
            r.endArray()
            done = true
            if (ordinal == 0) throw PackException("لا توجد مواد داخل الحزمة")
        }
        return out
    }

    private fun readLaw(): LawEntity {
        val m = HashMap<String, String>()
        r.beginObject()
        while (r.hasNext()) {
            val k = r.nextName()
            m[k] = str()
        }
        r.endObject()
        val id = (m["id"] ?: "").trim()
        if (!Regex("[a-z0-9_-]{2,40}").matches(id)) {
            throw PackException("معرّف القانون (law.id) يجب أن يتكوّن من أحرف لاتينية صغيرة وأرقام وشرطات")
        }
        val title = (m["title"] ?: "").trim()
        if (title.isEmpty()) throw PackException("عنوان القانون (law.title) مفقود")
        fun s(k: String) = (m[k] ?: "").trim()
        return LawEntity(
            id = id,
            title = title,
            shortName = s("shortName").ifEmpty { title },
            articleLabel = s("articleLabel").ifEmpty { "المادة" },
            sortOrder = s("sortOrder").toIntOrNull() ?: 100,
            officialNumber = s("officialNumber"),
            issueDate = s("issueDate"),
            publicationDate = s("publicationDate"),
            effectiveDate = s("effectiveDate"),
            amendments = s("amendments"),
            source = s("source"),
            sourceUrl = s("sourceUrl"),
            lastVerified = s("lastVerified"),
            version = s("version"),
            isSample = s("isSample").equals("true", ignoreCase = true),
            articleCount = 0,
        )
    }

    private fun readArticle(): ArticleEntity {
        var num = ""
        var text = ""
        var heading = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "n" -> num = str().trim()
                "text" -> text = str().trim()
                "heading" -> heading = str().trim()
                else -> r.skipValue()
            }
        }
        r.endObject()
        val i = ordinal
        if (num.isEmpty() || text.isEmpty()) throw PackException("مادة غير مكتملة في الموضع ${i + 1}")
        var key = ArabicText.articleKey(num)
        if (key.isEmpty()) throw PackException("رقم مادة غير صالح في الموضع ${i + 1}: $num")
        val c = (seen[key] ?: 0) + 1
        seen[key] = c
        if (c > 1) key = "$key ($c)"
        ordinal = i + 1
        numbers.add(num)
        return ArticleEntity(
            lawId = lawId, ordinal = i, number = num, numberKey = key,
            heading = heading, text = text, searchText = ArabicText.normalize(text),
        )
    }

    /** قيمة JSON مبسّطة كنص: سلسلة أو رقم أو منطقي؛ وغيرها يُتجاهل. */
    private fun str(): String = when (r.peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
        JsonToken.BOOLEAN -> r.nextBoolean().toString()
        JsonToken.NULL -> { r.nextNull(); "" }
        else -> { r.skipValue(); "" }
    }
}

/**
 * يستورد تلقائياً كل ملفات الحزم JSON الموجودة داخل التطبيق في `assets/laws/` عند أول تشغيل،
 * فيجد المستخدم القوانين جاهزة دون رفع يدوي. يُعاد استيراد الملف فقط إذا تغيّر محتواه
 * (إصدار جديد من التطبيق) أو إذا فُقد قانونه من القاعدة. لا يمسّ المفضلة ولا بيانات المستخدم.
 * ملف تالف لا يوقف بقية الملفات.
 */
class BundledLaws(
    private val ctx: Context,
    private val importer: PackImporter,
    private val db: LegalDatabase,
    private val settings: SettingsStore,
    /** يحذف قانوناً (نصوصه فقط، لا بيانات المستخدم) */
    private val clear: suspend (String) -> Unit,
) {
    /** true إن تخطّى هذا التشغيل قراءة الملفات كلياً (لا تغيير منذ آخر فحص ناجح). */
    var fastPath = false
        private set

    /** تتغير مع كل تثبيت/تحديث للتطبيق، فتُفحص الحزم من جديد بعد أي إصدار جديد فقط. */
    private fun stamp(): String = try {
        "${ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime}|${ma.juris.core.ArabicText.NORM_VERSION}"
    } catch (e: Exception) {
        ""
    }

    /** SHA-256 لمحتوى الملف + بايت إصدار التطبيع، قراءةً بالتدفق. مطابقة تماماً لـ sha256(bytes + NORM_VERSION). */
    private fun hashOf(file: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        ctx.assets.open("laws/$file").use { ins ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        md.update(ma.juris.core.ArabicText.NORM_VERSION.toByte())
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** يرجع عدد الحزم التي استُوردت فعلاً في هذا التشغيل. */
    suspend fun run(): Int = withContext(Dispatchers.IO) {
        val files = (ctx.assets.list("laws") ?: emptyArray()).filter { it.endsWith(".json", ignoreCase = true) }.sorted()
        // كل عنصر مخزَّن بصيغة: اسم الملف|بصمة المحتوى|معرّف القانون
        val cur = settings.current()
        val known = cur.bundled.map { it.split('|') }.filter { it.size >= 3 }.associateBy { it[0] }
        val st = stamp()
        // مسار سريع: لا تغيير في الملفات ولا في القاعدة، فلا حاجة لقراءة 4.4 ميغابايت وحساب SHA-256 في كل تشغيل.
        if (st.isNotEmpty() && cur.bundledStamp == st && files.isNotEmpty() && known.keys == files.toSet()) {
            val laws = db.laws().getLaws().associateBy { it.id }
            if (known.values.all { (laws[it[2]]?.articleCount ?: 0) > 0 }) {
                fastPath = true
                return@withContext 0
            }
        }
        // ملف حُذف من التطبيق في إصدار جديد (مثل القانون النموذجي): يُحذف قانونه من القاعدة أيضاً.
        val gone = known.filterKeys { it !in files }
        for ((_, parts) in gone) {
            try { clear(parts[2]) } catch (e: Exception) { }
        }
        if (files.isEmpty()) {
            settings.setBundled(emptySet())
            return@withContext 0
        }
        val entries = HashSet<String>()
        var imported = 0
        var failed = false
        for (f in files) {
            try {
                // البصمة تُحسب بالبث (16 كيلوبايت في كل مرة) فلا يُحمَّل الملف في الذاكرة؛ وهي نفس قيمة الطريقة القديمة.
                val hash = hashOf(f)
                val prev = known[f]
                if (prev != null && prev[1] == hash && (db.laws().getLaw(prev[2])?.articleCount ?: 0) > 0) {
                    entries.add(prev.joinToString("|"))
                    continue
                }
                val r = importer.importStream { ctx.assets.open("laws/$f") }
                entries.add("$f|$hash|${r.lawId}")
                imported++
            } catch (e: Exception) {
                // ملف غير صالح: نتجاهله ونُكمل
                failed = true
            }
        }
        settings.setBundled(entries)
        // لا تُحفظ البصمة إن فشل ملف: يُعاد الفحص الكامل في التشغيل التالي.
        if (!failed) settings.setBundledStamp(st)
        imported
    }
}
