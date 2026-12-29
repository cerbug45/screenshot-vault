package com.baris.screenshotvault.data.backup

import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.OwnTag
import com.baris.screenshotvault.core.database.PriceEntryEntity
import com.baris.screenshotvault.core.database.ProductEntity
import com.baris.screenshotvault.core.database.RelationEntity
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.database.SmartAlbumEntity
import com.baris.screenshotvault.core.database.TripEntity
import com.baris.screenshotvault.core.database.TripItemEntity
import com.baris.screenshotvault.core.database.VaultItemEntity
import com.baris.screenshotvault.core.database.VisualAnalysisEntity
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.RepeatRule
import com.baris.screenshotvault.core.insight.Spending
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.core.vault.VaultCrypto
import com.baris.screenshotvault.data.vault.VaultCopy
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource
import java.time.LocalDate
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/*
 * The parts of the manifest that came with version 4. A null value leaves its field out. Reading throws JSONException for
 * a missing field and BackupException for a value this version does not know, both before anything is changed.
 */

internal fun Extras.toJson(): JSONObject = JSONObject()
    .put("documents", documents.json {
        put("image", it.screenshotId).put("type", it.type).put("confidence", it.confidence.toDouble()).put("merchant", it.merchant)
            .put("day", it.day).put("minute", it.minute).put("endDay", it.endDay).put("total", it.totalMinor).put("currency", it.currency)
            .put("tax", it.taxMinor).put("reference", it.reference).put("place", it.place).put("items", it.items).put("spending", it.spending)
    })
    .put("visuals", visuals.json { row ->
        put("image", row.screenshotId).put("version", row.version).put("confidence", row.confidence?.toDouble()).put("labels", row.labels)
            .put("subcategory", row.subcategoryId?.let { Subcategory.fromId(it)?.key ?: unsupported() })
    })
    .put("albums", albums.json { put("name", it.name).put("rules", it.rules).put("created", it.createdAt) })
    .put("relations", relations.json { put("first", it.firstId).put("second", it.secondId).put("kind", it.kind).put("removed", it.isRemoved) })
    .put("products", products.json {
        put("id", it.id).put("name", it.name).put("brand", it.brand).put("model", it.model).put("image", it.screenshotId).put("day", it.day)
            .put("price", it.priceMinor).put("currency", it.currency).put("warranty", it.warrantyMonths).put("target", it.targetMinor)
            .put("created", it.createdAt)
    })
    .put("prices", prices.json {
        put("product", it.productId).put("day", it.day).put("amount", it.amountMinor).put("currency", it.currency).put("image", it.screenshotId)
    })
    .put("trips", trips.json { put("id", it.id).put("name", it.name).put("start", it.startDay).put("end", it.endDay).put("edited", it.isEdited) })
    .put("tripItems", tripItems.json { put("trip", it.tripId).put("image", it.screenshotId).put("source", it.source.name).put("removed", it.isRemoved) })
    .put("reminders", reminders.json {
        put("title", it.title).put("due", it.dueAt).put("repeat", it.repeatRule).put("image", it.screenshotId).put("product", it.productId)
            .put("done", it.doneAt).put("created", it.createdAt)
    })
    .put("dismissals", JSONArray(dismissals))
    .put("ownTags", tags.json { put("name", it.name).put("kind", it.kind.name) })

