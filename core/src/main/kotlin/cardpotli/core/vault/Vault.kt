package cardpotli.core.vault

import cardpotli.core.backup.ParsedCode
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardJson
import cardpotli.core.card.CardJson.objects
import cardpotli.core.card.CardKey
import cardpotli.core.card.CardLimits
import cardpotli.core.card.CardNumber
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.LockedEntry
import cardpotli.core.card.OpenedCard
import cardpotli.core.card.StoredCard
import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.crypto.Argon2id
import cardpotli.core.crypto.PasswordHash
import cardpotli.core.crypto.SealedBox
import cardpotli.core.crypto.SealedBox.Purpose
import org.json.JSONArray
import org.json.JSONObject
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

sealed interface VaultResult {
    class Opened(val vault: Vault) : VaultResult
    enum class Failed : VaultResult { WRONG_SECRET, DAMAGED }
}

/**
 * An opened vault. It never changes: every edit returns a new one, and the caller replaces the old
 * one only after [encode] is safely on disk.
 *
 * The index holds what the PIN shows. Each card's secrets are a separate record, so showing one
 * card does not decrypt the others. While a second password is set, the PIN opens the index only.
 * A card with its own lock is encrypted once more inside its record, with a key that nothing else in
 * the vault holds.
 *
 * File layout: magic (8), version (1; 2 if a card has its own lock), slot count (1), slots, record count (4), then for each
 * record its id (16), length (4) and box, then the index length (4) and box. The index box is bound
 * to every byte before it, so nothing in the file can be swapped, removed or rolled back alone.
 */
