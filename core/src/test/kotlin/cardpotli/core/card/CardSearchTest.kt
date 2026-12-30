package cardpotli.core.card

import kotlin.test.Test
import kotlin.test.assertEquals

class CardSearchTest {
    private val hdfc = card("HDFC Bank", "Trips", "Travel", TestCard.VISA)
    private val amex = card("Crédit Agricole", "Everyday", "Personal", TestCard.AMEX)
    private val hindi = card("स्टेट बैंक", "", "Work", TestCard.UNIONPAY)
    private val all = listOf(hdfc, amex, hindi)

    private fun card(bank: String, nickname: String, category: String, number: TestCard) = Card(
        "id",
        nickname,
        bank,
        number.network,
        CardKind.CREDIT,
        CardColour.BLUE,
        CardNumber.lastFour(number.digits),
        category = category,
    )

    private fun assertFinds(query: String, vararg expected: Card) =
        assertEquals(expected.toList(), all.filter(CardSearch(query)::matches), query)

    @Test
    fun `finds a card by each visible field`() {
        listOf("HDFC", "trips", "travel", "visa", "4242", "42").forEach { assertFinds(it, hdfc) }
    }

    @Test
    fun `finds everything before anything is typed`() {
        listOf("", "  ", "\n\t").forEach { assertFinds(it, hdfc, amex, hindi) }
    }

    @Test
    fun `every word must match but each may match another field`() {
        assertFinds("hdfc travel", hdfc)
        assertFinds("  42   TRIPS hdfc ", hdfc)
        assertFinds("hdfc personal")
    }

    @Test
    fun `ignores capitals and accents on both sides`() {
        assertFinds("CREDIT agricole", amex)
        assertFinds("cre\u0301dit", amex)
        assertFinds("hdfç", hdfc)
    }

    @Test
    fun `keeps the vowels of Indian scripts`() {
        assertFinds("बैंक", hindi)
        assertFinds("बंक")
    }

    @Test
    fun `knows the short and the long name of a network`() {
        assertFinds("amex", amex)
        assertFinds("american express", amex)
    }

    @Test
    fun `an unknown network is not a search word`() = assertFinds("unknown")

    @Test
    fun `more digits than the last four never match`() {
        assertFinds(TestCard.VISA.digits)
        assertFinds("24242")
    }

    @Test
    fun `treats symbols as plain text`() = assertFinds(".*")
}
