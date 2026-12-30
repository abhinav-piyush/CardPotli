package cardpotli.core.card

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Cards as JSON, for the vault and for backups. Reading checks every value, because a backup may
 * have been made by someone else. All read functions throw [JSONException] on anything invalid.
 */
internal object CardJson {
    private val cvvPattern = Regex("[0-9]{3,4}")

    fun write(card: Card): JSONObject = JSONObject()
        .put("nickname", card.nickname)
        .put("bank", card.bank)
        .put("network", card.network.name)
        .put("kind", card.kind.name)
        .put("colour", card.colour.name)
        .put("pinned", card.pinned)
        .put("category", card.category)

    fun write(secrets: CardSecrets, into: JSONObject = JSONObject()): JSONObject = into
        .put("number", secrets.number)
        .put("expiry", secrets.expiry?.let(CardExpiry::format)) // null leaves the key out
        .put("cvv", secrets.cvv)
        .put("holder", secrets.holder)
        .put("notes", secrets.notes)

    fun readCard(json: JSONObject, id: String, lastFour: String): Card = Card(
        id = id,
        nickname = json.text("nickname"),
        bank = json.text("bank"),
        // A newer app may know more names, so unknown ones fall back instead of failing.
        network = json.name("network", CardNetwork.UNKNOWN),
        kind = json.name("kind", CardKind.CREDIT),
        colour = json.name("colour", CardColour.INK),
        lastFour = lastFour,
        pinned = json.optBoolean("pinned", false),
        category = json.text("category", CardLimits.CATEGORY).ifBlank { CardCategories.OTHER },
    )

    fun readSecrets(json: JSONObject): CardSecrets {
        val number = json.text("number")
        if (number.length !in CardNumber.MIN_LENGTH..CardNumber.MAX_LENGTH || number.any { it !in '0'..'9' }) {
            throw JSONException("Invalid number")
        }
        val expiry = json.text("expiry").ifEmpty { null }
        val cvv = json.text("cvv").ifEmpty { null }
        if (cvv != null && !cvvPattern.matches(cvv)) throw JSONException("Invalid CVV")
        return CardSecrets(
            number = number,
            expiry = expiry?.let { CardExpiry.parseOrNull(it) ?: throw JSONException("Invalid expiry") },
            cvv = cvv,
            holder = json.text("holder"),
            notes = json.text("notes", CardLimits.NOTES),
        )
    }

    /** Runs [read] and turns every kind of bad input into null. */
    fun <T> readOrNull(bytes: ByteArray, read: (JSONObject) -> T): T? = try {
        read(JSONObject(bytes.decodeToString(throwOnInvalidSequence = true)))
    } catch (_: JSONException) {
        null
    } catch (_: CharacterCodingException) {
        null
    } catch (_: StackOverflowError) {
        null // thousands of nested brackets
    }

    fun JSONArray.objects(): List<JSONObject> {
        if (length() > CardLimits.CARDS) throw JSONException("Too many cards")
        return List(length()) { getJSONObject(it) }
    }

    private fun JSONObject.text(key: String, limit: Int = CardLimits.TEXT): String {
        val value = opt(key) ?: return ""
        if (value !is String || value.length > limit) throw JSONException("Invalid $key")
        return value
    }

    private inline fun <reified T : Enum<T>> JSONObject.name(key: String, fallback: T): T {
        val name = text(key)
        return enumValues<T>().firstOrNull { it.name == name } ?: fallback
    }
}
