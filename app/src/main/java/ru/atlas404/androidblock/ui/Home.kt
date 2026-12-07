package ru.atlas404.androidblock.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.atlas404.androidblock.BuildConfigInfo
import ru.atlas404.androidblock.R
import ru.atlas404.androidblock.control.A11y
import ru.atlas404.androidblock.control.LaunchableApp
import ru.atlas404.androidblock.data.AppStatus
import ru.atlas404.androidblock.data.PinResult

@Composable
fun HomeScreen(vm: AppViewModel) = ru.atlas404.androidblock.ui.parent.AdultTheme { HomeContent(vm) }

@Composable
private fun HomeContent(vm: AppViewModel) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var fixing by remember { mutableStateOf(false) }
    var journal by remember { mutableStateOf(false) }
    var controlOn by remember { mutableStateOf(true) }
    var adminOn by remember { mutableStateOf(true) }
    val snackbar = remember { SnackbarHostState() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        controlOn = A11y.isEnabled(context)
        adminOn = ru.atlas404.androidblock.control.AdminReceiver.isActive(context)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            // M2 (ТЗ 8.0, решение Д): «Приложения», «Группы», «Правила», «Настройки»; «Отчёт» — в M3
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0; fixing = false; journal = false },
                    icon = { Icon(Icons.Filled.List, null) }, label = { Text(stringResource(R.string.tab_apps)) })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1; fixing = false; journal = false },
                    icon = { Icon(Icons.Filled.Star, null) }, label = { Text("Группы") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2; fixing = false; journal = false },
                    icon = { Icon(Icons.Filled.DateRange, null) }, label = { Text("Правила") })
                NavigationBarItem(selected = tab == 3, onClick = { tab = 3; fixing = false; journal = false },
                    icon = { Icon(Icons.Filled.Settings, null) }, label = { Text(stringResource(R.string.tab_settings)) })
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            ParentModeBanner(vm)
            if ((!controlOn || !adminOn) && !fixing) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFFB3261E)).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(if (!controlOn) R.string.control_off_banner else R.string.admin_off_banner),
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { fixing = true }) { Text(stringResource(R.string.control_off_fix), color = Color.White) }
                }
            }
            when {
                journal -> JournalScreen(onBack = { journal = false }, onLeave = vm::expectReturnFromExternal)
                fixing -> Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Title(stringResource(R.string.wizard_perm_title))
                    PermissionsList(onLeave = vm::expectReturnFromSettings, onState = { controlOn = it.a11y; adminOn = it.admin })
                    Button(onClick = { fixing = false }) { Text(stringResource(R.string.wizard_done)) }
                }
                tab == 0 -> AppsTab(vm, snackbar)
                tab == 1 -> ru.atlas404.androidblock.ui.parent.GroupsTab()
                tab == 2 -> ru.atlas404.androidblock.ui.parent.RulesTab()
                else -> SettingsTab(vm, onPermissions = { fixing = true }, onJournal = { journal = true })
            }
        }
    }
}

@Composable
private fun AppsTab(vm: AppViewModel, snackbar: SnackbarHostState) {
    val apps by vm.apps.collectAsState()
    val protectedApps by vm.protectedApps.collectAsState()
    val rules by vm.rules.collectAsState(initial = emptyMap())
    val engine by ru.atlas404.androidblock.control.ControlEngine.state.collectAsState()
    var newApps by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(rules) { newApps = ru.atlas404.androidblock.control.AutoGroups.newApps() }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val savedText = stringResource(R.string.apps_saved)
    // Список перечитывается при каждом возврате: ребёнок мог поставить новое приложение (ревью M1, N2)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.loadApps(force = true)
        vm.assignMissingApps()
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            label = { Text(stringResource(R.string.apps_search)) },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.apps_loading)) }
            return@Column
        }
        val shown = list.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
        if (shown.isEmpty()) {
            Text(stringResource(R.string.apps_empty), modifier = Modifier.padding(16.dp))
            return@Column
        }
        LazyColumn {
            items(shown, key = { it.packageName }) { app ->
                val rule = rules[app.packageName]
                AppRow(
                    app = app,
                    status = statusOf(rule, engine.groups),
                    isNew = app.packageName in newApps,
                    // FB2-7: и рабочие приложения — в группы (время считается по окну на экране)
                    groups = engine.groups.map { it.today.group },
                    isProtected = app.packageName in protectedApps,
                    onPick = { choice ->
                        vm.setAppStatus(app, choice)
                        scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(savedText) }
                    },
                )
                HorizontalDivider()
            }
        }
    }
}

