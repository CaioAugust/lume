package br.com.lume

import android.view.View
import android.view.ViewGroup
import android.widget.TextView

internal fun Any.field(name: String) = generateSequence<Class<*>>(javaClass) { it.superclass }
    .firstNotNullOf { type -> type.declaredFields.firstOrNull { it.name == name } }.apply { isAccessible = true }

internal fun View.locate(name: String): View? {
    if (visibility != View.VISIBLE) return null
    if (contentDescription?.toString() == name || (this as? TextView)?.text?.toString() == name) return this
    return (this as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { group.getChildAt(it).locate(name) } }
}
