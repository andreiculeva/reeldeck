package io.github.andreiculeva.reeldeck.visual

/** Something several screens want to hear about. Main thread only. */
class Signal {
    private val ears = LinkedHashSet<() -> Unit>()

    fun add(ear: () -> Unit) { ears.add(ear) }
    fun remove(ear: () -> Unit) { ears.remove(ear) }
    fun fire() { for (e in ears.toList()) if (e in ears) e() }
}