internal fun readExtras(json: JSONObject) = Extras(
    documents = json.rows("documents") {
        DocumentEntity(
            getLong("image"), 0, known<DocumentType>("type").name, getDouble("confidence").toFloat(), text("merchant"), day("day"), int("minute")?.takeIf { it in 0 until 24 * 60 },
            day("endDay"), long("total"), text("currency"), long("tax"), text("reference"), text("place"), text("items"),
            if (has("spending")) known<Spending>("spending").name else null, isEdited = true,
        )
    },
    visuals = json.rows("visuals") {
        VisualAnalysisEntity(
            getLong("image"), getInt("version"), 1, "DONE", text("subcategory")?.let { Subcategory.fromKey(it)?.id ?: unsupported() },
            if (has("confidence")) getDouble("confidence").toFloat() else null, text("labels"),
        )
    },
    albums = json.rows("albums") { SmartAlbumEntity(name = getString("name"), rules = getString("rules"), createdAt = getLong("created")) },
    relations = json.rows("relations") {
        RelationEntity(getLong("first"), getLong("second"), getString("kind"), 1f, TagSource.USER, getBoolean("removed"))
    },
    products = json.rows("products") {
        ProductEntity(
            getLong("id"), getString("name"), text("brand"), text("model"), long("image"), day("day"), long("price"), text("currency"),
            int("warranty")?.takeIf { it in 0..MAX_MONTHS }, long("target"), getLong("created"),
        )
    },
    prices = json.rows("prices") {
        PriceEntryEntity(productId = getLong("product"), day = getLong("day").coerceIn(DAYS), amountMinor = getLong("amount"), currency = getString("currency"), screenshotId = long("image"))
    },
    trips = json.rows("trips") { TripEntity(getLong("id"), getString("name"), getLong("start").coerceIn(DAYS), getLong("end").coerceIn(DAYS), getBoolean("edited")) },
    tripItems = json.rows("tripItems") { TripItemEntity(getLong("trip"), getLong("image"), known<TagSource>("source"), getBoolean("removed")) },
    reminders = json.rows("reminders") {
        ReminderEntity(
            title = getString("title"), dueAt = getLong("due").coerceIn(TIMES), repeatRule = known<RepeatRule>("repeat").name, screenshotId = long("image"),
            productId = long("product"), doneAt = long("done"), createdAt = getLong("created"),
        )
    },
    dismissals = json.getJSONArray("dismissals").let { array -> (0 until array.length()).map { array.getString(it) } },
    tags = json.rows("ownTags") { OwnTag(getString("name"), known<TagKind>("kind")) },
)

/** Everything in it is sealed already; it is only ever put into an encrypted backup all the same. */
internal fun VaultCopy.toJson(): JSONObject = JSONObject()
    .put("kind", kind.name).put("iterations", iterations).put("salt", salt.text()).put("key", sealedKey.text())
    .put("items", items.json { put("payload", it.payload.text()).put("created", it.createdAt) })

internal fun readVault(json: JSONObject): VaultCopy {
    val copy = VaultCopy(
        json.known<SecretKind>("kind"), json.getInt("iterations"), json.bytes("salt"), json.bytes("key"),
        json.rows("items") { VaultItemEntity(payload = bytes("payload"), createdAt = getLong("created")) },
    )
    if (copy.iterations !in VaultCrypto.ALLOWED_ITERATIONS || copy.salt.size < VaultCrypto.SALT_BYTES) invalid()
    return copy
}

private fun ByteArray.text() = Base64.getEncoder().encodeToString(this)

private fun JSONObject.bytes(name: String): ByteArray = try {
    Base64.getDecoder().decode(getString(name))
} catch (_: IllegalArgumentException) {
    invalid()
}

private fun <T> List<T>.json(write: JSONObject.(T) -> Unit) = JSONArray().also { array -> forEach { row -> array.put(JSONObject().apply { write(row) }) } }

private fun <T> JSONObject.rows(name: String, read: JSONObject.() -> T): List<T> =
    getJSONArray(name).let { array -> (0 until array.length()).map { array.getJSONObject(it).read() } }

/**
 * A file can say anything. A day no calendar has would stop the screens that show it, at every start of the app, so days are
 * left out or brought back into the range the app itself can write.
 */
private val DAYS = LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(2199, 12, 31).toEpochDay()
private val TIMES = DAYS.first * 86_400_000L..DAYS.last * 86_400_000L
private const val MAX_MONTHS = 1_200

private fun JSONObject.day(name: String) = long(name)?.takeIf { it in DAYS }
private fun JSONObject.text(name: String) = if (has(name)) getString(name) else null
private fun JSONObject.long(name: String) = if (has(name)) getLong(name) else null
private fun JSONObject.int(name: String) = if (has(name)) getInt(name) else null
private inline fun <reified T : Enum<T>> JSONObject.known(name: String): T =
    getString(name).let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: unsupported()
