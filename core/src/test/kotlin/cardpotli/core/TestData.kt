package cardpotli.core

import cardpotli.core.backup.ParsedCode
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardNumber
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.StoredCard
import cardpotli.core.card.TestCard
import cardpotli.core.crypto.PasswordHash
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.HardwareKeys
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.YearMonth
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The code of the sample backup. It is public and must never protect real cards. */
internal const val SAMPLE_CODE = "0123-4567-89AB-CDEF-GHJK-MNPQ-RS2D"

internal val sampleCode: RecoveryCode = (RecoveryCode.parse(SAMPLE_CODE) as ParsedCode.Valid).code

/** Argon2id is slow on purpose. Tests that open thousands of files use this instead. */
internal val fastHash = PasswordHash { secret, salt, settings ->
    val hash = MessageDigest.getInstance("SHA-256").digest(secret + salt + settings.toString().encodeToByteArray())
    ByteArray(settings.outputLength) { hash[it % hash.size] }
}

/** Behaves like the phone's security chip, but in memory. */
internal class FakeHardwareKeys : HardwareKeys {
    val keys = mutableMapOf<String, ByteArray>()
    var calls = 0

    override fun create(name: String) {
        check(name !in keys)
        keys[name] = ByteArray(32).also(SecureRandom()::nextBytes)
    }

    override fun hmac(name: String, input: ByteArray): ByteArray {
        calls++
        val key = keys[name] ?: throw HardwareKeyException(lost = true)
        return Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(input)
    }
}

internal fun sampleEntry(card: TestCard, nickname: String = card.name, id: String = Card.newId()) = CardEntry(
    Card(
        id,
        nickname,
        "Test Bank",
        CardNetwork.detect(card.digits),
        CardKind.CREDIT,
        CardColour.TEAL,
        CardNumber.lastFour(card.digits),
        category = "Travel",
    ),
    CardSecrets(card.digits, YearMonth.of(2029, 8), "123", "A TESTER", "Lounge: 2 visits \u20B9"),
)

/** For cards that are known to have no lock of their own. */
internal val StoredCard.secrets: CardSecrets get() = (this as CardEntry).secrets
