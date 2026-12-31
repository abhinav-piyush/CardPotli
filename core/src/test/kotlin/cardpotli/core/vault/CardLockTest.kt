package cardpotli.core.vault

import cardpotli.core.FakeHardwareKeys
import cardpotli.core.backup.BackupContent
import cardpotli.core.backup.BackupFile
import cardpotli.core.backup.BackupResult
import cardpotli.core.backup.missingFrom
import cardpotli.core.backup.restore
import cardpotli.core.backup.toBackup
import cardpotli.core.card.Card
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardKey
import cardpotli.core.card.CardLock
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.LockedEntry
import cardpotli.core.card.LockedSecrets
import cardpotli.core.card.StoredCard
import cardpotli.core.card.TestCard
import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.crypto.PasswordHash
import cardpotli.core.fastHash
import cardpotli.core.sampleCode
import cardpotli.core.sampleEntry
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardLockTest {
    private val pin = "274951".encodeToByteArray()
    private val password = "tea4two".encodeToByteArray()
    private val cardPin = "830264".encodeToByteArray()
    private val hardware = FakeHardwareKeys()
    private val open = sampleEntry(TestCard.entries[0], "Travel")
    private val gold = sampleEntry(TestCard.entries[1], "Gold")
    private val now = Instant.parse("2026-12-31T10:15:30Z")

    private fun key(secret: ByteArray = cardPin, lock: CardLock = CardLock.PIN) = CardKey.create(lock, secret, fastHash)

    private fun vault(secondPassword: ByteArray? = null, entries: List<StoredCard> = listOf(open, gold)) =
        Vault.build(entries, pin, secondPassword, sampleCode, hardware, Argon2Settings.STANDARD, fastHash)

    private fun reopened(vault: Vault, type: SlotType = SlotType.PIN, secret: ByteArray = pin) =
        assertIs<VaultResult.Opened>(Vault.open(vault.encode(), type, secret, hardware, fastHash)).vault

    private fun Vault.unlock(secret: ByteArray = cardPin) = openCard(gold.card.id, secret, fastHash)

    private val Vault.goldCard get() = cards.first { it.nickname == "Gold" }

    private fun reread(content: BackupContent) = assertNotNull(BackupContent.decodeOrNull(content.encode()))

    @Test
    fun `the app's own path locks and opens a card with real Argon2id`() {
        val locked = vault().save(gold, CardKey.create(CardLock.PASSWORD, password))
        assertEquals(CardLock.PASSWORD, locked.goldCard.lock)
        assertNull(locked.openCard(gold.card.id, "tea4twa".encodeToByteArray()))
        assertEquals(gold.secrets.number, assertNotNull(locked.openCard(gold.card.id, password)).secrets.number)
    }

    @Test
    fun `neither the app PIN nor the recovery code opens a locked card`() {
        val locked = vault().save(gold, key())
        val all = listOf(SlotType.PIN to pin, SlotType.RECOVERY_CODE to sampleCode.secret())
        for ((type, secret) in all) {
            val vault = reopened(locked, type, secret)
            assertEquals(open.secrets.number, vault.secrets(open.card.id)?.number, "$type")
            assertNull(vault.secrets(gold.card.id), "$type")
            assertNull(vault.unlock(secret), "$type")
            assertNull(vault.unlock("830265".encodeToByteArray()), "$type")
            assertEquals(gold.secrets.number, vault.unlock()?.secrets?.number, "$type")
        }
    }

    @Test
    fun `an opened vault holds nothing readable of a locked card`() {
        val stored = assertIs<LockedEntry>(vault().save(gold, key()).stored(gold.card.id))
        val text = stored.locked.bytes.decodeToString()
        for (secret in listOf(gold.secrets.number, gold.secrets.holder, "123", "2029", "Lounge")) assertFalse(secret in text)
    }

    @Test
    fun `an opened card is saved again without asking, and loses its lock without a key`() {
        val locked = reopened(vault().save(gold, key()))
        val opened = assertNotNull(locked.unlock())
        val noted = CardSecrets(gold.secrets.number, null, "999", "ME", "new notes")
        val edited = reopened(locked.save(CardEntry(locked.goldCard.copy(bank = "Other Bank"), noted), opened.key))
        assertEquals("Other Bank" to CardLock.PIN, edited.goldCard.bank to edited.goldCard.lock)
        assertEquals("new notes", edited.unlock()?.secrets?.notes)

        val free = reopened(edited.save(CardEntry(edited.goldCard, noted)))
        assertNull(free.goldCard.lock)
        assertEquals("999", free.secrets(gold.card.id)?.cvv)
        assertFailsWith<ClassCastException> { free.unlock() }
    }

    @Test
    fun `a new PIN and a second password leave the lock as it is`() {
        val newPin = "604417".encodeToByteArray()
        val locked = vault().save(gold, key())
        val changed = locked.rekey(newPin, password, hardware, sampleCode, Argon2Settings.STANDARD, fastHash)
        val listOnly = reopened(changed, secret = newPin)
        assertEquals(CardLock.PIN, listOnly.goldCard.lock)
        assertNull(listOnly.stored(gold.card.id))
        val full = assertIs<VaultResult.Opened>(listOnly.openWithSecondPassword(password, hardware, fastHash)).vault
        assertNull(full.secrets(gold.card.id))
        assertEquals(gold.secrets.number, full.unlock()?.secrets?.number)
    }

    @Test
    fun `a wiped key saves nothing`() {
        val used = key().also { it.wipe() }
        assertFailsWith<IllegalStateException> { vault().save(gold, used) }
    }

    @Test
    fun `an app from before the locks refuses a vault with a locked card and reads all others`() {
        val version = 8
        assertEquals(1, vault().encode()[version])
        val locked = vault().save(gold, key())
        assertEquals(2, locked.encode()[version])
        assertEquals(1, locked.delete(gold.card.id).encode()[version])
        assertEquals(1, locked.save(gold).encode()[version])
    }

    @Test
    fun `any change of the locked part is noticed`() {
        val locked = assertIs<LockedEntry>(vault().save(gold, key()).stored(gold.card.id)).locked
        for (index in locked.bytes.indices) {
            val changed = locked.bytes.copyOf().also { it[index] = (it[index] + 1).toByte() }
            assertNull(LockedSecrets.ofOrNull(changed)?.open(cardPin, fastHash), "byte $index")
        }
    }

    @Test
    fun `a file cannot ask for more memory than the limits allow`() {
        val bytes = assertIs<LockedEntry>(vault().save(gold, key()).stored(gold.card.id)).locked.bytes
        fun changed(index: Int, value: Int) = bytes.copyOf().also { it[index] = value.toByte() }
        assertNotNull(LockedSecrets.ofOrNull(bytes))
        for (bad in listOf(
            changed(0, 2),
            changed(0, -1),
            changed(1, 0),
            changed(1, 9),
            changed(2, 1),
            changed(4, 1),
            changed(8, 1),
            changed(11, 1),
        )) {
            assertNull(LockedSecrets.ofOrNull(bad))
        }
        assertNull(LockedSecrets.ofOrNull(bytes.copyOf(60)))
    }

    // Backups

    @Test
    fun `the sample made by the separate Python program opens with real Argon2id`() {
        val sample = checkNotNull(javaClass.getResource("/backup-locked-card.cardpotli")).readBytes()
        val opened = assertIs<BackupResult.Opened>(BackupFile.open(sample, sampleCode))
        val content = assertNotNull(BackupContent.decodeOrNull(opened.payload))
        assertEquals(listOf("Fuel"), content.categories)
        val vault = Vault.create(pin, sampleCode, hardware, content.entries)
        val card = vault.goldCard
        assertEquals(CardLock.PIN to "4242", card.lock to card.lastFour)
        assertNull(vault.openCard(card.id, pin))
        val secrets = assertNotNull(vault.openCard(card.id, cardPin)).secrets
        assertEquals(
            listOf("4242424242424242", "123", "A TESTER", "\u20B9"),
            listOf(secrets.number, secrets.cvv, secrets.holder, secrets.notes),
        )
    }

    @Test
    fun `a backup carries the lock to another phone`() {
        val file = assertNotNull(vault().save(gold, key()).toBackup(now))
        val content = assertNotNull(BackupContent.decodeOrNull(assertIs<BackupResult.Opened>(BackupFile.open(file, sampleCode)).payload))
        assertFalse(gold.secrets.number in content.encode().decodeToString())
        val other = Vault.build(content.entries, pin, null, sampleCode, FakeHardwareKeys(), Argon2Settings.STANDARD, fastHash)
        assertEquals(gold.card.copy(id = "", lock = CardLock.PIN), other.goldCard.copy(id = ""))
        assertNull(other.secrets(other.goldCard.id))
        assertNull(other.openCard(other.goldCard.id, pin, fastHash))
        assertEquals(gold.secrets.notes, other.openCard(other.goldCard.id, cardPin, fastHash)?.secrets?.notes)
    }

    @Test
    fun `restoring knows a locked card again`() {
        val locked = vault().save(gold, key())
        val withLock = reread(BackupContent(now, locked.cards.map { locked.stored(it.id)!! }))
        val without = reread(BackupContent(now, listOf(open, gold)))
        // Locked in both, and edited since: it still has the same lock.
        val edited = locked.save(CardEntry(locked.goldCard.copy(bank = "Renamed"), gold.secrets), locked.unlock()!!.key)
        assertTrue(edited.missingFrom(withLock).isEmpty())
        // Locked only here, or only in the backup: the bank, the network and the last four digits are the same.
        assertTrue(locked.missingFrom(without).isEmpty())
        assertTrue(vault().missingFrom(withLock).isEmpty())
        assertEquals(CardLock.PIN, locked.restore(without).goldCard.lock)
        assertNull(vault().restore(withLock).goldCard.lock)
        // Another bank: it could be another card, and a card too many is better than one too few.
        val elsewhere = reread(BackupContent(now, listOf(CardEntry(gold.card.copy(bank = "Other Bank"), gold.secrets))))
        assertEquals(1, locked.missingFrom(elsewhere).size)

        val deleted = locked.delete(gold.card.id).restore(withLock)
        assertEquals(gold.secrets.number, deleted.openCard(deleted.goldCard.id, cardPin, fastHash)?.secrets?.number)
    }

    @Test
    fun `only content that an older app cannot read gets a higher number`() {
        fun schema(content: BackupContent) = Regex("\"schemaVersion\":(\\d+)").find(content.encode().decodeToString())?.groupValues?.get(1)
        val locked = vault().save(gold, key())
        assertEquals("1", schema(BackupContent(now, listOf(open, gold))))
        assertEquals("2", schema(BackupContent(now, locked.cards.map { locked.stored(it.id)!! })))
        val newer = """{"schemaVersion":3,"createdAt":"2026-12-30T10:15:30Z","cards":[]}""".encodeToByteArray()
        assertTrue(BackupContent.needsNewerApp(newer))
        assertNull(BackupContent.decodeOrNull(newer))
        assertFalse(BackupContent.needsNewerApp("{}".encodeToByteArray()))
        assertFalse(BackupContent.needsNewerApp(BackupContent(now, listOf(open)).encode()))
    }

    @Test
    fun `a locked card with invalid fields is refused`() {
        val locked = vault().save(gold, key())
        val text = BackupContent(now, listOf(locked.stored(gold.card.id)!!)).encode().decodeToString()
        fun read(json: String) = BackupContent.decodeOrNull(json.encodeToByteArray())
        assertNotNull(read(text))
        val bad = mapOf(
            "unknown lock" to text.replace("\"PIN\"", "\"FACE\""),
            "other lock" to text.replace("\"PIN\"", "\"PASSWORD\""),
            "not Base64" to text.replace("\"locked\":\"", "\"locked\":\"*"),
            "nothing locked" to text.replace("\"locked\"", "\"other\""),
            "last four are letters" to text.replace(gold.card.lastFour, "12a4"),
            "last four missing" to text.replace("\"lastFour\"", "\"other\""),
        )
        for ((name, json) in bad) assertNull(read(json), name)
        // Not a mistake that can be seen without the card's PIN. The card then does not open, instead of showing another number.
        val swapped = vault(entries = assertNotNull(read(text.replace(gold.card.lastFour, "0000"))).entries)
        assertNull(swapped.openCard(swapped.goldCard.id, cardPin, fastHash))
    }

    // Own categories

    @Test
    fun `own categories stay without cards and travel with backups`() {
        val own = listOf("Rent", "Kids")
        val saved = reopened(vault().withCategories(own))
        assertEquals(own, saved.categories)
        assertEquals(own, saved.save(gold, key()).delete(open.card.id).arrange(listOf(saved.goldCard.copy(lock = CardLock.PIN))).categories)
        assertEquals(own, saved.rekey(pin, password, hardware, sampleCode, Argon2Settings.STANDARD, fastHash).categories)
        val content = reread(BackupContent(now, emptyList(), own))
        assertEquals(own, content.categories)
        val restored = vault().withCategories(listOf("rent")).restore(content)
        assertEquals(listOf("rent", "Kids"), restored.categories)
        assertEquals(emptyList(), reread(BackupContent(now, listOf(open))).categories)
    }

    @Test
    fun `own categories without a name, too long or twice are refused`() {
        for (names in listOf(listOf(" "), listOf("x".repeat(25)), listOf("Rent", "rent"), List(51) { "C$it" })) {
            assertFailsWith<IllegalArgumentException> { vault().withCategories(names) }
        }
    }

    @Test
    fun `the hash gets exactly the secret and the settings of the file`() {
        var seen: Pair<ByteArray, Argon2Settings>? = null
        val spy = PasswordHash { secret, salt, settings -> fastHash.derive(secret, salt, settings).also { seen = secret to settings } }
        assertNotNull(vault().save(gold, key()).openCard(gold.card.id, cardPin, spy))
        assertContentEquals(cardPin, assertNotNull(seen).first)
        assertEquals(Argon2Settings.STANDARD, seen.second)
        assertEquals(Card.newId().length, gold.card.id.length)
    }
}
