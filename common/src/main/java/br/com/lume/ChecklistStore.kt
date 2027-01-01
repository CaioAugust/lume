package br.com.lume

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed interface ChecklistCommand {
    data class Open(val title: String) : ChecklistCommand
    data class Create(val title: String, val items: List<String> = emptyList()) : ChecklistCommand
    data class Add(val title: String, val items: List<String>) : ChecklistCommand
    data class Mark(val title: String, val item: String, val done: Boolean) : ChecklistCommand
}

data class CheckItem(val title: String, val done: Boolean = false, val id: String = UUID.randomUUID().toString())
data class Checklist(val title: String, val items: List<CheckItem> = emptyList(), val id: String = UUID.randomUUID().toString()) {
    fun withItems(names: List<String>): Checklist = copy(items = items + names
        .distinctBy(String::simple).filterNot { title -> items.any { it.title.simple() == title.simple() } }.map { CheckItem(it) })
}

class ChecklistStore(private val prefs: SharedPreferences) {
    fun lists(): List<Checklist> {
        val lists = JSONArray(prefs.getString("checklists", "[]"))
        return List(lists.length()) { index ->
            val list = lists.getJSONObject(index)
            val items = list.getJSONArray("items")
            Checklist(list.getString("title"), List(items.length()) {
                val item = items.getJSONObject(it)
                CheckItem(item.getString("title"), item.getBoolean("done"), item.getString("id"))
            }, list.getString("id"))
        }
    }

    private fun save(lists: List<Checklist>) {
        val json = JSONArray()
        lists.forEach { list ->
            val items = JSONArray()
            list.items.forEach { items.put(JSONObject().put("id", it.id).put("title", it.title).put("done", it.done)) }
            json.put(JSONObject().put("id", list.id).put("title", list.title).put("items", items))
        }
        prefs.edit().putString("checklists", json.toString()).apply()
    }

    fun put(list: Checklist) = synchronized(lock) {
        val all = lists().toMutableList()
        val index = all.indexOfFirst { it.id == list.id }
        if (index < 0) all.add(list) else all[index] = list
        save(all)
    }

    fun remove(id: String) = synchronized(lock) { save(lists().filterNot { it.id == id }) }

    fun execute(command: ChecklistCommand): ChecklistResult = synchronized(lock) {
        val all = lists()
        fun find(name: String): Checklist? = if (name.isEmpty()) all.singleOrNull()
            else all.firstOrNull { it.id == name || it.title.simple() == name.simple() }
        fun missing(name: String) = ChecklistResult(null, if (name.isEmpty()) "Qual checklist? Diga o nome da lista."
            else "Não encontrei o checklist “$name”.")
        when (command) {
            is ChecklistCommand.Open -> {
                val list = command.title.takeIf(String::isNotBlank)?.let(::find)
                if (command.title.isBlank()) ChecklistResult(null, "Checklists da Agenda.")
                else if (list != null) ChecklistResult(list, "Abri “${list.title}”.") else missing(command.title)
            }
            is ChecklistCommand.Create -> {
                require(command.title.isNotBlank())
                val existing = find(command.title)
                val list = (existing ?: Checklist(command.title)).withItems(command.items)
                put(list)
                ChecklistResult(list, if (existing != null && list == existing) "O checklist “${list.title}” já existe."
                    else if (existing != null) "Atualizei o checklist “${list.title}”." else "Criei o checklist “${list.title}”.")
            }
            is ChecklistCommand.Add -> {
                val list = find(command.title) ?: return@synchronized missing(command.title)
                val updated = list.withItems(command.items)
                put(updated)
                val added = updated.items.size - list.items.size
                ChecklistResult(updated, when (added) {
                    0 -> "Esses itens já estão no checklist “${list.title}”."
                    1 -> "Adicionei um item ao checklist “${list.title}”."
                    else -> "Adicionei $added itens ao checklist “${list.title}”."
                })
            }
            is ChecklistCommand.Mark -> {
                val list = find(command.title) ?: return@synchronized missing(command.title)
                val item = list.items.singleOrNull { it.title.simple() == command.item.simple() }
                    ?: return@synchronized ChecklistResult(list, "Qual item de “${list.title}”? Diga o nome como aparece na lista.")
                val updated = list.copy(items = list.items.map { if (it.id == item.id) it.copy(done = command.done) else it })
                put(updated)
                ChecklistResult(updated, if (command.done) "Marquei “${item.title}” como concluído." else "Reabri “${item.title}”.")
            }
        }
    }

    private companion object { val lock = Any() }
}

data class ChecklistResult(val list: Checklist?, val message: String)
