package br.com.lume

internal fun MainActivity.openChecklists(id: String? = null) {
    checklistId = id
    show(Page.CHECKLISTS)
}

internal fun MainActivity.checklists() = with(root) {
    val store = agenda.checklists
    val all = store.lists()
    val list = all.firstOrNull { it.id == checklistId }
    agendaApp(list?.title ?: "Checklists")
    if (list == null) {
        corner("Novo") {
            input("Novo checklist", "Nome do checklist", action = "Criar") {
                val created = store.execute(ChecklistCommand.Create(it))
                openChecklists(created.list?.id)
            }
        }
        if (all.isEmpty()) {
            nothing(R.drawable.ic_checklist, "Nenhum checklist", "Diga “crie um checklist de viagem” ou toque em Novo.", SIDE, WIDE)
            return@with
        }
        val rows = rows(SIDE, 84, WIDE, 396, all.size * 84 + 16)
        all.forEachIndexed { index, checklist ->
            val done = checklist.items.count { it.done }
            rows.row(checklist.title, if (checklist.items.isEmpty()) "Nenhum item" else "$done de ${checklist.items.size} concluídos", index * 84, WIDE) { openChecklists(checklist.id) }
                .apply { contentDescription = checklist.title }
                .icon(R.drawable.ic_next_month, WIDE - 48, 26, 24, muted)
        }
        return@with
    }
    corner("Adicionar") {
        input("Novo item", "O que precisa fazer?", action = "Adicionar") {
            store.execute(ChecklistCommand.Add(list.id, listOf(it)))
            show(Page.CHECKLISTS)
        }
    }
    button("Todas as listas", SIDE, 84, fit("Todas as listas"), role = Role.SECONDARY) { openChecklists() }
    if (list.items.isNotEmpty()) label("${list.items.count { it.done }} de ${list.items.size} concluídos", Type.SUPPORT, SIDE + 248, 84, 320, 56, muted, alignRight)
    action(R.drawable.ic_delete_outline, "Excluir checklist", 880, 84, role = Role.QUIET) {
        confirm("Excluir “${list.title}”?", "A lista e os itens dela somem para sempre.", "Excluir") {
            store.remove(list.id)
            openChecklists()
        }
    }
    if (list.items.isEmpty()) {
        nothing(R.drawable.ic_checklist, "Nenhum item", "Toque em Adicionar ou diga “adicione” e o item.", SIDE, WIDE, 172)
        return@with
    }
    val rows = rows(SIDE, 152, WIDE, 328, list.items.size * 84 + 16)
    list.items.forEachIndexed { index, item ->
        rows.checkRow(item.title, item.done, index * 84, {
            store.execute(ChecklistCommand.Mark(list.id, item.title, !item.done))
            show(Page.CHECKLISTS)
        }, null) {
            store.put(list.copy(items = list.items.filterNot { it.id == item.id }))
            show(Page.CHECKLISTS)
        }
    }
}
