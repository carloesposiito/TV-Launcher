package it.tvlauncher.home.data

object AppOrdering {
    /** Drops hidden entries and sorts the rest by label, case-insensitive. The sort is stable. */
    fun <T> visible(
        items: List<T>,
        key: (T) -> String,
        label: (T) -> String,
        hidden: Set<String>,
    ): List<T> = items
        .filter { key(it) !in hidden }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { label(it) })
}