class Vault private constructor(
    private val keys: DataKeys,
    private val slots: List<Slot>,
    val cards: List<Card>,
    private val records: Map<String, ByteArray>,
    /** The categories that the user made, with or without cards. */
    val categories: List<String>,
) {
    val hasSecondPassword: Boolean get() = slots.any { it.type == SlotType.SECOND_PASSWORD }
    val canReadSecrets: Boolean get() = keys.records != null

    /** Hardware keys that this vault needs. All others can be deleted once the vault is on disk. */
    val hardwareKeyNames: Set<String> get() = slots.mapNotNull { it.hardwareKeyName }.toSet()

    /** Returns null if the second password is still needed, or if the card has its own lock. */
    fun secrets(id: String): CardSecrets? = (stored(id) as? CardEntry)?.secrets

    /** Opens a card that has its own lock. Slow on purpose. Returns null if [secret] is wrong. */
    fun openCard(id: String, secret: ByteArray): OpenedCard? = openCard(id, secret, Argon2id)

    internal fun openCard(id: String, secret: ByteArray, hash: PasswordHash): OpenedCard? {
        val entry = stored(id) as LockedEntry
        return entry.locked.open(secret, hash)?.takeIf { CardNumber.lastFour(it.secrets.number) == entry.card.lastFour }
    }

    /** The card as it is kept, still locked if it has its own lock. Returns null if the second password is still needed. */
    fun stored(id: String): StoredCard? {
        val plaintext = openRecord(records.getValue(id), id) ?: return null
        val card = cards.first { it.id == id }
        return checkNotNull(CardJson.readOrNull(plaintext) { CardJson.readStored(it, card) }).also { plaintext.fill(0) }
    }

    /** Returns null if the second password is still needed. */
    fun recoveryCode(): RecoveryCode? {
        val plaintext = openRecord(records.getValue(RECOVERY_CODE_ID), RECOVERY_CODE_ID) ?: return null
        val parsed = RecoveryCode.parse(plaintext.decodeToString())
        plaintext.fill(0)
        return (parsed as ParsedCode.Valid).code
    }

    /** Adds a card at the top, or replaces the one with the same id. With a [key] it gets, or keeps, its own lock. */
    fun save(entry: CardEntry, key: CardKey? = null): Vault {
        require(entry.card.lastFour == CardNumber.lastFour(entry.secrets.number))
        val card = entry.card.copy(lock = key?.lock)
        return save(if (key == null) CardEntry(card, entry.secrets) else LockedEntry(card, key.seal(entry.secrets)))
    }

    internal fun save(entry: StoredCard): Vault {
        val id = entry.card.id
        val changed = if (cards.any { it.id == id }) cards.map { if (it.id == id) entry.card else it } else listOf(entry.card) + cards
        require(changed.size <= CardLimits.CARDS)
        return copy(cards = changed, records = records + (id to sealRecord(checkNotNull(keys.records), entry)))
    }

    fun delete(id: String): Vault = copy(cards = cards.filter { it.id != id }, records = records - id)

    /** For a new order or pinned state. It cannot add, remove or relabel cards. */
    fun arrange(arranged: List<Card>): Vault {
        require(arranged.associate { it.id to (it.lastFour to it.lock) } == cards.associate { it.id to (it.lastFour to it.lock) })
        require(arranged.size == cards.size)
        return copy(cards = arranged)
    }

    /** Replaces the categories that the user made. */
    fun withCategories(own: List<String>): Vault {
        require(own.size <= CardLimits.OWN_CATEGORIES && own.distinctBy(String::lowercase).size == own.size)
        require(own.all { it.isNotBlank() && it.length <= CardLimits.CATEGORY })
        return Vault(keys, slots, cards, records, own)
    }

    /** Opens the secrets as well. */
    @Throws(HardwareKeyException::class)
    fun openWithSecondPassword(password: ByteArray, hardware: HardwareKeys): VaultResult =
        openWithSecondPassword(password, hardware, Argon2id)

    internal fun openWithSecondPassword(password: ByteArray, hardware: HardwareKeys, hash: PasswordHash): VaultResult {
        val opened = slots.single { it.type == SlotType.SECOND_PASSWORD }.open(password, hardware, hash)
            ?: return VaultResult.Failed.WRONG_SECRET
        val vault = Vault(DataKeys(keys.index, opened.records), slots, cards, records, categories)
        return if (vault.recordsAreReadable()) VaultResult.Opened(vault) else VaultResult.Failed.DAMAGED
    }

    /** Forgets the key to the secrets, if a second password protects them. */
    fun closeSecrets(): Vault {
        if (!hasSecondPassword) return this
        keys.records?.fill(0)
        return Vault(DataKeys(keys.index, null), slots, cards, records, categories)
    }

    /**
     * Replaces every key and re-encrypts every card. Used whenever the PIN, second password or
     * recovery code changes, so an old copy of the file with an old secret shows nothing new.
     */
    @Throws(HardwareKeyException::class)
    fun rekey(
        pin: ByteArray,
        secondPassword: ByteArray?,
        hardware: HardwareKeys,
        code: RecoveryCode = checkNotNull(recoveryCode()),
        settings: Argon2Settings = Argon2Settings.STANDARD,
    ): Vault = rekey(pin, secondPassword, hardware, code, settings, Argon2id)

    internal fun rekey(
        pin: ByteArray,
        secondPassword: ByteArray?,
        hardware: HardwareKeys,
        code: RecoveryCode,
        settings: Argon2Settings,
        hash: PasswordHash,
    ): Vault {
        val entries = cards.map { checkNotNull(stored(it.id)) }
        return build(entries, pin, secondPassword, code, hardware, settings, hash, categories)
    }

    fun encode(): ByteArray {
        val sealed = records.entries.sumOf { 20 + it.value.size }
        val slotBytes = slots.map(Slot::encode)
        val before = ByteBuffer.allocate(14 + slotBytes.sumOf { it.size } + sealed)
            .put(magic).put(if (cards.any { it.lock != null }) VERSION_LOCKS else VERSION).put(slots.size.toByte())
        slotBytes.forEach(before::put)
        before.putInt(records.size)
        for ((id, box) in records) before.put(id.hexToByteArray()).putInt(box.size).put(box)
        val list = JSONArray(cards.map { CardJson.write(it).put("id", it.id).put("lastFour", it.lastFour) })
        val plaintext =
            JSONObject().put("cards", list).put("categories", CardJson.writeCategories(categories)).toString().encodeToByteArray()
        val index = SealedBox.seal(checkNotNull(keys.index), Purpose.INDEX, before.array(), plaintext)
        plaintext.fill(0)
        val file = ByteBuffer.allocate(before.capacity() + 4 + index.size)
            .put(before.array()).putInt(index.size).put(index).array()
        // Losing cards is the worst thing this app can do, so no file leaves here without being read back.
        val readBack = checkNotNull(Layout.decodeOrNull(file)).openIndex(keys)
        check(readBack == Index(cards, categories) && recordsAreReadable() && !keys.isWiped) { "The new vault file does not open" }
        return file
    }

    /** Overwrites the keys. The vault and every copy made from it are unusable afterwards. */
    fun close() = keys.wipe()

    override fun toString() = "Vault(hidden)"

    private fun copy(cards: List<Card>, records: Map<String, ByteArray> = this.records) = Vault(keys, slots, cards, records, categories)

    private fun openRecord(box: ByteArray, id: String): ByteArray? {
        val key = keys.records ?: return null
        return checkNotNull(SealedBox.open(key, Purpose.RECORD, id.encodeToByteArray(), box)) { "Record does not open" }
    }

    /** Also checks that a card is locked if, and only if, the index says so. */
    private fun recordsAreReadable(): Boolean = keys.records == null || records.all { (id, box) ->
        val plaintext = SealedBox.open(keys.records, Purpose.RECORD, id.encodeToByteArray(), box) ?: return@all false
        val card = cards.firstOrNull { it.id == id }
        (card == null || CardJson.readOrNull(plaintext) { CardJson.readStored(it, card) } != null).also { plaintext.fill(0) }
    }

    /** What the PIN shows. */
    private data class Index(val cards: List<Card>, val categories: List<String>)

    companion object {
        private const val VERSION: Byte = 1

        /** An app from before the card locks must refuse the file instead of failing on a card. */
        private const val VERSION_LOCKS: Byte = 2
        private const val ID_BYTES = 16
        private val magic = "CRDPVALT".encodeToByteArray()
        private val RECOVERY_CODE_ID = "0".repeat(ID_BYTES * 2)

        /** Every slot needs one hardware key and takes about as long as one unlock. */
        @Throws(HardwareKeyException::class)
        fun create(
            pin: ByteArray,
            code: RecoveryCode,
            hardware: HardwareKeys,
            entries: List<StoredCard> = emptyList(),
            settings: Argon2Settings = Argon2Settings.STANDARD,
            categories: List<String> = emptyList(),
        ): Vault = build(entries, pin, null, code, hardware, settings, Argon2id, categories)

        @Throws(HardwareKeyException::class)
        fun openWithPin(file: ByteArray, pin: ByteArray, hardware: HardwareKeys): VaultResult =
            open(file, SlotType.PIN, pin, hardware, Argon2id)

        /** Works without the hardware keys. The caller must then set a new PIN with [rekey]. */
        fun openWithRecoveryCode(file: ByteArray, code: RecoveryCode): VaultResult {
            val secret = code.secret()
            return open(file, SlotType.RECOVERY_CODE, secret, NoHardware, Argon2id).also { secret.fill(0) }
        }

        internal fun build(
            entries: List<StoredCard>,
            pin: ByteArray,
            secondPassword: ByteArray?,
            code: RecoveryCode,
            hardware: HardwareKeys,
            settings: Argon2Settings,
            hash: PasswordHash,
            categories: List<String> = emptyList(),
        ): Vault {
            val keys = DataKeys.random()
            val recordsKey = checkNotNull(keys.records)
            fun slot(type: SlotType, secret: ByteArray, held: DataKeys, with: Argon2Settings = settings) =
                Slot.create(type, secret, held, with, hardware, hash)
            val codeSecret = code.secret()
            val slots = buildList {
                if (secondPassword == null) {
                    add(slot(SlotType.PIN, pin, keys))
                } else {
                    add(slot(SlotType.PIN, pin, DataKeys(keys.index, null)))
                    add(slot(SlotType.SECOND_PASSWORD, secondPassword, DataKeys(null, keys.records)))
                }
                add(slot(SlotType.RECOVERY_CODE, codeSecret, keys, Argon2Settings.STANDARD))
            }
            codeSecret.fill(0)
            val codeBox = SealedBox.seal(
                recordsKey,
                Purpose.RECORD,
                RECOVERY_CODE_ID.encodeToByteArray(),
                code.display().encodeToByteArray(),
            )
            val records = entries.associate { it.card.id to sealRecord(recordsKey, it) }
            return Vault(keys, slots, entries.map { it.card }, records + (RECOVERY_CODE_ID to codeBox), categories)
        }

        internal fun open(file: ByteArray, type: SlotType, secret: ByteArray, hardware: HardwareKeys, hash: PasswordHash): VaultResult {
            val layout = Layout.decodeOrNull(file) ?: return VaultResult.Failed.DAMAGED
            val slot = layout.slots.singleOrNull { it.type == type } ?: return VaultResult.Failed.DAMAGED
            val keys = slot.open(secret, hardware, hash) ?: return VaultResult.Failed.WRONG_SECRET
            val index = layout.openIndex(keys)
            if (index != null) {
                val vault = Vault(keys, layout.slots, index.cards, layout.records, index.categories)
                val expected = index.cards.map { it.id }.toSet() + RECOVERY_CODE_ID
                if (layout.records.keys == expected && vault.recordsAreReadable()) return VaultResult.Opened(vault)
            }
            keys.wipe()
            return VaultResult.Failed.DAMAGED
        }

        private fun sealRecord(key: ByteArray, entry: StoredCard): ByteArray {
            val json = when (entry) {
                is CardEntry -> CardJson.write(entry.secrets)
                is LockedEntry -> CardJson.write(entry.locked)
            }
            val plaintext = json.toString().encodeToByteArray()
            return SealedBox.seal(key, Purpose.RECORD, entry.card.id.encodeToByteArray(), plaintext).also { plaintext.fill(0) }
        }

        private fun readIndex(json: JSONObject) = Index(
            json.getJSONArray("cards").objects().map { CardJson.readCard(it, it.getString("id"), it.getString("lastFour")) },
            CardJson.readCategories(json),
        )
    }

    private object NoHardware : HardwareKeys {
        override fun create(name: String) = error("Not used by the recovery code")
        override fun hmac(name: String, input: ByteArray) = error("Not used by the recovery code")
    }

    private class Layout(val slots: List<Slot>, val records: Map<String, ByteArray>, val beforeIndex: ByteArray, val index: ByteArray) {
        fun openIndex(keys: DataKeys): Index? = keys.index
            ?.let { SealedBox.open(it, Purpose.INDEX, beforeIndex, index) }
            ?.let { CardJson.readOrNull(it, ::readIndex) }

        companion object {
            private const val MAX_BOX = 1024 * 1024

            fun decodeOrNull(file: ByteArray): Layout? = try {
                val source = ByteBuffer.wrap(file)
                require(source.bytes(magic.size).contentEquals(magic) && source.get() in VERSION..VERSION_LOCKS)
                val slots = List(source.get().toInt().also { require(it in 2..3) }) { Slot.decode(source) }
                require(slots.distinctBy { it.type }.size == slots.size)
                val count = source.getInt().also { require(it in 1..CardLimits.CARDS + 1) }
                val records = List(count) { source.bytes(ID_BYTES).toHexString() to source.box() }.toMap()
                require(records.size == count)
                val beforeIndex = file.copyOf(source.position())
                val index = source.box()
                require(!source.hasRemaining())
                Layout(slots, records, beforeIndex, index)
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: BufferUnderflowException) {
                null
            }

            private fun ByteBuffer.bytes(count: Int) = ByteArray(count).also(::get)

            private fun ByteBuffer.box(): ByteArray {
                val length = getInt()
                require(length in SealedBox.OVERHEAD..MAX_BOX && length <= remaining())
                return bytes(length)
            }
        }
    }
}
