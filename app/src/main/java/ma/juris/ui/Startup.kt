package ma.juris.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ma.juris.R
import ma.juris.ui.theme.brand

/**
 * شاشة الافتتاح المتحركة (عند بدء التطبيق، وبعد قفل الهاتف، وبعد غياب 5 دقائق): تدوم ثانيتين بالضبط.
 * ميزان العدالة يظهر ويكبر، ثم تتأرجح ذراعه تأرجحاً متناقصاً حتى يستقر أفقياً، وتنتشر حلقة ذهبية من حوله، ثم يظهر الاسم.
 * اللمس يتخطاها.
 */
private const val SPLASH_MS = 2_000L

@Composable
fun SplashScreen(onFinish: () -> Unit) {
    val b = MaterialTheme.brand
    val appear = remember { Animatable(0f) }
    val tilt = remember { Animatable(-16f) }
    val text = remember { Animatable(0f) }
    val ripple = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // المدة ثابتة: ثانيتان بالضبط. إن انتهت الحركات قبلها ننتظر، وإن تأخرت نقطعها عند الثانيتين ثم ندخل التطبيق.
        withTimeoutOrNull(SPLASH_MS) {
            coroutineScope {
                launch { appear.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
                // تأرجح الذراع: يميل يساراً ثم يميناً بسعة تتناقص حتى يستقر أفقياً عند ~1.7 ثانية
                launch {
                    tilt.animateTo(
                        0f,
                        keyframes {
                            durationMillis = 1_700
                            -18f at 0 using FastOutSlowInEasing
                            14f at 420 using FastOutSlowInEasing
                            -8f at 800 using FastOutSlowInEasing
                            4f at 1_150 using FastOutSlowInEasing
                            -1.5f at 1_450 using FastOutSlowInEasing
                            0f at 1_700
                        },
                    )
                }
                launch { delay(900); ripple.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
                launch { delay(600); text.animateTo(1f, tween(450)) }
            }
            delay(SPLASH_MS)
        }
        onFinish()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(b.heroTop, b.heroBottom)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onFinish() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Canvas(
                Modifier
                    .size(180.dp)
                    .graphicsLayer {
                        alpha = appear.value
                        val s = 0.6f + 0.4f * appear.value
                        scaleX = s; scaleY = s
                    },
            ) {
                val k = size.width / 108f
                val white = Color.White
                val gold = b.accent
                // حلقة ذهبية تنتشر وتتلاشى حول الميزان بعد أن يهدأ تأرجحه
                if (ripple.value > 0f && ripple.value < 1f) {
                    drawCircle(
                        gold.copy(alpha = 0.55f * (1f - ripple.value)),
                        radius = size.width * (0.30f + 0.22f * ripple.value),
                        center = center,
                        style = Stroke(width = 2.5f * k),
                    )
                }
                fun o(x: Float, y: Float) = Offset(x * k, y * k)
                // القاعدة والعمود
                drawRoundRect(white, o(43f, 76.5f), Size(22f * k, 3f * k), CornerRadius(1.5f * k))
                drawRoundRect(white, o(52.5f, 36f), Size(3f * k, 40f * k), CornerRadius(1f * k))
                // الذراع تدور حول رأس العمود
                val pivotX = 54f; val pivotY = 41f
                val a = Math.toRadians(tilt.value.toDouble())
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                fun rot(x: Float, y: Float): Pair<Float, Float> {
                    val dx = x - pivotX; val dy = y - pivotY
                    return (pivotX + dx * ca - dy * sa) to (pivotY + dx * sa + dy * ca)
                }
                val l = rot(32f, 41f); val r = rot(76f, 41f)
                drawLine(white, o(l.first, l.second), o(r.first, r.second), strokeWidth = 3f * k, cap = StrokeCap.Round)
                // الكفّتان تتدليان من طرفي الذراع وتبقيان أفقيتين
                for ((ax, ay) in listOf(35f to 42f, 73f to 42f)) {
                    val (px, py) = rot(ax, ay)
                    val top = py + 16f
                    drawLine(white, o(px, py), o(px - 8.5f, top), strokeWidth = 1.6f * k, cap = StrokeCap.Round)
                    drawLine(white, o(px, py), o(px + 8.5f, top), strokeWidth = 1.6f * k, cap = StrokeCap.Round)
                    val pan = Path().apply {
                        moveTo((px - 10f) * k, top * k)
                        lineTo((px + 10f) * k, top * k)
                        arcTo(androidx.compose.ui.geometry.Rect(o(px - 10f, top - 10f), Size(20f * k, 20f * k)), 0f, 180f, false)
                        close()
                    }
                    drawPath(pan, gold)
                }
                // الرأس
                drawCircle(gold, 3.5f * k, o(54f, 33.5f))
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "الميسر", color = b.onHero, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.alpha(text.value),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.app_tagline), color = b.onHero.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alpha(text.value),
            )
        }
    }
}

/** قفل التطبيق بالبصمة/الوجه أو برمز/نمط الهاتف (نفس قفل الشاشة في النظام). لا يُخزَّن أي رمز داخل التطبيق. */
object AppLock {
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    /** هل للهاتف قفل شاشة أو بصمة مضبوطة؟ */
    fun available(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(
        activity: FragmentActivity,
        title: String,
        onSuccess: () -> Unit,
        onFail: (String) -> Unit = {},
    ) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail(errString.toString())
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("أكّد هويتك لفتح التطبيق")
            .setAllowedAuthenticators(AUTH)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(info)
    }
}

fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

/** شاشة القفل: تطلب التحقق تلقائياً، ويمكن إعادة المحاولة بالزر. */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    fun ask() {
        val a = ctx.findFragmentActivity() ?: return
        AppLock.prompt(a, "الميسر", onSuccess = onUnlocked)
    }
    LaunchedEffect(Unit) { ask() }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        IconBadge(Icons.Filled.Lock, size = 72)
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text("التطبيق مقفل. أكّد هويتك لمتابعة القراءة.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { ask() }) { Text("فتح القفل") }
    }
}
