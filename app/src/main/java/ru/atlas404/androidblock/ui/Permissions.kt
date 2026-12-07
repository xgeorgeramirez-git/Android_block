package ru.atlas404.androidblock.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.R
import ru.atlas404.androidblock.control.A11y
import ru.atlas404.androidblock.domain.AutostartMode
import ru.atlas404.androidblock.domain.AutostartStep

enum class Vendor { XIAOMI, MEIZU, OTHER }

// VendorOverride — src/debug (S10) и src/release (пустышка), B-14

fun vendor(): Vendor {
    VendorOverride.forced?.let { return it }
    val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
    return when {
        listOf("xiaomi", "redmi", "poco").any { it in m } -> Vendor.XIAOMI
        "meizu" in m -> Vendor.MEIZU
        else -> Vendor.OTHER
    }
}

/** Снимок разрешений — перечитывается при каждом возврате в программу. */
data class PermState(
    val a11y: Boolean,
    val admin: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    val autostartAck: Boolean,
    val recentsAck: Boolean,
    /** M2 (R1): «Статистика использования» — без неё время не считается (R-10). */
    val usage: Boolean = true,
)

fun readPermState(context: Context, autostartAck: Boolean, recentsAck: Boolean): PermState {
    val notif = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    return PermState(
        A11y.isEnabled(context), ru.atlas404.androidblock.control.AdminReceiver.isActive(context), notif, battery, autostartAck, recentsAck,
        usage = ru.atlas404.androidblock.control.UsageSource(context).hasAccess(),
    )
}

/**
 * FB-14: системные экраны из программы — отдельной задачей (NEW_TASK + NEW_DOCUMENT), не внутри задачи
 * программы. Иначе в недавних видна задача программы, и смахивание её на Meizu останавливает программу
 * вместе со службой контроля.
 */
fun outsideTask(intent: Intent): Intent = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)

/** Открыть первый экран из списка, который есть на этом телефоне. */
private fun Context.startFirst(vararg intents: Intent) {
    for (i in intents) if (runCatching { startActivity(outsideTask(i)) }.isSuccess) return
}

private fun Context.safeStart(intent: Intent, fallback: Intent? = null) {
    runCatching { startActivity(outsideTask(intent)) }.onFailure { fallback?.let { f -> runCatching { startActivity(outsideTask(f)) } } }
}

/** FB-12: какой шаг «Автозапуск» на этом телефоне (на Meizu Lucky 08 центра безопасности Flyme нет). */
fun autostartMode(context: Context): AutostartMode {
    val v = vendor()
    val flymeSecurity = runCatching { context.packageManager.getPackageInfo("com.meizu.safe", 0) }.isSuccess
    return AutostartStep.mode(xiaomi = v == Vendor.XIAOMI, meizu = v == Vendor.MEIZU, meizuSecurityCenter = flymeSecurity)
}

