package ma.juris.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import ma.juris.ui.theme.WidgetPalette
import java.io.File

/**
 * يرسم بطاقة صورة أنيقة للمادة (ترويسة بلون اللوحة، النص، وتذييل باسم التطبيق) لمشاركتها مثلاً على واتساب.
 * الرسم بـ Canvas فلا يحتاج مكتبات؛ النص الطويل يُقتطع بنقاط ويُحال إلى التطبيق.
 */
object ArticleImage {
    private const val W = 1080
    private const val PAD = 64
    private const val MAX_LINES = 46

    /** يعيد Uri قابلاً للمشاركة (FileProvider) لملف PNG محفوظ في ذاكرة التخزين المؤقت. */
    fun render(
        ctx: Context, title: String, lawTitle: String, body: String, source: String,
        pal: WidgetPalette,
    ): android.net.Uri {
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.onSurface; textSize = 44f; typeface = Typeface.DEFAULT }
        val textW = W - 2 * PAD - 2 * 40
        fun layout(t: CharSequence, p: TextPaint, w: Int) =
            StaticLayout.Builder.obtain(t, 0, t.length, p, w)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(TextDirectionHeuristics.RTL)
                .setLineSpacing(0f, 1.55f).setIncludePad(false).build()

        var text = body.trim().replace(Regex("[ \\t]+\\n"), "\n")
        var bl = layout(text, bodyPaint, textW)
        var truncated = false
        if (bl.lineCount > MAX_LINES) {
            text = text.substring(0, bl.getLineEnd(MAX_LINES - 1)).trimEnd() + " …"
            bl = layout(text, bodyPaint, textW)
            truncated = true
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 72f; typeface = Typeface.DEFAULT_BOLD }
        val lawPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 38f }
        val tl = layout(TextUtils.ellipsize(title, titlePaint, (W - 2 * PAD).toFloat(), TextUtils.TruncateAt.END), titlePaint, W - 2 * PAD)
        val ll = layout(TextUtils.ellipsize(lawTitle, lawPaint, (W - 2 * PAD).toFloat(), TextUtils.TruncateAt.END), lawPaint, W - 2 * PAD)

        val srcPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.onVariant; textSize = 32f }
        val sl = if (source.isNotBlank()) layout("المصدر: $source", srcPaint, W - 2 * PAD) else null
        val footPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 40f; typeface = Typeface.DEFAULT_BOLD }
        val footSub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 30f }

        val headerH = PAD + tl.height + 14 + ll.height + PAD
        val cardH = 40 + bl.height + 40 + (if (truncated) 70 else 0)
        val srcH = if (sl != null) sl.height + 28 else 0
        val footerH = 150
        val H = headerH + 36 + cardH + 28 + srcH + 28 + footerH

        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(pal.background)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // ترويسة متدرجة بزوايا سفلية مستديرة
        p.shader = LinearGradient(0f, 0f, 0f, headerH.toFloat(), pal.heroTop, pal.hero, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(0f, -80f, W.toFloat(), headerH.toFloat()), 64f, 64f, p)
        p.shader = null
        c.save(); c.translate(PAD.toFloat(), PAD.toFloat()); tl.draw(c); c.restore()
        c.save(); c.translate(PAD.toFloat(), (PAD + tl.height + 14).toFloat()); ll.draw(c); c.restore()

        // بطاقة النص
        val top = (headerH + 36).toFloat()
        p.color = pal.surface
        c.drawRoundRect(RectF(PAD / 2f, top, W - PAD / 2f, top + cardH), 48f, 48f, p)
        p.color = pal.accent
        c.drawRoundRect(RectF(W - PAD / 2f - 10f, top + 40f, W - PAD / 2f, top + 40f + 120f), 5f, 5f, p)
        c.save(); c.translate((PAD + 40).toFloat(), top + 40f); bl.draw(c); c.restore()
        if (truncated) {
            val more = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.primary; textSize = 34f; typeface = Typeface.DEFAULT_BOLD }
            val ml = layout("النص كاملاً في تطبيق الميسر", more, textW)
            c.save(); c.translate((PAD + 40).toFloat(), top + 40f + bl.height + 16f); ml.draw(c); c.restore()
        }
        if (sl != null) { c.save(); c.translate(PAD.toFloat(), top + cardH + 28f); sl.draw(c); c.restore() }

        // تذييل باسم التطبيق
        val fTop = (H - footerH).toFloat()
        p.shader = LinearGradient(0f, fTop, W.toFloat(), fTop, pal.hero, pal.heroTop, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(PAD / 2f, fTop, W - PAD / 2f, H - 28f), 40f, 40f, p)
        p.shader = null
        val f1 = layout("الميسر", footPaint, W - 2 * PAD - 40)
        val f2 = layout("النصوص القانونية المغربية دون إنترنت", footSub, W - 2 * PAD - 40)
        c.save(); c.translate((PAD + 20).toFloat(), fTop + 22f); f1.draw(c); c.restore()
        c.save(); c.translate((PAD + 20).toFloat(), fTop + 22f + f1.height + 6f); f2.draw(c); c.restore()

        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "article_${System.currentTimeMillis()}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    }
}
