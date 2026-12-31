package cardpotli.core.backup

import cardpotli.core.FakeHardwareKeys
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardLimits
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.TestCard
import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.fastHash
import cardpotli.core.sampleCode
import cardpotli.core.sampleEntry
import cardpotli.core.secrets
import cardpotli.core.vault.Vault
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VaultBackupTest {
    private val now = Instant.parse("2026-12-31T10:15:30Z")
    private val pin = "274951".encodeToByteArray()
    private val entries = TestCard.entries.take(5).mapIndexed { index, card -> sampleEntry(card, "Card $index").pinnedIf(index == 2) }

    private fun CardEntry.pinnedIf(pinned: Boolean) = CardEntry(card.copy(pinned = pinned), secrets)

    private fun vaultOf(entries: List<CardEntry>) =
        Vault.build(entries, pin, null, sampleCode, FakeHardwareKeys(), Argon2Settings.STANDARD, fastHash)

    /** As the app sees it after a restore: read from bytes, with new ids. */
    private fun backupOf(entries: List<CardEntry>) = assertNotNull(BackupContent.decodeOrNull(BackupContent(now, entries).encode()))

    private val Vault.names get() = cards.map { it.nickname }

    // Making a backup, with real Argon2id

    @Test
    fun `a backup of a vault holds every card in order and opens with the vault's code`() {
        val file = assertNotNull(vaultOf(entries).toBackup(now))
        val backup = assertNotNull(BackupContent.decodeOrNull(assertIs<BackupResult.Opened>(BackupFile.open(file, sampleCode)).payload))
        assertEquals(now, backup.createdAt)
        assertEquals(entries.map { it.card.copy(id = "") }, backup.entries.map { it.card.copy(id = "") })
        assertEquals(entries.map { it.secrets.number }, backup.entries.map { it.secrets.number })
        assertEquals(entries.map { it.secrets.notes }, backup.entries.map { it.secrets.notes })
    }

    @Test
    fun `cards that do not fit into one file give no backup`() {
        val notes = "\u20B9".repeat(CardLimits.NOTES)
        val large = List(CardLimits.CARDS) {
            val entry = sampleEntry(TestCard.VISA, "Card $it")
            CardEntry(entry.card, CardSecrets(entry.secrets.number, null, null, "", notes))
        }
        assertNull(vaultOf(large).toBackup(now))
    }

    @Test
    fun `a new file counts only if it opens to exactly the same content`() {
        val payload = BackupContent(now, entries).encode()
        val file = BackupFile.create(payload, sampleCode)
        assertTrue(opensAgain(file, sampleCode, payload))
        assertFalse(opensAgain(file, RecoveryCode.generate(), payload), "other code")
        assertFalse(opensAgain(file.copyOf().also { it[200] = (it[200] + 1).toByte() }, sampleCode, payload), "changed file")
        assertFalse(opensAgain(file, sampleCode, BackupContent(now, entries.drop(1)).encode()), "other content")
        val unreadable = "{}".encodeToByteArray()
        assertFalse(opensAgain(BackupFile.create(unreadable, sampleCode), sampleCode, unreadable), "unreadable content")
    }

    @Test
    fun `a restored card joins a category that is here under other capitals`() {
        fun CardEntry.inCategory(name: String) = CardEntry(card.copy(category = name), secrets)
        val restored = vaultOf(listOf(entries[0].inCategory("Fuel"))).restore(
            backupOf(listOf(entries[1].inCategory("fuel"), entries[2].inCategory("TRAVEL"), entries[3].inCategory("Rent"))),
        )
        assertEquals(listOf("Fuel", "Travel", "Rent", "Fuel"), restored.cards.map { it.category })
    }

    @Test
    fun `a file that the vault's code does not open is never handed out`() {
        assertNull(vaultOf(entries).toBackup(now) { payload, _ -> BackupFile.create(payload, RecoveryCode.generate()) })
    }

    @Test
    fun `most unsuitable files are recognised without the code`() {
        val file = BackupFile.create(BackupContent(now, entries).encode(), sampleCode)
        assertNull(BackupFile.problemWithoutCode(file))
        fun changed(index: Int, value: Byte) = file.copyOf().also { it[index] = value }
        val bad = mapOf(
            "empty" to ByteArray(0) to BackupResult.Failed.NOT_A_BACKUP,
            "a picture" to ByteArray(5_000) { 7 } to BackupResult.Failed.NOT_A_BACKUP,
            "newer" to changed(8, 2) to BackupResult.Failed.NEWER_VERSION,
            "cut off" to file.copyOf(file.size - 1) to BackupResult.Failed.DAMAGED,
            "longer than allowed" to file.copyOf(BackupFile.MAX_FILE_LENGTH + 1) to BackupResult.Failed.DAMAGED,
            "asks for too much memory" to changed(16, 1) to BackupResult.Failed.DAMAGED,
        )
        for ((named, problem) in bad) assertEquals(problem, BackupFile.problemWithoutCode(named.second), named.first)
    }

    // Restoring into a vault that has cards

    @Test
    fun `a card with the same number is skipped and keeps everything the user changed`() {
        val mine = CardEntry(
            sampleEntry(TestCard.entries[0], "My own name").card,
            CardSecrets(TestCard.entries[0].digits, null, "999", "ME", "my notes"),
        )
        val vault = vaultOf(listOf(mine))
        assertEquals(entries.drop(1).map { it.secrets.number }, vault.missingFrom(backupOf(entries)).map { it.secrets.number })

        val restored = vault.restore(backupOf(entries))
        assertEquals(5, restored.cards.size)
        assertEquals(mine.card, restored.cards.first { it.lastFour == mine.card.lastFour })
        val kept = assertNotNull(restored.secrets(mine.card.id))
        assertEquals(listOf("999", "ME", "my notes"), listOf(kept.cvv, kept.holder, kept.notes))
        assertNull(kept.expiry)
    }

    @Test
    fun `cards with the same last four digits but another number are new`() {
        val other = "4000000000004242"
        val card = CardEntry(sampleEntry(TestCard.VISA, "Other").card, CardSecrets(other, null, null, "", ""))
        val restored = vaultOf(listOf(sampleEntry(TestCard.VISA))).restore(backupOf(listOf(card)))
        assertEquals(listOf(other, TestCard.VISA.digits), restored.cards.map { restored.secrets(it.id)?.number })
    }

    @Test
    fun `a deleted card returns to its place and its pinned state comes along`() {
        for (index in entries.indices) {
            val restored = vaultOf(entries.filterIndexed { i, _ -> i != index }).restore(backupOf(entries))
            assertEquals(entries.map { it.card.nickname }, restored.names)
            assertEquals(entries.map { it.card.pinned }, restored.cards.map { it.pinned })
        }
        assertEquals(entries.map { it.card.nickname }, vaultOf(emptyList()).restore(backupOf(entries)).names)
    }

    @Test
    fun `an order the user changed since then stays`() {
        val (a, b, c, d, e) = entries
        val restored = vaultOf(listOf(d, sampleEntry(TestCard.JCB, "Newer"), a, c)).restore(backupOf(listOf(a, b, c, d, e)))
        assertEquals(listOf("Card 3", "Card 4", "Newer", "Card 0", "Card 1", "Card 2"), restored.names)
    }

    @Test
    fun `added cards get new ids, and nothing is left to add afterwards`() {
        val vault = vaultOf(entries.take(2))
        val backup = backupOf(entries)
        val restored = vault.restore(backup)
        assertEquals(
            entries.take(2).map { it.card.id },
            restored.names.take(2).map { name -> restored.cards.first { it.nickname == name }.id },
        )
        val added = restored.cards.map { it.id } - vault.cards.map { it.id }.toSet()
        assertEquals(3, added.toSet().size)
        assertTrue(added.none { id -> entries.any { it.card.id == id } })
        assertTrue(restored.missingFrom(backup).isEmpty())
        assertEquals(restored.cards, restored.restore(backupOf(entries)).cards)
    }

    @Test
    fun `more cards than a vault can hold are refused as a whole`() {
        val numbers = List(CardLimits.CARDS) { "4${it.toString().padStart(15, '0')}" }
        fun entry(number: String) = CardEntry(
            sampleEntry(TestCard.VISA).card.copy(lastFour = number.takeLast(4)),
            CardSecrets(number, null, null, "", ""),
        )
        val almostFull = vaultOf(numbers.drop(2).map(::entry))
        val two = backupOf(numbers.take(2).map(::entry))
        val three = backupOf(numbers.take(2).map(::entry) + sampleEntry(TestCard.AMEX))
        assertTrue(almostFull.hasRoomFor(almostFull.missingFrom(two)))
        assertEquals(CardLimits.CARDS, almostFull.restore(two).cards.size)
        assertFalse(almostFull.hasRoomFor(almostFull.missingFrom(three)))
        assertFailsWith<IllegalArgumentException> { almostFull.restore(three) }
    }
}
