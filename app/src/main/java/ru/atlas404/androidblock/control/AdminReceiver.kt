package ru.atlas404.androidblock.control

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import ru.atlas404.androidblock.Diagnostics
import ru.atlas404.androidblock.R
import ru.atlas404.androidblock.data.EventType

/**
 * FB-8: пока программа — администратор устройства, телефон не даёт её удалить (в т.ч. с рабочего стола HyperOS).
 * Снять права можно только в Настройках, а они закрыты PIN-ом (R13).
 */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        Diagnostics.log(EventType.ADMIN, "защита от удаления включена")
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)

    override fun onDisabled(context: Context, intent: Intent) {
        Diagnostics.log(EventType.ADMIN, "защита от удаления СНЯТА")
    }

    companion object {
        fun component(context: Context) = ComponentName(context, AdminReceiver::class.java)

        fun isActive(context: Context): Boolean =
            context.getSystemService(DevicePolicyManager::class.java).isAdminActive(component(context))

        fun requestIntent(context: Context): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(context))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.admin_explanation))
    }
}
