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

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleParentUnlock(intent)
    }

    /** С окна «Нужен PIN родителя»: после верного PIN снимаем ограничения на 30 минут (R13/R14). */
    private fun handleParentUnlock(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(EXTRA_PARENT_UNLOCK, false) == true) vm.requestParentUnlock()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleParentUnlock(intent)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val screen by vm.screen.collectAsState()
                    when (screen) {
                        Screen.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        Screen.Wizard -> WizardScreen(vm)
                        Screen.Pin -> PinScreen(vm)
                        Screen.Recovery -> RecoveryScreen(vm)
                        Screen.Home -> HomeScreen(vm)
                    }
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
