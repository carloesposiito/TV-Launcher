package it.tvlauncher.home

import it.tvlauncher.home.data.AppOrdering
import org.junit.Assert.assertEquals
import org.junit.Test

class AppOrderingTest {
    private data class A(val key: String, val label: String)

    private fun arrange(items: List<A>, hidden: Set<String> = emptySet()) =
        AppOrdering.visible(items, { it.key }, { it.label }, hidden).map { it.key }

    @Test
    fun sortsByLabelIgnoringCase() {
        val items = listOf(A("c", "zeta"), A("a", "Alpha"), A("b", "beta"))
        assertEquals(listOf("a", "b", "c"), arrange(items))
    }

    @Test
    fun hidesByKey() {
        val items = listOf(A("a", "Alpha"), A("b", "Beta"))
        assertEquals(listOf("b"), arrange(items, hidden = setOf("a")))
    }

    @Test
    fun hidingUnknownKeyIsHarmless() {
        assertEquals(listOf("a"), arrange(listOf(A("a", "Alpha")), hidden = setOf("gone")))
    }

    @Test
    fun emptyInput() {
        assertEquals(emptyList<String>(), arrange(emptyList()))
    }

    @Test
    fun sameLabelKeepsBothAndIsStable() {
        val items = listOf(A("x1", "Kodi"), A("x2", "Kodi"))
        assertEquals(listOf("x1", "x2"), arrange(items))
    }

    @Test
    fun accentedAndEmptyLabels() {
        val items = listOf(A("b", "Éclair"), A("a", ""), A("c", "Zeta"))
        // empty label sorts first, accents do not crash
        assertEquals("a", arrange(items).first())
        assertEquals(3, arrange(items).size)
    }
}