/** Выбор статуса (FR-2): Свободно / группа / Запрещено. */
sealed interface AppChoice {
    data object Free : AppChoice
    data object Blocked : AppChoice
    data class Group(val id: Long) : AppChoice
}

private fun statusOf(rule: ru.atlas404.androidblock.data.AppRule?, groups: List<ru.atlas404.androidblock.control.GroupNow>): Pair<AppChoice, String> = when {
    rule?.status == AppStatus.BLOCKED -> AppChoice.Blocked to "Запрещено"
    rule?.status == AppStatus.GROUP && rule.groupId != null ->
        AppChoice.Group(rule.groupId) to (groups.firstOrNull { it.today.group.id == rule.groupId }?.today?.group?.name ?: "Свободно")
    else -> AppChoice.Free to "Свободно"
}

@Composable
private fun AppRow(
    app: LaunchableApp,
    status: Pair<AppChoice, String>,
    isNew: Boolean,
    groups: List<ru.atlas404.androidblock.domain.GroupDef>,
    isProtected: Boolean,
    onPick: (AppChoice) -> Unit,
) {
    val context = LocalContext.current
    var icon by remember(app.packageName) { mutableStateOf(iconCache.get(app.packageName)) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(app.packageName) { icon = loadIcon(context, app.packageName) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) } ?: Spacer(Modifier.size(40.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.label, style = MaterialTheme.typography.bodyLarge)
                if (isNew) {
                    Text(
                        "новое",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF8A5A00),
                        modifier = Modifier.padding(start = 8.dp).background(Color(0xFFFFE7AD), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            when (app.place) {
                ru.atlas404.androidblock.domain.AppPlace.WORK ->
                    Text(stringResource(R.string.apps_place_work), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                ru.atlas404.androidblock.domain.AppPlace.BOTH ->
                    Text(stringResource(R.string.apps_place_both), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                ru.atlas404.androidblock.domain.AppPlace.PERSONAL -> Unit
            }
        }
        if (isProtected) {
            Text(stringResource(R.string.apps_protected), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        } else {
            Box {
                OutlinedButton(onClick = { menu = true }) {
                    val c = when (val ch = status.first) {
                        AppChoice.Blocked -> Color(0xFFC81E1E)
                        AppChoice.Free -> Color(0xFFB7C0D3)
                        is AppChoice.Group -> groups.firstOrNull { it.id == ch.id }?.let { ru.atlas404.androidblock.ui.parent.groupColor(it.kind) } ?: Color(0xFFB7C0D3)
                    }
                    Box(Modifier.size(10.dp).background(c, androidx.compose.foundation.shape.CircleShape))
                    Text(" ${status.second} ▾")
                }
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Свободно") }, onClick = { menu = false; onPick(AppChoice.Free) })
                    groups.forEach { g ->
                        androidx.compose.material3.DropdownMenuItem(text = { Text(g.name) }, onClick = { menu = false; onPick(AppChoice.Group(g.id)) })
                    }
                    androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.apps_blocked)) }, onClick = { menu = false; onPick(AppChoice.Blocked) })
                }
            }
        }
    }
}

/** NFR-8: иконки не грузятся заново при прокрутке. */
private val iconCache = android.util.LruCache<String, ImageBitmap>(200)

private suspend fun loadIcon(context: Context, pkg: String): ImageBitmap? {
    iconCache.get(pkg)?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching { ru.atlas404.androidblock.control.SystemPackages.icon(context, pkg)?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
    }?.also { iconCache.put(pkg, it) }
}

