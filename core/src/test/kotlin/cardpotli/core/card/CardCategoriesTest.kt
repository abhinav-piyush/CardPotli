package cardpotli.core.card

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardCategoriesTest {
    private val existing = CardCategories.BUILT_IN + "Fuel"

    private fun cardIn(category: String) =
        Card("id", "", "", CardNetwork.VISA, CardKind.CREDIT, CardColour.INK, "4242", category = category)

    @Test
    fun `built-in categories come first and the user's own follow by name`() {
        val cards = listOf("zoo", "Work", "Fuel", "groceries", "Fuel").map(::cardIn)
        assertEquals(CardCategories.BUILT_IN + listOf("Fuel", "groceries", "zoo"), CardCategories.all(cards))
        assertEquals(CardCategories.BUILT_IN, CardCategories.all(emptyList()))
    }

    @Test
    fun `no card is left without a category in the list`() {
        val cards = listOf("Travel", "travel").map(::cardIn)
        assertEquals(CardCategories.BUILT_IN + "travel", CardCategories.all(cards))
    }

    @Test
    fun `a typed name matches an existing one without regard to capitals and spaces`() {
        assertEquals("Travel", CardCategories.named("  tRAVEL ", existing))
        assertEquals("Fuel", CardCategories.named("FUEL", existing))
        assertEquals("Daily fuel", CardCategories.named(" Daily \n fuel", existing))
    }

    @Test
    fun `an empty name means Other`() {
        listOf("", "   ").forEach { assertEquals(CardCategories.OTHER, CardCategories.named(it, existing)) }
    }

    @Test
    fun `a long name is shortened without leaving a space at the end`() {
        assertEquals("x".repeat(CardLimits.CATEGORY), CardCategories.named("x".repeat(100), existing))
        assertEquals("x".repeat(23), CardCategories.named("x".repeat(23) + " more", existing))
    }

    @Test
    fun `a nickname can mention a category as a whole word`() {
        assertEquals("Travel", CardCategories.mentioned("travel", existing))
        assertEquals("Shopping", CardCategories.mentioned("Online shopping card", existing))
        assertEquals("Fuel", CardCategories.mentioned("My  Fuel", existing))
        assertNull(CardCategories.mentioned("Workshop", existing))
        assertNull(CardCategories.mentioned("", existing))
    }
}
