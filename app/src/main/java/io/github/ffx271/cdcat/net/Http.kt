package io.github.ffx271.cdcat.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

const val USER_AGENT = "cdcat/0.1 ( https://github.com/ffx271/cdcat )"

val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** Temporary problem (network, rate limit, server error): try again later. */
class TransientException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Permanent API error for this request. */
class ApiException(val code: Int, message: String) : Exception(message)

data class HttpResult(val code: Int, val body: String, val retryAfterSeconds: Long?)

/** Executes [request] off the main thread. Network failures become [TransientException]. */
suspend fun execute(request: Request): HttpResult = withContext(Dispatchers.IO) {
    try {
        httpClient.newCall(request).execute().use { resp ->
            HttpResult(
                code = resp.code,
                body = resp.body?.string().orEmpty(),
                retryAfterSeconds = resp.header("Retry-After")?.trim()?.toLongOrNull(),
            )
        }
    } catch (e: IOException) {
        throw TransientException("Network error: ${e.message}", e)
    }
}

/** Ensures at least [intervalMs] between calls (MusicBrainz asks for at most one request per second). */
class RateLimiter(private val intervalMs: Long) {
    private val mutex = Mutex()
    private var last = 0L

    suspend fun <T> run(block: suspend () -> T): T = mutex.withLock {
        val wait = last + intervalMs - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        try {
            block()
        } finally {
            last = System.currentTimeMillis()
        }
    }
}

// --- Small helpers for reading JSON without a DTO per endpoint ---

fun parseJson(body: String): JsonElement = lenientJson.parseToJsonElement(body)

fun JsonElement?.obj(): JsonObject? = this as? JsonObject
fun JsonElement?.arr(): JsonArray? = this as? JsonArray
fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
fun JsonObject.int(key: String): Int? = str(key)?.toIntOrNull()
fun JsonArray.objects(): List<JsonObject> = mapNotNull { it as? JsonObject }