/** R14: «Ограничения сняты до ЧЧ:ММ» + «Вернуть ограничения». */
@Composable
private fun ParentModeBanner(vm: AppViewModel) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1_000); tick++ } }
    val remaining = remember(tick) { ru.atlas404.androidblock.control.ParentModeRepo.remainingMs(context) }
    if (remaining <= 0) return
    val until = remember(tick) {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(System.currentTimeMillis() + remaining))
    }
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFE65100)).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.parent_mode_banner, until), color = Color.White, modifier = Modifier.weight(1f))
        TextButton(onClick = { vm.stopParentMode(); tick++ }) { Text(stringResource(R.string.parent_mode_stop), color = Color.White) }
    }
}

/** FB-2: видно, работает ли контроль прямо сейчас (обновляется раз в секунду). */
@Composable
private fun ControlStatus() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1_000); tick++ } }
    val fmt = remember { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()) }
    val enabled = remember(tick) { A11y.isEnabled(context) }
    val svc = ru.atlas404.androidblock.control.BlockAccessibilityService
    val lines = buildList {
        add(
            when {
                !enabled -> stringResource(R.string.status_a11y_off)
                !svc.connected -> stringResource(R.string.status_a11y_not_running)
                else -> stringResource(R.string.status_a11y_ok, fmt.format(java.util.Date(svc.connectedAt)))
            },
        )
        if (svc.connected && svc.lastPollAt > 0) add(stringResource(R.string.status_last_check, fmt.format(java.util.Date(svc.lastPollAt))))
        add(stringResource(if (ru.atlas404.androidblock.control.ControlService.running) R.string.status_fgs_ok else R.string.status_fgs_off))
        add(stringResource(if (remember(tick) { ru.atlas404.androidblock.control.AdminReceiver.isActive(context) }) R.string.status_admin_ok else R.string.status_admin_off))
        add(stringResource(if (remember(tick) { ru.atlas404.androidblock.control.A11yHealer.hasRights(context) }) R.string.status_rights_ok else R.string.status_rights_off))
        // M2 (R-10): без «Статистики использования» время не считается
        add(
            if (remember(tick) { ru.atlas404.androidblock.control.UsageSource(context).hasAccess() }) "✓ Учёт времени работает"
            else "✗ Учёт времени выключен — нужно разрешение «Статистика использования» (кнопка «Проверить разрешения»)",
        )
    }
    val good = enabled && svc.connected
    Column(
        Modifier.fillMaxWidth().background(if (good) Color(0xFFE8F5E9) else Color(0xFFFDECEA)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.status_title), style = MaterialTheme.typography.titleSmall)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun SettingsTab(vm: AppViewModel, onPermissions: () -> Unit, onJournal: () -> Unit) {
    val context = LocalContext.current
    var changing by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val wrongFmt = stringResource(R.string.pin_wrong)
    val lockedFmt = stringResource(R.string.pin_locked)
    val res = context.resources
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (changing) {
            NewPinForm(
                title = stringResource(R.string.settings_change_pin),
                withOld = true,
                onCancel = { changing = false },
                onSave = { null },
                onSaveWithOld = { old, new ->
                    when (val r = vm.changePin(old, new)) {
                        PinResult.Ok -> { changing = false; done = true; null }
                        is PinResult.Wrong -> wrongFmt.format(r.attemptsLeft)
                        is PinResult.Locked -> lockedFmt.format(
                            res.getQuantityString(R.plurals.minutes, ((r.remainingMs + 59_999) / 60_000).toInt(), ((r.remainingMs + 59_999) / 60_000).toInt()),
                        )
                    }
                },
            )
        } else {
            ControlStatus()
            ru.atlas404.androidblock.ui.parent.ChildSettingsCard()
            if (done) Text(stringResource(R.string.settings_pin_changed), color = Color(0xFF2E7D32))
            OutlinedButton(onClick = { changing = true; done = false }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_change_pin))
            }
            Button(onClick = { vm.startParentMode() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.parent_mode_start))
            }
            OutlinedButton(onClick = onPermissions, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_permissions))
            }
            OutlinedButton(onClick = onJournal, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.journal_title))
            }
            OutlinedButton(onClick = { vm.lock() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_lock))
            }
            Text(stringResource(R.string.settings_version, BuildConfigInfo.versionName(context)), color = Color.Gray)
        }
    }
}
