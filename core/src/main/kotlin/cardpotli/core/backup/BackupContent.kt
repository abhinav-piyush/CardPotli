package cardpotli.core.backup

import cardpotli.core.card.Card
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardJson
import cardpotli.core.card.CardJson.objects
import cardpotli.core.card.CardNumber
import cardpotli.core.card.LockedEntry
import cardpotli.core.card.StoredCard
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.Instant

/** What a backup holds. Written as plain JSON so that it is readable without the app. */
class BackupContent(val createdAt: Instant, val entries: List<StoredCard>, val categories: List<String> = emptyList()) {
    override fun toString() = "BackupContent(hidden)"

    fun encode(): ByteArray {
        val cards = entries.map {
            val card = CardJson.write(it.card)
            when (it) {
                is CardEntry -> CardJson.write(it.secrets, into = card)
                is LockedEntry -> CardJson.write(it.locked, into = card.put("lastFour", it.card.lastFour))
            }
        }
        return JSONObject()
            .put("schemaVersion", if (entries.any { it is LockedEntry }) SCHEMA_LOCKS else SCHEMA_VERSION)
            .put("createdAt", createdAt.toString())
            .put("cards", JSONArray(cards))
            .put("categories", CardJson.writeCategories(categories))
            .toString().encodeToByteArray()
    }

    companion object {
        private const val SCHEMA_VERSION = 1

        /** Since some cards have their own lock. Raised only when an older app cannot read the content. */
        private const val SCHEMA_LOCKS = 2

        /** Whether only a newer app can read this content. */
        fun needsNewerApp(bytes: ByteArray): Boolean = (CardJson.readOrNull(bytes) { it.getInt("schemaVersion") } ?: 0) > SCHEMA_LOCKS

        /** Returns null if the content is not valid. Fields added by newer versions are ignored. */
        fun decodeOrNull(bytes: ByteArray): BackupContent? = CardJson.readOrNull(bytes) { json ->
            if (json.getInt("schemaVersion") !in SCHEMA_VERSION..SCHEMA_LOCKS) throw JSONException("Invalid version")
            val createdAt = try {
                Instant.parse(json.getString("createdAt"))
            } catch (_: DateTimeException) {
                throw JSONException("Invalid date")
            }
            BackupContent(
                createdAt = createdAt,
                entries = json.getJSONArray("cards").objects().map {
                    val isLocked = it.has("lock")
                    val lastFour = if (isLocked) CardJson.readLastFour(it) else CardNumber.lastFour(CardJson.readSecrets(it).number)
                    CardJson.readStored(it, CardJson.readCard(it, Card.newId(), lastFour))
                },
                categories = CardJson.readCategories(json),
            )
        }
    }
}
