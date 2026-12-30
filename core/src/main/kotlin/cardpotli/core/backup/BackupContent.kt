package cardpotli.core.backup

import cardpotli.core.card.Card
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardJson
import cardpotli.core.card.CardJson.objects
import cardpotli.core.card.CardNumber
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.Instant

/** What a backup holds. Written as plain JSON so that it is readable without the app. */
class BackupContent(val createdAt: Instant, val entries: List<CardEntry>) {
    override fun toString() = "BackupContent(hidden)"

    fun encode(): ByteArray {
        val cards = entries.map { CardJson.write(it.secrets, into = CardJson.write(it.card)) }
        return JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("createdAt", createdAt.toString())
            .put("cards", JSONArray(cards))
            .toString().encodeToByteArray()
    }

    companion object {
        private const val SCHEMA_VERSION = 1

        /** Returns null if the content is not valid. Fields added by newer versions are ignored. */
        fun decodeOrNull(bytes: ByteArray): BackupContent? = CardJson.readOrNull(bytes) { json ->
            if (json.getInt("schemaVersion") < 1) throw JSONException("Invalid version")
            val createdAt = try {
                Instant.parse(json.getString("createdAt"))
            } catch (_: DateTimeException) {
                throw JSONException("Invalid date")
            }
            BackupContent(
                createdAt = createdAt,
                entries = json.getJSONArray("cards").objects().map {
                    val secrets = CardJson.readSecrets(it)
                    CardEntry(CardJson.readCard(it, Card.newId(), CardNumber.lastFour(secrets.number)), secrets)
                },
            )
        }
    }
}
