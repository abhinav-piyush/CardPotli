package cardpotli.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import cardpotli.app.vault.VaultStore
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardKind.CREDIT
import cardpotli.core.card.CardKind.DEBIT
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardNumber
import cardpotli.core.card.CardSecrets
import cardpotli.core.vault.Vault
import java.time.YearMonth

private const val TEST_PIN = "246813"

private class Sample(
    val nickname: String,
    val bank: String,
    val number: String,
    val kind: CardKind,
    val monthsLeft: Long,
    val notes: String = "",
    val pinned: Boolean = false,
)

/** The numbers are from TestCard.kt in core. No other card numbers are allowed here. */
private val samples = listOf(
    Sample("Everyday", "Test Bank", "4242424242424242", CREDIT, 32, pinned = true),
    Sample("Travel", "Sample Bank", "5555555555554444", CREDIT, 20, notes = "Lounge: 2 visits a year"),
    Sample("Groceries", "Example Bank", "6527658900001005", DEBIT, 44),
    Sample("Online shopping", "Test Bank", "4012888888881881", CREDIT, 1),
    Sample("Office expenses", "Sample Bank", "378282246310005", CREDIT, 15),
    Sample("Old salary card", "Example Bank", "5000550000000029", DEBIT, -3),
    Sample("Dining", "Test Bank", "36227206271667", CREDIT, 27),
    Sample("Fuel", "Sample Bank", "2223003122003222", CREDIT, 9),
    Sample("Japan trip", "Example Bank", "3566002020360505", CREDIT, 38),
    Sample("Family", "Test Bank", "6011111111111117", CREDIT, 51),
    Sample("Joint account for the house and the garden", "Sample Savings Co-operative Bank", "6771798021000008", DEBIT, 18),
    Sample("Unknown network", "Example Bank", "6205500000000000004", DEBIT, 24),
)

private fun Sample.toEntry(index: Int): CardEntry {
    val network = CardNetwork.detect(number)
    val colour = CardColour.entries[index % CardColour.entries.size]
    return CardEntry(
        Card(Card.newId(), nickname, bank, network, kind, colour, CardNumber.lastFour(number), pinned),
        CardSecrets(number, YearMonth.now().plusMonths(monthsLeft), "1234".take(network.cvvLength), "A TESTER", notes),
    )
}

/** Skips setup when trying a debug build: creates a vault with a known PIN and test cards. Used by tools/run.ps1. */
class SampleCards : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = VaultStore(context)
        if (store.exists()) {
            setResult(0, "The app already has a PIN and cards. Nothing was changed.", null)
            return
        }
        val entries = samples.mapIndexed { index, sample -> sample.toEntry(index) }
        val vault = Vault.create(TEST_PIN.encodeToByteArray(), RecoveryCode.generate(), store.hardware, entries)
        store.write(vault)
        vault.close()
        // The names are from AppModel. This skips the screen that shows the recovery code.
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit(commit = true) { putBoolean("code_confirmed", true) }
        setResult(1, "Added ${samples.size} sample cards. The PIN is $TEST_PIN.", null)
    }
}
