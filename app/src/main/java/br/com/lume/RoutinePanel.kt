package br.com.lume

internal class RoutinePanel(private val app: MainActivity) {
    private val store = RoutineStore(app)
    private var draft: Routine? = null
    private var original: Routine? = null

    fun open() {
        draft = null
        original = null
        app.show(Page.ROUTINES)
    }

    fun back() {
        if (draft == null) app.show(appsReturn) else open()
    }

    fun render() = with(app.root) {
        val edit = draft
        app.head(if (edit == null) "Automações" else if (original == null) "Nova automação" else "Editar automação") { back() }
        if (edit != null) {
            editor(edit)
            return@with
        }

        fun create() {
            draft = Routine()
            original = null
            app.show(Page.ROUTINES)
        }
        val rules = store.all()
        if (rules.isEmpty()) {
            nothing(R.drawable.ic_schedule, "O que o Lume deve fazer?", "Programe um bom dia, a previsão do tempo ou uma pesquisa.", 24, 912, 100)
            val w = fit("Criar automação", LARGE)
            button("Criar automação", (960 - w) / 2, 340, w, LARGE) { create() }
            return@with
        }
        corner("Criar automação", 868) { create() }
        val list = rows(24, 84, 912, 396, rules.size * 84 + 16)
        rules.forEachIndexed { index, rule ->
            val summary = if (!rule.enabled) "Pausada" else "${rule.triggerLabel()} · ${rule.daysLabel()}"
            val row = list.row(rule.title, summary, index * 84, 912, taken = 424) {
                draft = rule
                original = rule
                app.show(Page.ROUTINES)
            }
            row.label(store.result(rule.id).ifBlank { rule.steps.joinToString(" · ") { it.action.title } }, Type.SUPPORT, 504, 0, 344, ROW, muted, alignRight, 2)
            row.icon(R.drawable.ic_next_month, 864, 26, 24, muted)
        }
    }

    private fun editor(rule: Routine) = with(app.root) {
        val simple = rule.trigger == RoutineTrigger.TIME && rule.weather == RoutineWeather.ANY && rule.steps.size == 1
        fun update(value: Routine) {
            draft = value
            app.show(Page.ROUTINES)
        }
        fun editStep(action: RoutineAction) {
            if (!action.needsText) {
                update(rule.copy(steps = listOf(RoutineStep(action))))
                return
            }
            val initial = rule.steps.singleOrNull()?.takeIf { it.action == action }?.text.orEmpty()
            app.input(action.title, if (action == RoutineAction.SEARCH) "O que o Lume deve pesquisar?" else "O que o Lume deve dizer?",
                initial, limit = ROUTINE_TEXT_LIMIT) { message ->
                update(rule.copy(steps = listOf(RoutineStep(action, message))))
            }
        }

        corner("Salvar", 868) {
            runCatching { store.save(rule) }.onSuccess { open() }.onFailure { app.toast("Limite de 30 automações.") }
        }
        val whenBox = box(24, 84, 376, 300, panel, 20)
        whenBox.label("Quando", Type.SUPPORT, 24, 16, 328, tint = muted)
        whenBox.label(if (rule.trigger == RoutineTrigger.TIME) rule.timeLabel() else rule.trigger.title,
            if (rule.trigger == RoutineTrigger.TIME) Type.CLOCK else Type.HEADLINE, 24, 48, 328, 56)
        whenBox.label(rule.daysLabel(), Type.STRONG, 24, 104, 328, tint = accent)
        if (rule.trigger == RoutineTrigger.TIME) {
            whenBox.button("Alterar horário", 24, 156, 328, role = Role.RAISED) {
                app.pickTime("A que horas?", rule.minute / 60, rule.minute % 60) { hour, minute -> update(rule.copy(minute = hour * 60 + minute)) }
            }
            whenBox.button("Repetição", 24, 220, 328, role = Role.RAISED) {
                val days = listOf(EVERY_DAY, 31, 96)
                app.choose("Repetição", listOf("Todos os dias", "Segunda a sexta", "Fim de semana"), days.indexOf(rule.days)) { update(rule.copy(days = days[it])) }
            }
        }

        val actionBox = box(412, 84, 524, 300, panel, 20)
        val rename = fit("Renomear", SMALL)
        actionBox.label(rule.title, Type.HEADLINE, 24, 16, 460 - rename, 48)
        actionBox.button("Renomear", 508 - rename, 16, rename, SMALL, Role.RAISED) {
            app.input("Nome da automação", "Ex. Bom dia", rule.title, limit = 55) { title -> update(rule.copy(title = title)) }
        }
        val detail = if (simple) rule.steps.first().let { it.text.ifBlank { it.action.title } }
        else rule.steps.joinToString("  →  ") { it.action.title }
        actionBox.label(detail, Type.BODY, 24, 80, 476, 56, muted, lines = 2)
        if (simple) {
            val options = listOf(RoutineAction.SAY, RoutineAction.WEATHER, RoutineAction.SEARCH, RoutineAction.NEWS)
            val current = options.indexOf(rule.steps[0].action)
            // The chosen action opens again, to change its text.
            options.forEachIndexed { index, action ->
                actionBox.button(action.title, 24 + index % 2 * 274, 156 + index / 2 * 64, if (index % 2 == 0) 266 else 202, role = if (index == current) Role.PRIMARY else Role.RAISED) { editStep(action) }
                    .isSelected = index == current
            }
        } else {
            actionBox.label(rule.weather.title, Type.STRONG, 24, 156, 476, tint = accent)
            actionBox.label("Edite as condições e ações no Companion.", Type.SUPPORT, 24, 192, 476, tint = muted)
        }

        if (original != null) {
            val state = if (rule.enabled) "Pausar" else "Ativar"
            val w = fit(state)
            button(state, 24, 400, w, role = Role.SECONDARY) {
                val updated = requireNotNull(original).copy(enabled = !rule.enabled)
                store.save(updated)
                original = updated
                update(rule.copy(enabled = updated.enabled))
            }
            button("Executar agora", 32 + w, 400, fit("Executar agora"), role = Role.SECONDARY) {
                if (store.execute(rule.id)) app.toast("Executando a automação salva.")
            }
            val off = fit("Excluir")
            button("Excluir", 936 - off, 400, off, role = Role.DANGER) {
                app.confirm("Excluir “${rule.title}”?", "Ela para de rodar e não volta.", "Excluir") { store.remove(rule.id); open() }
            }
        } else label("Use o Companion para combinar condições e várias ações.", Type.SUPPORT, 24, 400, 912, tint = muted)
    }
}
