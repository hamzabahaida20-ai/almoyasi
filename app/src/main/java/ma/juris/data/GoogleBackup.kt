package ma.juris.data

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.Scopes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import ma.juris.JurisApp
import org.json.JSONArray
import org.json.JSONObject

class DriveException(val code: Int, message: String) : IOException(message)

/**
 * ربط حساب جوجل ونسخ البيانات احتياطياً إلى «مجلد بيانات التطبيق» (appDataFolder) في Google Drive.
 * هذا المجلد مخفي ولا يراه المستخدم في Drive ولا يصل إليه أي تطبيق آخر، والصلاحية المطلوبة drive.appdata فقط
 * (لا وصول إلى ملفات Drive الأخرى). لا حاجة إلى ملف google-services.json؛ يكفي عميل OAuth من نوع Android.
 */
object DriveBackup {
    const val FILE_NAME = "juris-backup.json"
    private const val API = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
    private const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"

    private fun request() = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(SCOPE_APPDATA), Scope(Scopes.EMAIL)))
        .build()

    /** يطلب الصلاحية. إن احتاج موافقة المستخدم فنتيجته تحمل hasResolution() ويُشغَّل pendingIntent من الواجهة. */
    suspend fun authorize(ctx: Context): AuthorizationResult =
        Identity.getAuthorizationClient(ctx).authorize(request()).await()

    fun resultFromIntent(ctx: Context, data: Intent?): AuthorizationResult =
        Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data)

    /** بريد الحساب المرتبط (لعرضه فقط). */
    suspend fun email(token: String): String = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(String(call("GET", "https://www.googleapis.com/oauth2/v3/userinfo", token))).optString("email")
        }.getOrDefault("")
    }

    /** يحفظ النسخة: يحدّث الملف إن وُجد وإلا ينشئه. */
    suspend fun upload(token: String, json: String) = withContext(Dispatchers.IO) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val id = findId(token)
        if (id != null) {
            call("POST", "$UPLOAD/$id?uploadType=media", token, bytes, "application/json", override = "PATCH")
        } else {
            val boundary = "juris" + System.currentTimeMillis()
            val meta = JSONObject().put("name", FILE_NAME).put("parents", org.json.JSONArray().put("appDataFolder")).toString()
            val body = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
                "--$boundary\r\nContent-Type: application/json\r\n\r\n").toByteArray() + bytes + "\r\n--$boundary--".toByteArray()
            call("POST", "$UPLOAD?uploadType=multipart", token, body, "multipart/related; boundary=$boundary")
        }
        Unit
    }

    /** آخر نسخة محفوظة، أو null إن لم توجد. */
    suspend fun download(token: String): String? = withContext(Dispatchers.IO) {
        val id = findId(token) ?: return@withContext null
        String(call("GET", "$API/$id?alt=media", token), Charsets.UTF_8)
    }

    private fun findId(token: String): String? {
        val q = URLEncoder.encode("name='$FILE_NAME'", "UTF-8")
        val r = call("GET", "$API?spaces=appDataFolder&q=$q&fields=files(id)&pageSize=1", token)
        val files = JSONObject(String(r)).optJSONArray("files")
        return if (files != null && files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    private fun call(method: String, url: String, token: String, body: ByteArray? = null, type: String? = null, override: String? = null): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("Authorization", "Bearer $token")
            override?.let { c.setRequestProperty("X-HTTP-Method-Override", it) }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type ?: "application/octet-stream")
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val bytes = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) throw DriveException(code, String(bytes))
            return bytes
        } finally {
            c.disconnect()
        }
    }

    /** بصمة SHA-1 لتوقيع هذا التطبيق كما هو مثبّت؛ يجب أن تطابق بصمة عميل OAuth في Google Cloud. */
    fun signingSha1(ctx: Context): String = runCatching {
        val pm = ctx.packageManager
        val sig = if (android.os.Build.VERSION.SDK_INT >= 28)
            pm.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.first()
        else @Suppress("DEPRECATION") pm.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures?.first()
        java.security.MessageDigest.getInstance("SHA-1").digest(sig!!.toByteArray()).joinToString(":") { "%02X".format(it) }
    }.getOrDefault("غير متاح")

    /** معلومات تساعد على تشخيص فشل الربط (تُعرض للمستخدم عند الفشل). */
    fun diagnostics(ctx: Context): String = "للتشخيص (يجب أن يطابقا عميل OAuth):\nالحزمة: ${ctx.packageName}\nSHA-1: ${signingSha1(ctx)}"

    /** رسالة عربية مفهومة لأي خطأ. */
    fun explain(e: Throwable): String = when {
        e is ApiException && (e.statusCode == 10 || e.statusCode == 12500) ->
            "إعداد حساب جوجل غير مكتمل في التطبيق (عميل OAuth أو بصمة SHA-1). راجع تعليمات الإعداد."
        e is ApiException && e.statusCode == 16 -> "لم تكتمل الموافقة على ربط الحساب."
        e is ApiException -> "تعذّر الاتصال بحساب جوجل (رمز ${e.statusCode})."
        e is DriveException && (e.code == 401 || e.code == 403) -> "رُفض الوصول إلى Google Drive. أعد ربط الحساب وتأكد من تفعيل Drive API."
        e is DriveException -> "رفض Google Drive الطلب (رمز ${e.code})."
        e is IOException -> "تعذّر الاتصال. تحقق من الإنترنت ثم أعد المحاولة."
        else -> e.message?.takeIf { it.isNotBlank() } ?: "حدث خطأ غير متوقع."
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
}

