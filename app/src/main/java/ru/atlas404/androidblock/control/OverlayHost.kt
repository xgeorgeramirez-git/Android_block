package ru.atlas404.androidblock.control

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Compose в окне спецвозможности (TYPE_ACCESSIBILITY_OVERLAY): окну нужен «хозяин» жизненного цикла,
 * сохранения состояния и ViewModel — у службы их нет, поэтому свой. Один хозяин на время жизни службы.
 */
class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val viewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    init {
        saved.performAttach()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }

    /** ComposeView, готовый к добавлению в WindowManager. */
    fun composeView(context: android.content.Context, content: @Composable () -> Unit): ComposeView =
        ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@OverlayOwner)
            setViewTreeSavedStateRegistryOwner(this@OverlayOwner)
            setViewTreeViewModelStoreOwner(this@OverlayOwner)
            // Окно снимают с экрана — Compose останавливает его отрисовку; при следующем показе экран собирается
            // заново. Сохранять композицию нельзя: она «замерзает» в последнем кадре (CI 07.12: «Закрываю…» навсегда)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent(content)
        }
}
