package br.com.lume

import java.util.UUID

internal class TuyaPanel(private val host: MainActivity) {
    private val store = TuyaStore(host)
    private val accountForm = TuyaAccountForm(host, store, ::showLinked)
    private var available = emptyList<TuyaLinked>()
    private var fetching = false
    private var listingError = ""
    private var editRequest = 0
    private var draft: TuyaDevice? = null
    private var savedDraft = false
    private var readSwitches = false
    private var options = emptyList<TuyaSwitch>()
    private var editorError = ""
    private var editorReturn = Page.SMART_HOME

    fun account() = accountForm.render()
    fun clearAccountCredentials() = accountForm.clearCredentials()

    fun showLinked(devices: List<TuyaLinked>) {
        available = devices
        listingError = ""
        host.show(Page.SMART_HOME_PICK)
    }

    fun render() = with(host.root) {
        host.head("Casa inteligente") { host.show(appsReturn) }
        val devices = store.devices()
        if (store.connected) {
            val project = corner("Projeto", 868, Role.SECONDARY) { host.show(Page.SMART_HOME_ACCOUNT) }
            if (devices.isNotEmpty()) corner("Aparelhos Tuya", (project.layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin - 8) { findDevices() }
        } else if (devices.isNotEmpty()) corner("Conectar projeto", 868) { host.show(Page.SMART_HOME_ACCOUNT) }
        if (devices.isEmpty()) {
            nothing(R.drawable.ic_devices, "Nenhum aparelho cadastrado", if (store.connected) "Escolha quais aparelhos do Smart Life usar por voz."
                else "Conecte o projeto Tuya vinculado à sua conta Smart Life.", 24, 912, 100)
            val go = if (store.connected) "Escolher aparelhos" else "Conectar projeto"
            val w = fit(go, LARGE)
            button(go, (960 - w) / 2, 340, w, LARGE) { if (store.connected) findDevices() else host.show(Page.SMART_HOME_ACCOUNT) }
            return@with
        }
        val list = rows(24, 84, 912, 336, devices.size * 84)
        devices.forEachIndexed { index, device ->
            val busy = TuyaHome.busy(device.id)
            val last = TuyaHome.last(device.id)
            val status = when {
                busy -> "Aguardando a Tuya…"
                !store.connected -> "Conecte o projeto Tuya"
                else -> last?.summary() ?: "Estado desconhecido"
            }
            val line = list.row(device.name, status, index * 84, 912, icon = R.drawable.ic_devices, taken = 464, click = null)
            fun command(on: Boolean?) {
                TuyaHome.request(host, device, on) {
                    if (!host.isDestroyed && host.page == Page.SMART_HOME && !host.formOpen) host.show(Page.SMART_HOME)
                }
                if (TuyaHome.busy(device.id)) host.show(Page.SMART_HOME)
            }
            var x = 900
            fun control(name: String, role: Role, click: () -> Unit): android.widget.TextView {
                val w = line.fit(name, SMALL)
                x -= w
                return line.button(name, x, 14, w, SMALL, role, click).also { x -= 8 }
            }
            control("Editar", Role.QUIET) { edit(device, Page.SMART_HOME, true) }
            listOf(control("Desligar", if (last?.state == false) Role.PRIMARY else Role.RAISED) { command(false) },
                control("Ligar", if (last?.state == true) Role.PRIMARY else Role.RAISED) { command(true) },
                control("Estado", Role.RAISED) { command(null) }).forEach { it.usable(store.connected && !busy) }
        }
        label("Por voz, diga “Ligue ${devices.first().name}” ou “Desligue ${devices.first().name}”.", Type.SUPPORT, 24, 432, 912, tint = muted)
    }

    private fun findDevices() {
        if (!fetching) {
            val connection = store.connection
            fetching = true
            listingError = ""
            available = emptyList()
            TuyaHome.devices(host) { result ->
                fetching = false
                if (host.isDestroyed || connection != store.connection) return@devices
                result.onSuccess { available = it }.onFailure { listingError = tuyaError(it) }
                if (host.page == Page.SMART_HOME_PICK) host.show(Page.SMART_HOME_PICK)
            }
        }
        host.show(Page.SMART_HOME_PICK)
    }

    fun picker() = with(host.root) {
        host.head("Aparelhos do Smart Life") { host.show(Page.SMART_HOME) }
        val done = corner("Concluir", 868) { host.show(Page.SMART_HOME) }
        corner("Atualizar", (done.layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin - 8, Role.SECONDARY) { findDevices() }.usable(!fetching)
        if (available.isEmpty()) {
            val title = when {
                fetching -> "Buscando aparelhos na Tuya…"
                listingError.isNotEmpty() -> "Não foi possível listar os aparelhos"
                else -> "Nenhum aparelho vinculado"
            }
            val detail = if (fetching) "Aguarde a resposta da API." else listingError.ifBlank {
                "Vincule a conta Smart Life ao projeto Cloud no portal da Tuya."
            }
            nothing(R.drawable.ic_devices, title, detail, 24, 912)
            return@with
        }
        val saved = store.devices().associateBy { it.deviceId }
        val list = rows(24, 84, 912, 336, available.size * 84)
        available.forEachIndexed { index, device ->
            val existing = saved[device.deviceId]
            val status = when (device.online) { true -> "Online"; false -> "Offline"; null -> "Vinculado ao projeto" }
            val line = list.row(existing?.name ?: device.name, status, index * 84, 912, icon = R.drawable.ic_devices, taken = 160) {
                val entry = existing ?: TuyaDevice(UUID.randomUUID().toString(), device.name, device.deviceId, null)
                edit(entry, Page.SMART_HOME_PICK, existing != null)
            }
            line.label(if (existing == null) "Cadastrar" else "Editar", Type.STRONG, 748, 0, 140, ROW, accent, alignRight)
        }
        label("Escolha um aparelho para dar o nome e o interruptor usados por voz.", Type.SUPPORT, 24, 432, 912, tint = muted)
    }

    private fun edit(device: TuyaDevice, returnTo: Page, saved: Boolean) {
        draft = device
        savedDraft = saved
        editorReturn = returnTo
        options = emptyList()
        editorError = ""
        readSwitches = store.connected
        val request = ++editRequest
        if (readSwitches) TuyaHome.switches(host, device.deviceId) { result ->
            if (host.isDestroyed || request != editRequest) return@switches
            readSwitches = false
            result.onSuccess { functions ->
                options = functions
                if (options.none { it.code == draft?.switchCode }) draft = draft?.copy(switchCode = options.singleOrNull()?.code)
            }.onFailure { editorError = tuyaError(it) }
            if (host.page == Page.SMART_HOME_EDITOR && !host.formOpen) host.show(Page.SMART_HOME_EDITOR)
        }
        host.show(Page.SMART_HOME_EDITOR)
    }

    fun cancel() {
        editRequest++
        draft = null
        host.show(editorReturn)
    }

    fun editor() = with(host.root) {
        val device = draft ?: return@with
        host.head(if (savedDraft) "Editar aparelho" else "Cadastrar aparelho") { cancel() }
        corner("Salvar", 868) { save() }.usable(!readSwitches && (savedDraft || device.switchCode != null))
        box(24, 84, 912, ROW).row("Nome usado na voz", device.name, 0, 912, taken = 24) {
            host.input("Nome usado na voz", "Ex.: luz da sala", device.name, limit = 48) {
                draft = draft?.copy(name = it)
                host.show(Page.SMART_HOME_EDITOR)
            }
        }
        label("Interruptor", Type.SUPPORT, 24, 176, 912, tint = muted)
        if (options.isEmpty()) {
            val hint = when {
                readSwitches -> "Buscando funções na Tuya…"
                editorError.isNotBlank() -> editorError
                !store.connected -> "Conecte o projeto Tuya para buscar os interruptores."
                else -> "A Tuya não retornou uma função de ligar e desligar compatível."
            }
            label(hint, Type.BODY, 24, 212, 912, 56, lines = 2)
        } else {
            val list = rows(24, 208, 912, 176, options.size * 64)
            options.forEachIndexed { index, choice ->
                list.button("${choice.name} · ${choice.code}", 0, index * 64, 912,
                    role = if (choice.code == device.switchCode) Role.PRIMARY else Role.SECONDARY) {
                    draft = draft?.copy(switchCode = choice.code)
                    host.show(Page.SMART_HOME_EDITOR)
                }.isSelected = choice.code == device.switchCode
            }
        }
        if (savedDraft) {
            val w = fit("Remover aparelho")
            button("Remover aparelho", 936 - w, 400, w, role = Role.DANGER) {
                host.confirm("Remover “${device.name}”?", "O Lume deixa de ligar e desligar este aparelho.", "Remover") {
                    runCatching { store.remove(device.id) }.onSuccess { TuyaHome.clear(device.id); cancel() }
                        .onFailure { host.toast("Não foi possível remover o aparelho.") }
                }
            }
        }
    }

    private fun save() {
        val device = draft ?: return
        val alias = tuyaAlias(device.name)
        if (alias.isBlank()) return host.toast("Dê um nome ao aparelho.")
        if (store.devices().any { it.id != device.id && tuyaAlias(it.name) == alias }) {
            return host.toast("Já existe um aparelho com esse nome.")
        }
        runCatching { store.save(device) }.onSuccess {
            TuyaHome.clear(device.id)
            cancel()
            host.toast("Aparelho salvo.")
        }.onFailure { host.toast("Não foi possível salvar o aparelho.") }
    }
}
