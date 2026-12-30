package cardpotli.core.card

import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CardNetworkTest {
    @Test
    fun `published test numbers give the expected network and length`() {
        TestCard.entries.forEach {
            assertEquals(it.network, CardNetwork.detect(it.digits), it.name)
            assertTrue(it.digits.length in it.network.lengths, "${it.name} length")
        }
    }

    @Test
    fun `RuPay wins where ranges overlap and stops at its edges`() {
        val expected = mapOf(
            "508227" to CardNetwork.RUPAY, "508500" to CardNetwork.RUPAY,
            "607984" to CardNetwork.RUPAY, "607985" to CardNetwork.UNKNOWN,
            "652149" to CardNetwork.DISCOVER, "652150" to CardNetwork.RUPAY,
            "653149" to CardNetwork.RUPAY, "653150" to CardNetwork.DISCOVER,
            "353800" to CardNetwork.RUPAY, "353801" to CardNetwork.JCB,
            "820000" to CardNetwork.RUPAY, "501800" to CardNetwork.MAESTRO,
        )
        expected.forEach { (digits, network) ->
            assertEquals(network, CardNetwork.detect(digits), digits)
        }
    }

    @Test
    fun `range edges of the other networks`() {
        val expected = mapOf(
            "222099" to CardNetwork.UNKNOWN, "222100" to CardNetwork.MASTERCARD,
            "272099" to CardNetwork.MASTERCARD, "272100" to CardNetwork.UNKNOWN,
            "352799" to CardNetwork.UNKNOWN, "352800" to CardNetwork.JCB,
            "358999" to CardNetwork.JCB, "359000" to CardNetwork.UNKNOWN,
            "305999" to CardNetwork.DINERS, "306000" to CardNetwork.UNKNOWN,
            "643999" to CardNetwork.UNKNOWN, "644000" to CardNetwork.DISCOVER,
            "658999" to CardNetwork.DISCOVER, "659000" to CardNetwork.UNKNOWN,
        )
        expected.forEach { (digits, network) ->
            assertEquals(network, CardNetwork.detect(digits), digits)
        }
    }

    @Test
    fun `ambiguous beginnings stay unknown`() {
        listOf("", "2", "3", "35", "5", "50", "508", "6", "60", "65", "652", "8").forEach {
            assertEquals(CardNetwork.UNKNOWN, CardNetwork.detect(it), "'$it'")
        }
        assertEquals(CardNetwork.VISA, CardNetwork.detect("4"))
        assertEquals(CardNetwork.MASTERCARD, CardNetwork.detect("55"))
    }

    @Test
    fun `a suggestion never changes to another network while typing`(): Unit = runBlocking {
        checkAll(5_000, Arb.long(1_000_000_000_000_000L..9_999_999_999_999_999L)) { number ->
            val digits = number.toString()
            val final = CardNetwork.detect(digits)
            for (length in 0..digits.length) {
                val early = CardNetwork.detect(digits.take(length))
                assertTrue(early == CardNetwork.UNKNOWN || early == final, "length $length: $early, then $final")
            }
        }
    }
}
