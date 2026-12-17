package ma.juris.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.common.api.ApiException
import java.io.IOException
import java.util.concurrent.TimeUnit
import ma.juris.JurisApp
import ma.juris.MainActivity
import ma.juris.R
import ma.juris.data.BackupManager
import ma.juris.data.DriveBackup
import ma.juris.data.DriveException
import ma.juris.data.Note
import ma.juris.data.NotesStore

/**
 * تذكير اختياري لمراجعة ملاحظة: منبّه غير دقيق (لا يحتاج إذن المنبّهات الدقيقة) يُطلق إشعاراً واحداً.
 * لا يعمل شيء منه إلا إذا فعّل المستخدم تذكيراً على ملاحظة بعينها.
 */
object NoteReminders {
    private const val CHANNEL = "note_review"

    private fun pending(ctx: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        ctx, id.hashCode(),
        Intent(ctx, NoteReminderReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(ctx: Context, n: Note) {
        if (n.reminderAt <= 0L) { cancel(ctx, n.id); return }
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = maxOf(n.reminderAt, System.currentTimeMillis() + 5_000L)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx, n.id)) }
    }

    fun cancel(ctx: Context, id: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(pending(ctx, id)) }
    }

    /** بعد إعادة تشغيل الهاتف أو تحديث التطبيق أو فتحه: تُعاد جدولة كل التذكيرات القائمة. */
    fun rescheduleAll(ctx: Context) {
        NotesStore.load(ctx)
        NotesStore.notes.value.filter { it.reminderAt > 0L }.forEach { schedule(ctx, it) }
    }

    fun notify(ctx: Context, n: Note) {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("تذكير مراجعة الملاحظات").build()
        )
        val open = PendingIntent.getActivity(
            ctx, n.id.hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra("route", "notes")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = n.title.ifEmpty { n.body }.take(120)
        val notification = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_note_notify)
            .setContentTitle("حان وقت مراجعة ملاحظتك")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(n.id.hashCode(), notification) } catch (_: SecurityException) { }
    }
}

class NoteReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", 0L)
        NotesStore.load(context)
        val n = NotesStore.notes.value.firstOrNull { it.id == id } ?: return
        if (n.reminderAt <= 0L) return
        NoteReminders.notify(context, n)
        // تذكير لمرة واحدة: يُصفَّر بعد إطلاقه دون المساس بتاريخ تعديل الملاحظة.
        NotesStore.save(n.copy(reminderAt = 0L))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NoteReminders.rescheduleAll(context)
    }
}

/** جدولة النسخ الاحتياطي التلقائي: مرة كل 24 ساعة، عند توفر الإنترنت وبطارية غير منخفضة. */
object AutoBackup {
    private const val NAME = "auto-backup"

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx.applicationContext).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(NAME)
    }
}

class AutoBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as JurisApp
        val s = app.settings.current()
        if (!s.autoBackup || s.googleEmail.isEmpty()) return Result.success()
        return try {
            val json = BackupManager.build(app)
            val hash = BackupManager.fingerprint(json)
            if (hash == s.lastBackupHash) return Result.success() // لا تغيير منذ آخر نسخة
            val ar = DriveBackup.authorize(applicationContext)
            if (ar.hasResolution()) {
                // الإذن يحتاج موافقة المستخدم (انتهى أو أُلغي): لا نستطيع طلبها من الخلفية
                app.settings.setAutoBackupError("توقف النسخ التلقائي: أعد ربط حساب جوجل من هذه الشاشة.")
                return Result.success()
            }
            val token = ar.accessToken ?: return Result.retry()
            DriveBackup.upload(token, json)
            app.settings.setLastBackup(System.currentTimeMillis())
            app.settings.setBackupHash(hash)
            app.settings.setAutoBackupError("")
            Result.success()
        } catch (e: DriveException) {
            if (e.code == 401 || e.code == 403) {
                app.settings.setAutoBackupError(DriveBackup.explain(e)); Result.success()
            } else Result.retry()
        } catch (e: IOException) {
            Result.retry()
        } catch (e: ApiException) {
            // 7 = خطأ شبكة، 8 = خطأ داخلي مؤقت: نعيد المحاولة؛ غير ذلك نعرض السبب للمستخدم
            if (e.statusCode == 7 || e.statusCode == 8) Result.retry()
            else { app.settings.setAutoBackupError(DriveBackup.explain(e)); Result.success() }
        }
    }
}
