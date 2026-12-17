package ma.juris.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ma.juris.data.Premium

private fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** شاشة «ترقية إلى Premium»: الميزات، زر الشراء (مرة واحدة)، وزر استعادة المشتريات. */
@Composable
fun PremiumScreen(nav: NavHostController) {
    val premium by Premium.isPremium.collectAsState()
    val ui by Premium.ui.collectAsState()
    val ctx = LocalContext.current

    LaunchedEffect(Unit) { Premium.refresh() }
    DisposableEffect(Unit) { onDispose { Premium.clearMessage() } }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Premium", onBack = { nav.popBackStack() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsGroup("Premium — شراء لمرة واحدة", Icons.Filled.Star) {
                Text(
                    if (premium) "Premium مفعّل على حسابك في Google Play. شكراً لدعمك!"
                    else "اشترِ مرة واحدة وافتح الميزات التالية مدى الحياة:",
                    style = MaterialTheme.typography.bodyMedium,
                )
                listOf(
                    "اختيار نوع الخط (5 خطوط عربية)",
                    "ملاحظاتي القانونية",
                    "مقارنة نصين قانونيين",
                    "اختصارات القوانين في الرئيسية",
                ).forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(f, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (!premium) {
                    Button(
                        onClick = { ctx.findActivity()?.let { Premium.purchase(it) } },
                        enabled = !ui.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (ui.price != null) "ترقية إلى Premium — ${ui.price}" else "ترقية إلى Premium") }
                }
                OutlinedButton(
                    onClick = { Premium.restore() },
                    enabled = !ui.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("استعادة المشتريات") }
                ui.message?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    "الشراء مرتبط بحساب Google Play على هاتفك. بعد حذف التطبيق وإعادة تثبيته بالحساب نفسه اضغط «استعادة المشتريات» لتعود الميزات.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
