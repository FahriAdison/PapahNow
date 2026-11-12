package com.papahchan.papahnow.catalog

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/** Public GFN catalog data returned by the same LCARS GraphQL service as play.geforcenow.com. */
data class GfnCatalogGame(
    val id: String,
    val title: String,
    val artworkUrl: String?,
    val supportedControls: Set<String>,
    val genres: Set<String>,
    val rtxSupported: Boolean,
    val coOpSupported: Boolean,
    val freeToPlay: Boolean
) {
    val inputLabel: String
        get() = buildList {
            if (supportedControls.any { it.contains("GAMEPAD") || it == "CONTROLLER" }) add("Controller")
            if (supportedControls.contains("TOUCH")) add("Touch")
            if (supportedControls.contains("KEYBOARD") || supportedControls.contains("MOUSE")) add("Keyboard/mouse")
        }.distinct().joinToString(" + ").ifBlank { "Tidak dicantumkan" }
}

data class GfnCatalogPage(
    val games: List<GfnCatalogGame>,
    val totalCount: Int,
    val nextCursor: String?
)

class GfnCatalogException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Reads the current public LCARS endpoint/client identifier from the GFN web app config,
 * then calls the same GetSearchFilterResults operation used by its game browser.
 * No account token or embedded credential is required for the global catalog (empty vpcId).
 */
class GfnCatalogRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val CONFIG_URL = "https://play.geforcenow.com/mall/shared/assets/config/config.json"
        private const val PAGE_SIZE = 48
        private const val LOCALE = "en_US"
        private const val DEFAULT_GLOBAL_VPC_ID = ""
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Selection set follows the live GFN GetSearchFilterResults query and adds app metadata used by cards. */
        private val catalogQuery = """
            query GetSearchFilterResults(
              ${'$'}vpcId: String!,
              ${'$'}locale: String!,
              ${'$'}sortString: String!,
              ${'$'}fetchCount: Int!,
              ${'$'}cursor: String!,
              ${'$'}filters: AppFilterFields!
            ) {
              apps(
                vpcId: ${'$'}vpcId,
                language: ${'$'}locale,
                orderBy: ${'$'}sortString,
                first: ${'$'}fetchCount,
                after: ${'$'}cursor,
                filters: ${'$'}filters
              ) {
                numberReturned
                numberSupported
                pageInfo { hasNextPage endCursor totalCount }
                items {
                  id
                  title
                  genres
                  maxLocalPlayers
                  maxOnlinePlayers
                  supportedControls
                  images { GAME_BOX_ART KEY_ART HERO_IMAGE TV_BANNER }
                  variants {
                    supportedControls
                    gfn {
                      features {
                        __typename
                        ... on GfnSubscriptionFeatureValue { key value }
                        ... on GfnSubscriptionFeatureValueList { key values }
                      }
                    }
                  }
                  gfn {
                    playabilityState
                    catalogSkuStrings { SKU_BASED_TAG }
                  }
                }
              }
            }
        """.trimIndent()
    }

    @Volatile
    private var cachedConfig: PublicCatalogConfig? = null

    /** Fetches one page. Pass the previous page's cursor to continue browsing the live catalog. */
    fun fetchPage(cursor: String? = null): GfnCatalogPage {
        val config = publicConfig()
        val requestBody = buildJsonObject {
            put("query", catalogQuery)
            put("variables", buildJsonObject {
                put("vpcId", DEFAULT_GLOBAL_VPC_ID)
                put("locale", LOCALE)
                put("sortString", "TITLE")
                put("fetchCount", PAGE_SIZE)
                put("cursor", cursor.orEmpty())
                put("filters", buildJsonObject {})
            })
        }.toString().toRequestBody(JSON_MEDIA_TYPE)

        val request = Request.Builder()
            .url(config.serverUrl)
            .post(requestBody)
            .header("Accept", "application/json")
            .header("NV-Client-ID", config.clientId)
            .header("NV-Client-Type", "NATIVE")
            .header("NV-Browser-Type", "CHROME")
            .build()

        val body = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw GfnCatalogException("GFN menolak permintaan katalog (HTTP ${response.code}).")
            }
            response.body?.string() ?: throw GfnCatalogException("Respons katalog GFN kosong.")
        }
        return GfnCatalogParser.parse(body)
    }

    private fun publicConfig(): PublicCatalogConfig {
        cachedConfig?.let { return it }
        synchronized(this) {
            cachedConfig?.let { return it }
            val request = Request.Builder()
                .url(CONFIG_URL)
                .header("Accept", "application/json")
                .build()
            val body = try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw GfnCatalogException("Konfigurasi katalog GFN gagal dimuat (HTTP ${response.code}).")
                    }
                    response.body?.string() ?: throw GfnCatalogException("Konfigurasi katalog GFN kosong.")
                }
            } catch (e: GfnCatalogException) {
                throw e
            } catch (e: Exception) {
                throw GfnCatalogException("Tidak dapat terhubung ke konfigurasi katalog GFN.", e)
            }

            val config = try {
                val lcars = json.parseToJsonElement(body).jsonObject["lcars"]?.jsonObject
                    ?: throw GfnCatalogException("Konfigurasi GFN tidak memiliki layanan katalog.")
                val serverUrl = lcars.string("serverUrl")
                    ?: throw GfnCatalogException("Endpoint katalog GFN tidak tersedia.")
                val clientId = lcars.string("clientId")
                    ?: throw GfnCatalogException("Client ID publik katalog GFN tidak tersedia.")
                val uri = URI(serverUrl)
                val host = uri.host.orEmpty()
                if (uri.scheme != "https" || !(host == "nvidia.com" || host.endsWith(".nvidia.com"))) {
                    throw GfnCatalogException("Endpoint katalog GFN tidak valid.")
                }
                PublicCatalogConfig(serverUrl, clientId)
            } catch (e: GfnCatalogException) {
                throw e
            } catch (e: Exception) {
                throw GfnCatalogException("Konfigurasi katalog GFN tidak dapat dibaca.", e)
            }
            cachedConfig = config
            return config
        }
    }
}

