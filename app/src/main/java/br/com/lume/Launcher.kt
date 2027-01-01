package br.com.lume

import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Process
import android.provider.Settings
import android.widget.ImageView

fun MainActivity.isHomeApp(): Boolean = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

fun MainActivity.openAndroidSettings() {
    if (!openSystem(Intent(Settings.ACTION_SETTINGS))) toast("Configurações indisponíveis.")
}

private fun MainActivity.openSystem(intent: Intent) = runCatching { startActivity(intent) }.isSuccess

fun MainActivity.chooseHome() {
    if (openSystem(Intent(Settings.ACTION_HOME_SETTINGS))) return
    val role = getSystemService(RoleManager::class.java)
    @Suppress("DEPRECATION")
    if (!isHomeApp() && role.isRoleAvailable(RoleManager.ROLE_HOME) &&
        runCatching { startActivityForResult(role.createRequestRoleIntent(RoleManager.ROLE_HOME), 11) }.isSuccess) return
    if (!openSystem(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)))
        toast("Procure o app de início nas configurações do Android.")
}

fun MainActivity.appDrawer() = with(root) {
    head("Apps do Android") { show(Page.MENU) }
    corner("Configurações", 868, Role.SECONDARY) { openAndroidSettings() }
    val launcher = getSystemService(LauncherApps::class.java)
    val user = Process.myUserHandle()
    val data = launcher.getActivityList(null, user).filter { it.componentName.packageName != packageName }
        .sortedBy { it.label.toString().lowercase(pt) }
    val grid = rows(24, 84, 912, 396, (data.size + 2) / 3 * 84 + 16)
    data.forEachIndexed { i, item ->
        val cell = grid.box(i % 3 * 308, i / 3 * 84, 296, ROW)
        cell.press(panel, 20) {
            runCatching { launcher.startMainActivity(item.componentName, user, null, null) }
                .onFailure { toast("Não foi possível abrir este app.") }
        }
        cell.place(ImageView(context).apply { setImageDrawable(item.getIcon(160)) }, 16, 14, 48, 48)
        cell.label(item.label.toString(), Type.STRONG, 80, 0, 200, ROW, lines = 2)
    }
}
