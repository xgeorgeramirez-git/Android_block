package ru.atlas404.androidblock

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ru.atlas404.androidblock.control.A11y
import ru.atlas404.androidblock.control.ControlService
import ru.atlas404.androidblock.ui.AppViewModel
import ru.atlas404.androidblock.ui.HomeScreen
import ru.atlas404.androidblock.ui.PinScreen
import ru.atlas404.androidblock.ui.RecoveryScreen
import ru.atlas404.androidblock.ui.Screen
import ru.atlas404.androidblock.ui.WizardScreen

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    /** Из плашки за 1 минуту: сразу открыть «Взять из копилки» или «Попросить ещё» (FR-14). */
    private var childAction by androidx.compose.runtime.mutableStateOf(ru.atlas404.androidblock.ui.child.ChildSheet.NONE to -1L)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleParentUnlock(intent)
        handleChildAction(intent)
    }

    private fun handleChildAction(intent: android.content.Intent?) {
        val sheet = when (intent?.getStringExtra(EXTRA_CHILD_ACTION)) {
            ACTION_PIGGY -> ru.atlas404.androidblock.ui.child.ChildSheet.PIGGY
            ACTION_ASK -> ru.atlas404.androidblock.ui.child.ChildSheet.ASK
            else -> return
        }
        childAction = sheet to intent!!.getLongExtra(EXTRA_GROUP, -1L)
        intent.removeExtra(EXTRA_CHILD_ACTION)
        vm.toChild()
    }

    /** С окна «Нужен PIN родителя»: после верного PIN снимаем ограничения на 30 минут (R13/R14). */
    private fun handleParentUnlock(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(EXTRA_PARENT_UNLOCK, false) == true) vm.requestParentUnlock()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleParentUnlock(intent)
        handleChildAction(intent)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val screen by vm.screen.collectAsState()
                    // Синий экран ребёнка — светлые значки строки состояния, остальные экраны светлые — тёмные значки
                    if (screen != Screen.Loading) ru.atlas404.androidblock.ui.parent.StatusBarIcons(dark = screen != Screen.Child)
                    when (screen) {
                        Screen.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        Screen.Wizard -> WizardScreen(vm)
                        Screen.Pin -> PinScreen(vm)
                        Screen.Recovery -> RecoveryScreen(vm)
                        Screen.Home -> HomeScreen(vm)
                        Screen.Child -> {
                            val (sheet, group) = childAction
                            ru.atlas404.androidblock.ui.child.MyTimeScreen(onParent = { vm.toParent() }, initialSheet = sheet, initialGroup = group)
                        }
                    }
                    // «Назад» с ввода PIN — на «Моё время» (ТЗ 8.0: «Назад» работает везде)
                    androidx.activity.compose.BackHandler(enabled = screen == Screen.Pin) { vm.toChild() }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onForeground()
        // Программа на экране — запуск постоянной службы разрешён
        if (A11y.isEnabled(this)) ControlService.start(this)
    }

    companion object {
        const val EXTRA_PARENT_UNLOCK = "parent_unlock"
        const val EXTRA_CHILD_ACTION = "child_action"
        const val EXTRA_GROUP = "group_id"
        const val ACTION_PIGGY = "piggy"
        const val ACTION_ASK = "ask"
    }

    override fun onStop() {
        super.onStop()
        vm.onBackground()
        // FB-14 (Meizu): недавние показывают задачу программы, пока она верхняя, — несмотря на excludeFromRecents.
        // Смахивание карточки = принудительная остановка программы вместе со службой контроля (и спецвозможность
        // снимается). Поэтому, как только с программы ушли, её задача убирается совсем: карточки нет — смахивать нечего.
        // Исключение — свой системный экран (настройки из мастера и т.п.): он в отдельной задаче, «Назад» вернёт сюда.
        // Мастер не трогаем: недопридуманный PIN не должен теряться при выключении экрана (защиты ещё нет)
        if (!isChangingConfigurations && !vm.leavingToExternal && vm.screen.value != Screen.Wizard) {
            ru.atlas404.androidblock.DebugLog.i("программа ушла с экрана — задача убрана из недавних")
            finishAndRemoveTask()
        }
    }
}
