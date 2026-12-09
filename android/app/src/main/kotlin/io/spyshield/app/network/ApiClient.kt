package io.spyshield.app.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.encodeToString
import okhttp3.Authenticator
import okhttp3.CertificatePinner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable data class TokenPair(val accessToken: String, val refreshToken: String, val expiresIn: Int = 0)
@Serializable data class Entitlement(val premium: Boolean = false, val expiresAt: String? = null)
@Serializable data class Me(val id: String, val email: String, val createdAt: String, val entitlement: Entitlement = Entitlement())
@Serializable data class Consents(val analytics: Boolean = false, val sync: Boolean = false, val assistant: Boolean = false)
@Serializable data class AssistantAnswer(val answer: String, val grounded: Boolean = true)
@Serializable data class SyncedIncident(val id: String, val timestamp: Long, val classification: String, val phase: String, val source: String, val indicators: List<String> = emptyList())

sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Failure(val code: Int, val message: String) : ApiResult<Nothing>
    /** No connectivity. On-device protection keeps working; only network features are unavailable. */
    data object Offline : ApiResult<Nothing>
}

/**
 * Thin REST client. Only account, entitlement, consented sync and the optional assistant use the
 * network. It never carries call content, contacts, audio, screen contents or app inventories.
 */
class ApiClient(
    private val baseUrl: String,
    private val store: AuthStore,
    pins: List<String> = emptyList(),
    client: OkHttpClient? = null,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val JSON = "application/json".toMediaType()

    private val http: OkHttpClient = client ?: OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
        .apply {
            if (pins.isNotEmpty()) {
                val b = CertificatePinner.Builder()
                pins.forEach { b.add(java.net.URI(baseUrl).host, it) }
                certificatePinner(b.build())
            }
        }
        .authenticator(object : Authenticator {
            // Refresh-token rotation: a 401 triggers exactly one refresh, then one retry.
            override fun authenticate(route: Route?, response: Response): Request? {
                if (response.request.header("X-Retried") != null || response.request.url.encodedPath.contains("/auth/")) return null
                val refreshed = synchronized(this@ApiClient) { refreshBlocking() } ?: return null
                return response.request.newBuilder().header("Authorization", "Bearer ${refreshed.access}").header("X-Retried", "1").build()
            }
        })
        .build()

    private fun refreshBlocking(): Tokens? {
        val current = store.tokens() ?: return null
        val req = Request.Builder().url("$baseUrl/v1/auth/refresh")
            .post(json.encodeToString(buildJsonObject { put("refreshToken", current.refresh) }).toRequestBody(JSON)).build()
        return try {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) { if (r.code == 401) store.clear(); return null }
                val p = json.decodeFromString<TokenPair>(r.body!!.string())
                Tokens(p.accessToken, p.refreshToken).also(store::save)
            }
        } catch (_: IOException) { null }
    }

    private fun <T> call(method: String, path: String, body: JsonElement?, auth: Boolean, parse: (String) -> T): ApiResult<T> {
        val b = Request.Builder().url("$baseUrl$path")
        if (auth) store.tokens()?.let { b.header("Authorization", "Bearer ${it.access}") }
        val rb = body?.let { json.encodeToString(JsonElement.serializer(), it).toRequestBody(JSON) }
        b.method(method, rb ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody(JSON))
        return try {
            http.newCall(b.build()).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (r.isSuccessful) ApiResult.Ok(parse(text)) else ApiResult.Failure(r.code, text.take(300))
            }
        } catch (e: IOException) { ApiResult.Offline }
    }

    private fun obj(vararg p: Pair<String, Any?>): JsonObject = buildJsonObject {
        p.forEach { (k, v) -> when (v) { is String -> put(k, v); is Boolean -> put(k, v); is Number -> put(k, v); null -> {} ; else -> error("bad type") } }
    }

    private fun authed(r: ApiResult<TokenPair>): ApiResult<Unit> = when (r) {
        is ApiResult.Ok -> { store.save(Tokens(r.value.accessToken, r.value.refreshToken)); ApiResult.Ok(Unit) }
        is ApiResult.Failure -> r
        ApiResult.Offline -> ApiResult.Offline
    }

    fun register(email: String, password: String) =
        authed(call("POST", "/v1/auth/register", obj("email" to email, "password" to password), false) { json.decodeFromString<TokenPair>(it) })

    fun login(email: String, password: String) =
        authed(call("POST", "/v1/auth/login", obj("email" to email, "password" to password), false) { json.decodeFromString<TokenPair>(it) })

    fun logout(): ApiResult<Unit> {
        val t = store.tokens()
        val r = if (t != null) call("POST", "/v1/auth/logout", obj("refreshToken" to t.refresh), true) { } else ApiResult.Ok(Unit)
        store.clear()
        return r
    }

    fun isSignedIn() = store.tokens() != null
    fun me() = call("GET", "/v1/me", null, true) { json.decodeFromString<Me>(it) }
    fun deleteAccount(): ApiResult<Unit> = call("DELETE", "/v1/me", null, true) { }.also { if (it is ApiResult.Ok) store.clear() }
    fun exportData() = call("GET", "/v1/me/export", null, true) { it }
    fun putConsents(c: Consents) = call("PUT", "/v1/me/consents", obj("analytics" to c.analytics, "sync" to c.sync, "assistant" to c.assistant), true) { }
    fun registerDevice(pushToken: String, appVersion: String) =
        call("POST", "/v1/devices", obj("platform" to "android", "pushToken" to pushToken, "appVersion" to appVersion), true) { }
    fun verifyGooglePurchase(productId: String, purchaseToken: String) =
        call("POST", "/v1/billing/google/verify", obj("productId" to productId, "purchaseToken" to purchaseToken), true) { json.decodeFromString<Entitlement>(it) }

    /** Sends only classification metadata. Never evidence text containing app names or call details. */
    fun explain(classification: String, source: String, phase: String, indicators: List<String>, question: String?) =
        call("POST", "/v1/assistant/explain", buildJsonObject {
            put("classification", classification); put("source", source); put("phase", phase)
            put("indicators", kotlinx.serialization.json.JsonArray(indicators.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            if (question != null) put("question", question)
        }, true) { json.decodeFromString<AssistantAnswer>(it) }

    fun syncUp(items: List<SyncedIncident>) =
        call("POST", "/v1/sync/incidents", buildJsonObject { put("items", json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(SyncedIncident.serializer()), items)) }, true) { }
    fun syncDown(since: Long) = call("GET", "/v1/sync/incidents?since=$since", null, true) {
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(SyncedIncident.serializer()), it)
    }
}
