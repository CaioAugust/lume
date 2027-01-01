package br.com.lume

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri

internal class TuyaAccountForm(private val host: MainActivity, private val store: TuyaStore,
                               private val linked: (List<TuyaLinked>) -> Unit) {
    private var region = TuyaRegion.EAST_AMERICA
    private var accessId = ""
    private var secret = ""
    private var loading = false
    private var message = ""
    private var generation = 0

    fun clearCredentials() {
        generation++
        loading = false
        accessId = ""
        secret = ""
        message = ""
    }

    fun render() = with(host.root) {
        host.head("Projeto Tuya") { host.show(Page.SMART_HOME) }
        val connect = corner(if (loading) "Conectando…" else "Conectar", 868) { submit() }.usable(!loading)
        if (store.connected) {
            corner("Desconectar", (connect.layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin - 8, Role.DANGER) {
                host.confirm("Desconectar o projeto Tuya?", "Os aparelhos param de responder até você conectar de novo.", "Desconectar") {
                    runCatching { store.disconnect() }.onSuccess { TuyaHome.reset(); host.show(Page.SMART_HOME) }
                        .onFailure { host.toast("Não foi possível desconectar o projeto.") }
                }
            }.usable(!loading)
        }
        val guide = box(24, 84, 912, 116, panel, 20)
        val see = fit("Ver guia", SMALL)
        guide.label("Vincule o Smart Life no projeto Tuya", Type.STRONG, 24, 16, 840 - see)
        guide.label("No portal, abra Devices → Link Tuya App Account e escaneie o QR com o Smart Life.",
            Type.SUPPORT, 24, 48, 816 - see, 48, muted, lines = 2)
        guide.button("Ver guia", 888 - see, 34, see, SMALL, Role.RAISED) {
            val url = "https://developer.tuya.com/en/docs/iot/Platform_Configuration_smarthome?id=Kamcgamwoevrx"
            try { host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            catch (_: ActivityNotFoundException) { host.toast("Abra o guia da Tuya no navegador do celular.") }
        }
        fun field(x: Int, title: String, value: String, secure: Boolean, set: (String) -> Unit) {
            val hint = "Em Authorization Key no portal"
            box(x, 212, 450, ROW).row(title, if (secure && value.isNotEmpty()) "Preenchido" else value.ifBlank { hint }, 0, 450, taken = 24) {
                if (!loading) host.input(title, hint, if (secure) "" else value, secure = secure, limit = 128) {
                    set(it)
                    host.show(Page.SMART_HOME_ACCOUNT)
                }
            }
        }
        field(24, "Access ID", accessId, false) { accessId = it }
        field(486, "Access Secret", secret, true) { secret = it }
        label("Centro de dados do projeto", Type.SUPPORT, 24, 304, 912, tint = muted)
        val centers = TuyaRegion.entries
        tabs(centers.map { it.label }, centers.indexOf(region), 24, 336, 912) {
            if (!loading) {
                region = centers[it]
                host.show(Page.SMART_HOME_ACCOUNT)
            }
        }
        val info = if (loading) "Validando o projeto na Tuya…" else message.ifBlank {
            "As credenciais são protegidas no Android. Os comandos usam a nuvem da Tuya."
        }
        label(info, Type.SUPPORT, 24, 404, 912, 48, if (message.isBlank()) muted else DANGER, lines = 2)
    }

    private fun submit() {
        if (loading) return
        if (accessId.isBlank() || secret.isBlank()) {
            host.toast("Preencha o Access ID e o Access Secret do projeto.")
            return
        }
        val project = runCatching { TuyaProject(region, accessId, secret) }.getOrElse {
            return host.toast("Confira o formato do Access ID e do Access Secret.")
        }
        val request = ++generation
        message = ""
        loading = TuyaHome.configure(host, project,
            accept = { request == generation && !host.isDestroyed && host.page == Page.SMART_HOME_ACCOUNT }) { result ->
            loading = false
            result.onSuccess(linked).onFailure {
                message = tuyaError(it)
                host.show(Page.SMART_HOME_ACCOUNT)
            }
        }
        if (!loading) return host.toast("O Lume já está validando outro projeto.")
        secret = ""
        host.show(Page.SMART_HOME_ACCOUNT)
    }
}