/**
 * محتوى النسخة الاحتياطية: الإعدادات والتفضيلات (ومنها ترتيب القوانين والاختصارات)، والملاحظات (مع التذكيرات)،
 * والمفضلة. نصوص القوانين نفسها لا تُنسخ لأنها مضمّنة في التطبيق.
 * الاستعادة دمجٌ آمن: لا يُحذف شيء من بيانات الجهاز، والملاحظة تُستبدل فقط إذا كانت نسخة الحساب أحدث.
 */
object BackupManager {
    const val SCHEMA = 1
    private const val APP = "ma.juris.marja"

    class Summary(val settings: Int, val notes: Int, val favorites: Int)

    suspend fun build(app: JurisApp): String {
        val favs = JSONArray()
        app.userDb.favorites().all().forEach {
            favs.put(JSONObject().put("lawId", it.lawId).put("key", it.numberKey).put("at", it.addedAt))
        }
        val notes = JSONArray()
        NotesStore.snapshot().forEach { notes.put(noteToJson(it)) }
        return JSONObject()
            .put("schema", SCHEMA).put("app", APP)
            .put("settings", app.settings.exportPrefs())
            .put("notes", notes)
            .put("favorites", favs)
            .toString()
    }

    /** بصمة المحتوى: لا نرفع نسخة تلقائية إذا لم تتغير البيانات منذ آخر نسخة. */
    fun fingerprint(json: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(json.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    suspend fun restore(app: JurisApp, json: String): Summary {
        val o = try { JSONObject(json) } catch (e: Exception) { throw IllegalArgumentException("ملف النسخة الاحتياطية تالف.") }
        require(o.optString("app") == APP) { "هذه ليست نسخة احتياطية لهذا التطبيق." }
        require(o.optInt("schema", 0) in 1..SCHEMA) { "النسخة أحدث من إصدار التطبيق الحالي، حدّث التطبيق أولاً." }

        val noteList = o.optJSONArray("notes")?.let { a -> List(a.length()) { noteFromJson(a.getJSONObject(it)) } } ?: emptyList()
        val favList = o.optJSONArray("favorites")?.let { a ->
            List(a.length()) { i -> a.getJSONObject(i).let { FavoriteEntity(it.getString("lawId"), it.getString("key"), it.optLong("at", 0L)) } }
        } ?: emptyList()

        val settingsCount = o.optJSONArray("settings")?.let { app.settings.importPrefs(it) } ?: 0
        val notesCount = NotesStore.merge(noteList)
        favList.forEach { app.userDb.favorites().insert(it) }
        runCatching { ma.juris.work.NoteReminders.rescheduleAll(app) }
        return Summary(settingsCount, notesCount, favList.size)
    }
}
