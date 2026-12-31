package cardpotli.core.backup

import cardpotli.core.card.CardCategories
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.TestCard
import cardpotli.core.sampleEntry
import cardpotli.core.secrets
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BackupContentTest {
    private val content = BackupContent(Instant.parse("2026-12-30T10:15:30Z"), TestCard.entries.map { sampleEntry(it) })
    private val text = content.encode().decodeToString()

    private fun decode(json: String) = BackupContent.decodeOrNull(json.encodeToByteArray())

    @Test
    fun `every field survives a round trip`() {
        val read = assertNotNull(decode(text))
        assertEquals(content.createdAt, read.createdAt)
        assertEquals(content.entries.size, read.entries.size)
        for ((before, after) in content.entries.zip(read.entries)) {
            assertNotEquals(before.card.id, after.card.id)
            assertEquals(before.card.copy(id = ""), after.card.copy(id = ""))
            assertEquals(before.secrets.number, after.secrets.number)
            assertEquals(before.secrets.expiry, after.secrets.expiry)
            assertEquals(before.secrets.cvv, after.secrets.cvv)
            assertEquals(before.secrets.holder, after.secrets.holder)
            assertEquals(before.secrets.notes, after.secrets.notes)
        }
    }

    @Test
    fun `unknown fields and names from newer versions are accepted`() {
        val newer = text.replaceFirst("{", "{\"later\":{\"a\":[1]},").replace("\"TEAL\"", "\"GOLD\"").replace("\"VISA\"", "\"NEWPAY\"")
        val cards = assertNotNull(decode(newer)).entries.map { it.card }
        assertEquals(setOf(CardColour.INK), cards.map { it.colour }.toSet())
        assertEquals(
            CardNetwork.UNKNOWN,
            cards[TestCard.entries.indexOfFirst { CardNetwork.detect(it.digits) == CardNetwork.VISA }].network,
        )
    }

    @Test
    fun `empty optional fields are left out and come back empty`() {
        val json = """{"schemaVersion":1,"createdAt":"2026-12-30T10:15:30Z","cards":[{"number":"${TestCard.entries[0].digits}"}]}"""
        val (card, secrets) = assertNotNull(decode(json)).entries.single().run { card to secrets }
        assertEquals(CardCategories.OTHER, card.category)
        assertNull(secrets.cvv)
        assertNull(secrets.expiry)
        assertEquals("", secrets.holder)
    }

    @Test
    fun `invalid content is refused`() {
        val number = TestCard.entries[0].digits
        fun card(fields: String) = """{"schemaVersion":1,"createdAt":"2026-12-30T10:15:30Z","cards":[{"number":"$number"$fields}]}"""
        assertNotNull(decode(card("")))
        val bad = mapOf(
            "empty" to "",
            "not an object" to "[]",
            "cut off" to text.dropLast(5),
            "no version" to text.replace("schemaVersion", "other"),
            "bad date" to text.replace("2026-12-30T", "2026-13-30T"),
            "no cards" to """{"schemaVersion":1,"createdAt":"2026-12-30T10:15:30Z"}""",
            "card is not an object" to """{"schemaVersion":1,"createdAt":"2026-12-30T10:15:30Z","cards":[1]}""",
            "number missing" to card("").replace("\"number\"", "\"other\""),
            "number too short" to card("").replace(number, "12345678901"),
            "number too long" to card("").replace(number, "1".repeat(20)),
            "number has letters" to card("").replace(number, "4242abcd42424242"),
            "number in other digits" to card("").replace(number, "\u0967".repeat(16)),
            "number is not text" to card("").replace("\"$number\"", number),
            "CVV too long" to card(""","cvv":"12345""""),
            "CVV is not digits" to card(""","cvv":"12a""""),
            "expiry month" to card(""","expiry":"13/29""""),
            "long nickname" to card(""","nickname":"${"x".repeat(201)}""""),
            "long category" to card(""","category":"${"x".repeat(25)}""""),
            "long notes" to card(""","notes":"${"x".repeat(4001)}""""),
            "too many cards" to
                """{"schemaVersion":1,"createdAt":"2026-12-30T10:15:30Z","cards":[${List(501) { """{"number":"$number"}""" }.joinToString(
                    ",",
                )}]}""",
            "deep nesting" to "{\"a\":" + "[".repeat(200_000),
        )
        for ((name, json) in bad) assertNull(decode(json), name)
        assertNull(BackupContent.decodeOrNull(byteArrayOf(0x7B, 0xFF.toByte(), 0x7D)), "not UTF-8")
    }

    @Test
    fun `nothing secret appears in toString`() {
        val entry = content.entries.first()
        for (value in listOf(content, entry, entry.card, entry.secrets)) {
            assertFalse(value.toString().any(Char::isDigit), value.toString())
        }
    }
}