/** Pure parser kept separate so the GFN response mapping can be verified by local unit tests. */
object GfnCatalogParser {
    fun parse(responseBody: String): GfnCatalogPage {
        val root = try {
            Json { ignoreUnknownKeys = true; isLenient = true }.parseToJsonElement(responseBody).jsonObject
        } catch (e: Exception) {
            throw GfnCatalogException("Respons katalog GFN tidak valid.", e)
        }
        val data = root.objectValue("data")
        val apps = data?.objectValue("apps")
        if (apps == null) {
            val message = root.arrayValue("errors")?.firstOrNull()?.objectValueOrNull()?.string("message")
            throw GfnCatalogException(message?.take(180) ?: "Respons katalog GFN tidak berisi daftar game.")
        }

        val pageInfo = apps.objectValue("pageInfo")
        val totalCount = pageInfo?.intValue("totalCount") ?: apps.intValue("numberSupported") ?: 0
        val items = apps.arrayValue("items").orEmpty().mapNotNull { it.objectValueOrNull()?.let(::parseGame) }
        val nextCursor = pageInfo?.takeIf { it.booleanValue("hasNextPage") == true }
            ?.string("endCursor")
            ?.takeIf(String::isNotBlank)
        return GfnCatalogPage(items, totalCount, nextCursor)
    }

    private fun parseGame(item: JsonObject): GfnCatalogGame? {
        val id = item.string("id")?.takeIf(String::isNotBlank) ?: return null
        val title = item.string("title")?.takeIf(String::isNotBlank) ?: return null
        val images = item.objectValue("images")
        val art = listOf("GAME_BOX_ART", "KEY_ART", "HERO_IMAGE", "TV_BANNER")
            .firstNotNullOfOrNull { slot -> images?.string(slot)?.takeIf(String::isNotBlank) }
        val variants = item.arrayValue("variants").orEmpty().mapNotNull { it.objectValueOrNull() }
        val controls = buildSet {
            addAll(item.stringSet("supportedControls"))
            variants.forEach { addAll(it.stringSet("supportedControls")) }
        }
        val genres = item.stringSet("genres")
        val features = variants.flatMap { variant ->
            variant.objectValue("gfn")?.arrayValue("features").orEmpty().mapNotNull { it.objectValueOrNull() }
        }
        val skuTag = item.objectValue("gfn")?.objectValue("catalogSkuStrings")?.stringValues("SKU_BASED_TAG").orEmpty()
        val allTags = (skuTag + genres).map(String::uppercase)
        val rtxFeature = features.firstOrNull { it.string("key")?.equals("RTX_ENABLED", ignoreCase = true) == true }
        val rtxSupported = (rtxFeature != null && !rtxFeature.string("value").isFalseLike()) ||
            allTags.any { "RTX" in it }
        val coOpSupported = allTags.any { tag ->
            val normalized = tag.filter(Char::isLetterOrDigit)
            normalized.contains("COOP") || normalized.contains("COOPERATIVE")
        }
        val freeToPlay = allTags.any { "FREE" in it }

        return GfnCatalogGame(
            id = id,
            title = title,
            artworkUrl = art,
            supportedControls = controls,
            genres = genres,
            rtxSupported = rtxSupported,
            coOpSupported = coOpSupported,
            freeToPlay = freeToPlay
        )
    }

    private fun JsonObject.string(name: String): String? = this[name]?.let { element ->
        (element as? JsonPrimitive)?.contentOrNull
    }

    private fun JsonObject.intValue(name: String): Int? = string(name)?.toIntOrNull()

    private fun JsonObject.booleanValue(name: String): Boolean? = this[name]?.let { element ->
        (element as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
    }

    private fun JsonObject.objectValue(name: String): JsonObject? = this[name] as? JsonObject

    private fun JsonObject.arrayValue(name: String): JsonArray? = this[name] as? JsonArray

    private fun JsonObject.stringSet(name: String): Set<String> = arrayValue(name).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        .map(String::uppercase)
        .toSet()

    private fun JsonObject.stringValues(name: String): List<String> = when (val value = this[name]) {
        is JsonPrimitive -> listOfNotNull(value.contentOrNull)
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        else -> emptyList()
    }

    private fun JsonElement?.objectValueOrNull(): JsonObject? = this as? JsonObject

    private fun String?.isFalseLike(): Boolean = this?.lowercase() in setOf("false", "0", "no", "off")
}

private data class PublicCatalogConfig(val serverUrl: String, val clientId: String)

private fun JsonObject.string(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull
