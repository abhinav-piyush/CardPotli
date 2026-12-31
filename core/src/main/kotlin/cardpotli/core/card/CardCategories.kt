package cardpotli.core.card

/** Categories offered to everyone. A card can also have one that the user typed or made. */
object CardCategories {
    const val OTHER = "Other"
    val BUILT_IN = listOf("Personal", "Travel", "Shopping", "Work", OTHER)
    private val spaces = Regex("\\s+")

    /** The built-in categories in their fixed order, then the user's own from [cards] and [own] by name. */
    fun all(cards: List<Card>, own: List<String> = emptyList()): List<String> =
        (BUILT_IN + (cards.map { it.category } + own).sortedWith(String.CASE_INSENSITIVE_ORDER)).distinct()

    /** The category meant by [typed]. If only capitals or spaces differ, it is the one in [existing]. */
    fun named(typed: String, existing: List<String>): String {
        val name = typed.replace(spaces, " ").trim().take(CardLimits.CATEGORY).trim().ifEmpty { OTHER }
        return existing.firstOrNull { it.equals(name, ignoreCase = true) } ?: name
    }

    /** The category that a [nickname] such as "Online shopping" mentions, or null. */
    fun mentioned(nickname: String, existing: List<String>): String? {
        val words = " ${nickname.replace(spaces, " ")} "
        return existing.firstOrNull { words.contains(" $it ", ignoreCase = true) }
    }
}
