package cardpotli.core.vault

import cardpotli.core.FakeHardwareKeys
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardLimits
import cardpotli.core.card.TestCard
import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.crypto.PasswordHash
import cardpotli.core.fastHash
import cardpotli.core.sampleCode
import cardpotli.core.sampleEntry
import cardpotli.core.vault.VaultResult.Failed.DAMAGED
import cardpotli.core.vault.VaultResult.Failed.WRONG_SECRET
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VaultTest {
    private val pin = "274951".encodeToByteArray()
    private val password = "tea4two".encodeToByteArray()
    private val hardware = FakeHardwareKeys()
    private val travel = sampleEntry(TestCard.entries[0], "Travel")
    private val fuel = sampleEntry(TestCard.entries[1], "Fuel")
    private val mustNotRun = PasswordHash { _, _, _ -> error("The password hash ran on a file that breaks the limits") }

    private fun newVault(secondPassword: ByteArray? = null, settings: Argon2Settings = Argon2Settings.STANDARD) =
        Vault.build(listOf(travel, fuel), pin, secondPassword, sampleCode, hardware, settings, fastHash)

    private fun open(file: ByteArray, type: SlotType, secret: ByteArray, hash: PasswordHash = fastHash) =
        Vault.open(file, type, secret, hardware, hash)

    private fun opened(file: ByteArray, type: SlotType = SlotType.PIN, secret: ByteArray = pin) =
        assertIs<VaultResult.Opened>(open(file, type, secret)).vault

    private fun Vault.withPassword(secret: ByteArray) = openWithSecondPassword(secret, hardware, fastHash)

    // Real Argon2id through the functions the app calls

    @Test
    fun `the app's own path works from first PIN to recovery`() {
        val file = Vault.create(pin, sampleCode, hardware).save(travel).encode()
        val vault = assertIs<VaultResult.Opened>(Vault.openWithPin(file, pin, hardware)).vault
        assertEquals(travel.secrets.number, assertNotNull(vault.secrets(travel.card.id)).number)
        assertEquals(WRONG_SECRET, Vault.openWithPin(file, "274952".encodeToByteArray(), hardware))

        // The phone loses its hardware key, for example after a system update.
        hardware.keys.clear()
        assertTrue(assertFailsWith<HardwareKeyException> { Vault.openWithPin(file, pin, hardware) }.lost)
        assertEquals(WRONG_SECRET, Vault.openWithRecoveryCode(file, RecoveryCode.generate()))
        val recovered = assertIs<VaultResult.Opened>(Vault.openWithRecoveryCode(file, sampleCode)).vault
        val repaired = recovered.rekey("830264".encodeToByteArray(), null, hardware).encode()
        val again = assertIs<VaultResult.Opened>(Vault.openWithPin(repaired, "830264".encodeToByteArray(), hardware)).vault
        assertEquals(listOf(travel.card), again.cards)
    }

    // Cards

    @Test
    fun `cards can be added, changed, arranged and deleted`() {
        val amex = sampleEntry(TestCard.entries[2], "Amex")
        var vault = opened(newVault().save(amex).encode())
        assertEquals(listOf("Amex", "Travel", "Fuel"), vault.cards.map { it.nickname })

        vault = opened(vault.save(sampleEntry(TestCard.entries[3], "Trips", id = travel.card.id)).encode())
        assertEquals(listOf("Amex", "Trips", "Fuel"), vault.cards.map { it.nickname })
        assertEquals(TestCard.entries[3].digits, vault.secrets(travel.card.id)?.number)

        vault = opened(vault.arrange(vault.cards.reversed().map { it.copy(pinned = true) }).encode())
        assertEquals(listOf("Fuel", "Trips", "Amex"), vault.cards.map { it.nickname })
        assertTrue(vault.cards.all { it.pinned })

        vault = opened(vault.delete(travel.card.id).encode())
        assertEquals(listOf("Fuel", "Amex"), vault.cards.map { it.nickname })
        assertTrue(vault.recoveryCode()!!.sameAs(sampleCode))
    }

    @Test
    fun `editing leaves the older vault as it was`() {
        val before = newVault()
        before.save(sampleEntry(TestCard.entries[2]))
        before.delete(travel.card.id)
        assertEquals(listOf(travel.card, fuel.card), before.cards)
        assertNotNull(before.secrets(travel.card.id))
    }

    @Test
    fun `arranging cannot drop, add, repeat or relabel a card`() {
        val vault = newVault()
        val (first, second) = vault.cards
        for (cards in listOf(
            listOf(first),
            listOf(first, second, second),
            listOf(first, first),
            listOf(first, second.copy(id = Card.newId())),
            listOf(first, second.copy(lastFour = "0000")),
        )) {
            assertFailsWith<IllegalArgumentException> { vault.arrange(cards) }
        }
    }

    @Test
    fun `the largest vault opens and one more card is refused`() {
        val entries = List(CardLimits.CARDS) { sampleEntry(TestCard.entries[it % TestCard.entries.size]) }
        val full = Vault.build(entries, pin, null, sampleCode, hardware, Argon2Settings.STANDARD, fastHash)
        assertEquals(CardLimits.CARDS, opened(full.encode()).cards.size)
        assertFailsWith<IllegalArgumentException> { full.save(sampleEntry(TestCard.entries[0])) }
    }

    // Who can open what

    @Test
    fun `the PIN opens everything while there is no second password`() {
        val vault = opened(newVault().encode())
        assertFalse(vault.hasSecondPassword)
        assertTrue(vault.canReadSecrets)
        assertEquals(travel.secrets.number, vault.secrets(travel.card.id)?.number)
    }

    @Test
    fun `with a second password the PIN alone reads no secrets`() {
        val vault = opened(newVault(password).encode())
        assertTrue(vault.hasSecondPassword)
        assertFalse(vault.canReadSecrets)
        assertEquals(listOf(travel.card, fuel.card), vault.cards)
        assertNull(vault.secrets(travel.card.id))
        assertNull(vault.recoveryCode())
        assertFailsWith<IllegalStateException> { vault.save(travel) }

        assertEquals(WRONG_SECRET, vault.withPassword("tea4twa".encodeToByteArray()))
        assertEquals(WRONG_SECRET, vault.withPassword(pin))
        val full = assertIs<VaultResult.Opened>(vault.withPassword(password)).vault
        assertEquals(travel.secrets.cvv, full.secrets(travel.card.id)?.cvv)
        assertNull(full.closeSecrets().secrets(travel.card.id))
    }

    @Test
    fun `with a second password the PIN can still arrange and delete cards`() {
        val vault = opened(newVault(password).encode())
        val changed = opened(vault.arrange(vault.cards.reversed()).delete(travel.card.id).encode())
        assertEquals(listOf(fuel.card), changed.cards)
        val full = assertIs<VaultResult.Opened>(changed.withPassword(password)).vault
        assertEquals(fuel.secrets.number, full.secrets(fuel.card.id)?.number)
    }

    @Test
    fun `the recovery code opens everything without the hardware`() {
        val file = newVault(password).encode()
        hardware.keys.clear()
        val vault = opened(file, SlotType.RECOVERY_CODE, sampleCode.secret())
        assertEquals(fuel.secrets.number, vault.secrets(fuel.card.id)?.number)
    }

    @Test
    fun `every PIN guess needs the hardware key`() {
        val file = newVault().encode()
        val before = hardware.calls
        repeat(3) { open(file, SlotType.PIN, "00000$it".encodeToByteArray()) }
        assertEquals(before + 3, hardware.calls)
        // A copied file with the right PIN but another phone's key stays closed.
        hardware.keys.values.forEach { it[0] = (it[0] + 1).toByte() }
        assertEquals(WRONG_SECRET, open(file, SlotType.PIN, pin))
    }

    @Test
    fun `the PIN still matters if the chip returns the same answer every time`() {
        val brokenChip = object : HardwareKeys {
            override fun create(name: String) = Unit
            override fun hmac(name: String, input: ByteArray) = ByteArray(32)
        }
        val file = Vault.build(listOf(travel), pin, null, sampleCode, brokenChip, Argon2Settings.STANDARD, fastHash).encode()
        assertIs<VaultResult.Opened>(Vault.open(file, SlotType.PIN, pin, brokenChip, fastHash))
        assertEquals(WRONG_SECRET, Vault.open(file, SlotType.PIN, "274952".encodeToByteArray(), brokenChip, fastHash))
    }

    // Changing secrets

    @Test
    fun `changing the PIN replaces every key`() {
        val old = newVault()
        val new = old.rekey("830264".encodeToByteArray(), password, hardware, sampleCode, Argon2Settings.STANDARD, fastHash)
        assertTrue(old.hardwareKeyNames.intersect(new.hardwareKeyNames).isEmpty())
        assertEquals(1, old.hardwareKeyNames.size)
        assertEquals(2, new.hardwareKeyNames.size)
        assertEquals(old.cards, new.cards)

        val file = new.encode()
        assertEquals(WRONG_SECRET, open(file, SlotType.PIN, pin))
        // Once the old hardware key is deleted, an old copy of the file no longer opens with the old PIN.
        hardware.keys.keys.retainAll(new.hardwareKeyNames)
        assertFailsWith<HardwareKeyException> { open(old.encode(), SlotType.PIN, pin) }
    }

    @Test
    fun `rekey is refused while the secrets are locked`() {
        val vault = opened(newVault(password).encode())
        assertFailsWith<IllegalStateException> {
            vault.rekey(pin, null, hardware, sampleCode, Argon2Settings.STANDARD, fastHash)
        }
    }

    // The file

    @Test
    fun `no card data is readable in the file`() {
        val text = newVault().encode().toString(Charsets.ISO_8859_1)
        for (word in listOf("Travel", "Test Bank", "VISA", "nickname", travel.secrets.number, travel.card.lastFour + "\"", "A TESTER")) {
            assertFalse(text.contains(word), word)
        }
    }

    @Test
    fun `two saves of the same vault use different keys`() {
        val vault = newVault()
        val (a, b) = List(2) { vault.encode() }
        assertEquals(a.size, b.size)
        assertFalse(a.takeLast(200) == b.takeLast(200))
    }

    @Test
    fun `changing any byte is caught`() {
        val file = newVault(password).encode()
        for (index in file.indices) {
            for (flip in listOf(0x01, 0x80)) {
                val changed = file.copyOf().also { it[index] = (it[index].toInt() xor flip).toByte() }
                val result = try {
                    open(changed, SlotType.PIN, pin)
                } catch (_: HardwareKeyException) {
                    WRONG_SECRET // the name of the hardware key was changed
                }
                assertIs<VaultResult.Failed>(result, "byte $index")
            }
        }
    }

    @Test
    fun `a file cut at any length or with extra bytes is refused before the password hash`() {
        val file = newVault().encode()
        for (length in file.indices) assertEquals(DAMAGED, open(file.copyOf(length), SlotType.PIN, pin, mustNotRun), "length $length")
        assertEquals(DAMAGED, open(file + 0, SlotType.PIN, pin, mustNotRun))
    }

    @Test
    fun `limits are checked before the password hash`() {
        val file = newVault().encode()
        val slot = 10
        fun with(offset: Int, value: Int) = file.copyOf().also { ByteBuffer.wrap(it).putInt(slot + offset, value) }
        val bad = listOf(19_455, 262_145, -1, Int.MAX_VALUE).map { with(4, it) } +
            listOf(1, 17, -1, Int.MAX_VALUE).map { with(8, it) } +
            listOf(31, 262_145, -1, Int.MAX_VALUE).map { with(12, it) } +
            listOf(0, 9, 255).map { lanes -> file.copyOf().also { it[slot + 2] = lanes.toByte() } }
        for (changed in bad) assertEquals(DAMAGED, open(changed, SlotType.PIN, pin, mustNotRun))
        for (settings in listOf(Argon2Settings(19_456, 2, 1), Argon2Settings(262_144, 16, 8, 262_144))) {
            opened(newVault(settings = settings).encode())
        }
    }

    @Test
    fun `an old record cannot be put back into a newer file`() {
        val old = newVault()
        val new = old.save(sampleEntry(TestCard.entries[3], "Travel", id = travel.card.id))
        val (oldFile, newFile) = listOf(old.encode(), new.encode())
        val id = travel.card.id.hexToByteArray()
        fun recordAt(file: ByteArray) = (0..file.size - 16).first { file.copyOfRange(it, it + 16).contentEquals(id) }
        val (from, to) = listOf(recordAt(oldFile), recordAt(newFile))
        val length = 20 + ByteBuffer.wrap(oldFile).getInt(from + 16)
        val newLength = 20 + ByteBuffer.wrap(newFile).getInt(to + 16)
        val mixed = newFile.copyOf(to) + oldFile.copyOfRange(from, from + length) + newFile.copyOfRange(to + newLength, newFile.size)
        assertNotEquals(newFile.toList(), mixed.toList())
        assertEquals(DAMAGED, open(mixed, SlotType.PIN, pin))
        // The same surgery with the right record gives a working file, so the test above is fair.
        assertContentEquals(newFile, newFile.copyOf(to) + newFile.copyOfRange(to, newFile.size))
    }

    @Test
    fun `closing the vault wipes its keys`() {
        val vault = newVault()
        vault.close()
        assertFailsWith<IllegalStateException> { vault.secrets(travel.card.id) }
        assertFailsWith<IllegalStateException>("a file locked with wiped keys would lose every card") { vault.encode() }
        assertEquals("Vault(hidden)", vault.toString())

        val openedWithPinOnly = opened(newVault(password).encode())
        openedWithPinOnly.close()
        assertFailsWith<IllegalStateException> { openedWithPinOnly.encode() }
    }
}
