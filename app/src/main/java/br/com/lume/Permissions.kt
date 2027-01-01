package br.com.lume

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

internal const val PERMIT = 15
private var refusedBefore = false

/** One thing Android only lets the Lume do with the person's yes. [needed]: without it, something basic fails. */
internal class Permit(val title: String, val info: String, val given: Boolean, val needed: Boolean, val ask: () -> Unit)

private fun MainActivity.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** Only what this device has: old versions of Android do not ask for some, and a few devices cannot tell where they are. */
internal fun MainActivity.permits(): List<Permit> = buildList {
    add(Permit("Microfone", "Para ouvir “Ei, Lume” e os seus pedidos.", hasMic(), true) { permit(Manifest.permission.RECORD_AUDIO) })
    if (Build.VERSION.SDK_INT >= 33) add(Permit("Notificações", "Para avisar de timers, alarmes e lembretes.",
        has(Manifest.permission.POST_NOTIFICATIONS), true) { permit(Manifest.permission.POST_NOTIFICATIONS) })
    if (Build.VERSION.SDK_INT >= 31) add(Permit("Horários exatos", "Para os alarmes não atrasarem.", agenda.precise, true) {
        runCatching { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) }.onFailure { openAppPage() }
    })
    add(Permit("Músicas do aparelho", "Para tocar os arquivos guardados aqui.", player.canRead, false) { permit(musicPermission) })
    add(Permit("Música de outros apps", "Mostra e controla a música. Não lê suas notificações.", player.canFollow, false) { player.allowOthers() })
    if (canPlace || placeSources().isNotEmpty()) add(Permit("Localização", "Para o clima ser o da sua cidade.", canPlace, false) {
        refusedBefore = shouldShowRequestPermissionRationale(placePermissions[0])
        followPlace(true)
    })
}

private fun MainActivity.permit(permission: String) {
    refusedBefore = shouldShowRequestPermissionRationale(permission)
    requestPermissions(arrayOf(permission), if (permission == musicPermission) MUSIC_ACCESS else PERMIT)
}

/**
 * After two refusals Android answers no by itself, without a question, and only its own page can allow it. It wants an
 * explanation shown after the first refusal alone: none before and none after this answer means that nobody was asked.
 */
internal fun MainActivity.permitAnswered(permissions: Array<out String>) {
    if (page != Page.SETTINGS || settingsTopic != Topic.PERMITS || permissions.isEmpty() || permissions.any { has(it) }) return
    if (!refusedBefore && permissions.none { shouldShowRequestPermissionRationale(it) }) openAppPage()
}

/** The page of the Lume in the settings of Android, with every permission. */
internal fun MainActivity.openAppPage() {
    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        .onFailure { toast("O Android não abriu essa tela.") }
}

internal fun SettingsList.permits() = with(app) {
    val all = permits()
    fun rows(list: List<Permit>) = list.forEach { one ->
        open(one.title, one.info, if (one.given) "Permitido" else "Permitir") { if (!one.given || one.title == "Música de outros apps") one.ask() else openAppPage() }
    }
    // What is missing comes first, so nothing has to be looked for.
    val (given, missing) = all.partition { it.given }
    if (missing.isNotEmpty()) group("Falta permitir") { rows(missing) }
    if (given.isNotEmpty()) group("Já permitido") { rows(given) }
    group("Android") { open("Página do Lume no Android", "Mostra todas as permissões e libera as bloqueadas.") { openAppPage() } }
}
