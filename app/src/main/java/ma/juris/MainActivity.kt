package ma.juris

import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import ma.juris.ui.SplashScreen
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.fragment.app.FragmentActivity
import ma.juris.data.SettingsStore
import ma.juris.ui.AppRoot
import ma.juris.ui.LockScreen
import ma.juris.ui.theme.JurisTheme

class MainActivity : FragmentActivity() {
    private val pendingRoute = mutableStateOf<String?>(null)
    private val juris: JurisApp get() = application as JurisApp
    // يبدأ true عند بدء العملية (فتح التطبيق)؛ وتدوير الشاشة لا يعيده لأن splashPending يُصفَّر بعد العرض.
    private val showSplash = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // الترويسة داكنة دائماً، لذا تبقى أيقونات شريط الحالة فاتحة في الوضعين.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        pendingRoute.value = intent?.getStringExtra("route")
        showSplash.value = juris.splashPending
        setContent {
            // null = الإعدادات لم تُقرأ بعد: لا نعرض المحتوى قبل معرفة هل القفل مفعّل.
            val loaded by juris.settings.flow.collectAsState(initial = null)
            val s: SettingsStore.Settings? = loaded
            JurisTheme(themeMode = s?.themeMode ?: 0, accent = s?.accent ?: 3) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        when {
                            s == null -> Unit
                            // الشعار متحركاً (ثانيتان): عند بدء التطبيق، وبعد قفل الهاتف، وبعد الغياب 5 دقائق فأكثر
                            showSplash.value -> SplashScreen(onFinish = {
                                showSplash.value = false
                                juris.splashPending = false
                            })
                            s.appLock && !juris.unlocked -> LockScreen(onUnlocked = { juris.unlocked = true })
                            else -> AppRoot(pendingRoute = pendingRoute.value, onRouteConsumed = { pendingRoute.value = null })
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // بعد 30 ثانية في الخلفية يُقفل التطبيق من جديد (تدوير الشاشة لا يُقفله).
        val last = juris.lastStopAt
        // الشعار المتحرك: بعد غياب 5 دقائق فأكثر، أو إن أُقفل الهاتف (انطفأت الشاشة) منذ آخر استخدام.
        if (last > 0 && (System.currentTimeMillis() - last >= SPLASH_AFTER_MS || juris.screenWasOff)) {
            juris.splashPending = true
            showSplash.value = true
        }
        juris.screenWasOff = false
        if (juris.unlocked && last > 0 && System.currentTimeMillis() - last > LOCK_AFTER_MS) juris.unlocked = false
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) juris.lastStopAt = System.currentTimeMillis()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRoute.value = intent.getStringExtra("route")
    }

    private companion object {
        const val LOCK_AFTER_MS = 30_000L
        const val SPLASH_AFTER_MS = 5 * 60_000L
    }
}