fun appDetailsIntent(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

/**
 * Список шагов разрешений (FR-1). [onLeave] — вызывается перед уходом в системные настройки,
 * чтобы после возврата не спрашивать PIN снова.
 */
@Composable
fun PermissionsList(onLeave: () -> Unit, onState: (PermState) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<PermState?>(null) }
    val vendor = remember { vendor() }
    val autostart = remember { autostartMode(context) }

    fun refresh() {
        scope.launch {
            val s = readPermState(context, Graph.security.ack("autostart"), Graph.security.ack("recents"))
            state = s
            onState(s)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    LaunchedEffect(Unit) {
        refresh()
        if (vendor == Vendor.MEIZU) ru.atlas404.androidblock.control.VendorScreens.dumpCandidates(context)
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    // FB-9: окно «Администратор устройства» открывается только «с ожиданием ответа» и без NEW_TASK —
    // иначе система закрывает его сразу, и кнопка «ничего не делает»
    val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        ru.atlas404.androidblock.Diagnostics.log(
            ru.atlas404.androidblock.data.EventType.ADMIN,
            "окно администратора закрыто, ответ=${r.resultCode}, включено=${ru.atlas404.androidblock.control.AdminReceiver.isActive(context)}",
        )
        refresh()
    }
    val s = state ?: return

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PermCard(stringResource(R.string.perm_a11y_title), stringResource(R.string.perm_a11y_body), s.a11y) {
            Button(onClick = { onLeave(); context.safeStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text(stringResource(R.string.perm_open))
            }
            OutlinedButton(onClick = { onLeave(); context.safeStart(appDetailsIntent(context)) }) {
                Text(stringResource(R.string.perm_a11y_details))
            }
        }
        PermCard(
            "Статистика использования",
            "Нужна, чтобы считать минуты в играх и соцсетях. Кнопка открывает страницу «Родительского контроля» — включите переключатель. " +
                "Если открылся общий список и программы в нём нет (так бывает на Meizu), это разрешение можно выдать с компьютера — так же, как права с компьютера.",
            s.usage,
        ) {
            Button(onClick = {
                onLeave()
                // FB2-2 (Meizu 07.12): в общем списке «Доступ к данным об использовании» программы нет —
                // сначала страница именно нашей программы, затем общий список, затем «О приложении»
                context.startFirst(
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}")),
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                    appDetailsIntent(context),
                )
            }) { Text(stringResource(R.string.perm_open)) }
        }
        PermCard(stringResource(R.string.perm_admin_title), stringResource(R.string.perm_admin_body), s.admin) {
            Button(onClick = {
                onLeave()
                runCatching { adminLauncher.launch(ru.atlas404.androidblock.control.AdminReceiver.requestIntent(context)) }
                    .onFailure {
                        ru.atlas404.androidblock.Diagnostics.log(ru.atlas404.androidblock.data.EventType.ADMIN, "окно администратора не открылось: $it")
                        // запасной путь — список администраторов в настройках телефона
                        context.safeStart(
                            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.DeviceAdminSettings")),
                            Intent(Settings.ACTION_SECURITY_SETTINGS),
                        )
                    }
            }) { Text(stringResource(R.string.perm_allow)) }
        }
        PermCard(stringResource(R.string.perm_notif_title), stringResource(R.string.perm_notif_body), s.notifications) {
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text(stringResource(R.string.perm_allow)) }
        }
        PermCard(stringResource(R.string.perm_battery_title), stringResource(R.string.perm_battery_body), s.battery) {
            Button(onClick = {
                onLeave()
                context.safeStart(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                    appDetailsIntent(context),
                )
            }) { Text(stringResource(R.string.perm_open)) }
        }
        if (autostart == AutostartMode.NONE_BACKGROUND_ONLY) {
            // FB-12: на Meizu Lucky 08 автозапуска нет («Автозапуск» в «О приложении» — это ссылки по умолчанию);
            // контроль поднимается после перезагрузки сам, если фон не ограничен
            PermCard(
                stringResource(R.string.perm_autostart_title),
                stringResource(R.string.perm_autostart_body_meizu_none),
                AutostartStep.done(autostart, s.battery, s.autostartAck),
                okText = stringResource(R.string.perm_autostart_none_ok),
            ) {
                Button(onClick = { onLeave(); context.safeStart(appDetailsIntent(context)) }) {
                    Text(stringResource(R.string.perm_autostart_open_background))
                }
            }
        } else if (autostart != AutostartMode.NO_STEP) {
            val body = if (vendor == Vendor.XIAOMI) R.string.perm_autostart_body_xiaomi else R.string.perm_autostart_body_other
            PermCard(stringResource(R.string.perm_autostart_title), stringResource(body), s.autostartAck) {
                Button(onClick = {
                    onLeave()
                    if (vendor == Vendor.XIAOMI) {
                        context.safeStart(
                            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
                            appDetailsIntent(context),
                        )
                    } else {
                        // FB-12: на Meizu «Сведения о приложении» автозапуска не содержат — пробуем экраны Flyme
                        val vs = ru.atlas404.androidblock.control.VendorScreens
                        if (!vs.openFirst(context, vs.meizuAutostartIntents(context), "Автозапуск Meizu")) {
                            context.safeStart(appDetailsIntent(context))
                        }
                    }
                }) { Text(stringResource(R.string.perm_open)) }
                OutlinedButton(onClick = { scope.launch { Graph.security.setAck("autostart"); refresh() } }) {
                    Text(stringResource(R.string.perm_i_did))
                }
            }
        }
        // FB-1/FB-13: карточки программы в недавних нет — шаг «Закрепить в недавних» не нужен
    }
}

@Composable
private fun PermCard(
    title: String,
    body: String,
    ok: Boolean,
    optional: Boolean = false,
    okText: String? = null,
    actions: @Composable () -> Unit,
) {
    val neutral = Color(0xFF6B6B73)
    val badColor = if (optional) neutral else Color(0xFFB3261E)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when {
                        ok -> Icons.Filled.CheckCircle
                        optional -> Icons.Filled.Info
                        else -> Icons.Filled.Warning
                    },
                    contentDescription = null,
                    tint = if (ok) Color(0xFF2E7D32) else badColor,
                )
                Column(Modifier.padding(start = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (ok && okText != null) {
                            okText
                        } else {
                            stringResource(
                                when {
                                    ok -> R.string.perm_ok
                                    optional -> R.string.perm_optional
                                    else -> R.string.perm_missing
                                },
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) Color(0xFF2E7D32) else badColor,
                    )
                }
            }
            if (!ok) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
            }
        }
    }
}
