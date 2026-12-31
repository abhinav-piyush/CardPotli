package cardpotli.core.backup

import cardpotli.core.card.CardCategories
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardLimits
import cardpotli.core.card.LockedEntry
import cardpotli.core.card.StoredCard
import cardpotli.core.crypto.PasswordHash
import cardpotli.core.vault.Vault
import java.security.SecureRandom
import java.time.Instant

/**
 * Every card of an open vault as an encrypted backup file. The file is opened again before it is
 * handed out. Returns null if that fails or if the cards do not fit into a backup.
 */
fun Vault.toBackup(createdAt: Instant): ByteArray? = toBackup(createdAt, BackupFile::create)

internal fun Vault.toBackup(createdAt: Instant, encrypt: (payload: ByteArray, code: RecoveryCode) -> ByteArray): ByteArray? {
    val code = checkNotNull(recoveryCode())
    val payload = BackupContent(createdAt, cards.map { checkNotNull(stored(it.id)) }, categories).encode()
    try {
        if (payload.size > BackupFile.MAX_PAYLOAD_LENGTH) return null
        return encrypt(payload, code).takeIf { opensAgain(it, code, payload) }
    } finally {
        payload.fill(0)
    }
}

internal fun opensAgain(file: ByteArray, code: RecoveryCode, payload: ByteArray): Boolean {
    val opened = (BackupFile.open(file, code) as? BackupResult.Opened)?.payload ?: return false
    return (opened.contentEquals(payload) && BackupContent.decodeOrNull(opened) != null).also { opened.fill(0) }
}

/** What is wrong with a file, as far as that can be told without its recovery code. Fast. */
fun BackupFile.problemWithoutCode(file: ByteArray): BackupResult.Failed? {
    // The checks of open() with a key that cannot fit, so that they exist only once.
    val noHash = PasswordHash { _, _, settings -> ByteArray(settings.outputLength).also(SecureRandom()::nextBytes) }
    return (open(file, RecoveryCode.generate(), noHash) as? BackupResult.Failed)?.takeIf { it != BackupResult.Failed.WRONG_CODE }
}

/** The cards of a backup that are not in this vault. Needs the card secrets. */
fun Vault.missingFrom(backup: BackupContent): List<StoredCard> {
    val known = cards.map { checkNotNull(stored(it.id)) }
    return backup.entries.filter { entry -> known.none { it.isSameCardAs(entry) } }
}

/**
 * The number decides if both cards show it. The number of a locked card cannot be read here, so then it is the
 * same lock, or else the same last four digits, network and bank.
 */
private fun StoredCard.isSameCardAs(other: StoredCard): Boolean = when {
    this is CardEntry && other is CardEntry -> secrets.number == other.secrets.number
    card.lastFour != other.card.lastFour -> false
    this is LockedEntry && other is LockedEntry && locked.hasSameLockAs(other.locked) -> true
    else -> card.network == other.card.network && card.bank.equals(other.card.bank, ignoreCase = true)
}

fun Vault.hasRoomFor(added: List<StoredCard>): Boolean = cards.size + added.size <= CardLimits.CARDS

/**
 * Adds the missing cards of a backup. Cards that are already here stay exactly as they are. Each
 * added card goes below the card it followed in the backup, so a deleted card returns to its place.
 * It uses the spelling of a category that is already here, so that "Travel" and "travel" stay one.
 */
fun Vault.restore(backup: BackupContent): Vault {
    val added = missingFrom(backup)
    require(hasRoomFor(added))
    val here = cards.map { checkNotNull(stored(it.id)) }
    val names = CardCategories.all(cards, categories)
    val order = cards.toMutableList()
    var next = 0
    for (entry in backup.entries) {
        val known = here.firstOrNull { it.isSameCardAs(entry) }?.card
        if (known != null) {
            next = order.indexOf(known) + 1
        } else {
            order.add(next++, entry.card.copy(category = CardCategories.named(entry.card.category, names)))
        }
    }
    val own = categories + backup.categories.filter { new -> CardCategories.named(new, names) !in names }
    return added.fold(this) { vault, entry -> vault.save(entry) }.arrange(order).withCategories(own.take(CardLimits.OWN_CATEGORIES))
}
