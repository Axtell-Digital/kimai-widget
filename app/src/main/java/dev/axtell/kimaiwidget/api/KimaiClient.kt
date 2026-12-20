package dev.axtell.kimaiwidget.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** Why a call failed, in the terms the app shows to a person. */
sealed class ApiError {
    /** No network, DNS failure, connection refused or timed out. Cached data stays on screen. */
    data class Offline(val detail: String) : ApiError()
    /** 401: the token is wrong, expired or was deleted in Kimai. */
    data object Unauthorized : ApiError()
    /** 403: the token works but the user may not do this. */
    data object Forbidden : ApiError()
    /** 400 with Kimai's validation message. */
    data class Rejected(val message: String) : ApiError()
    data class NotFound(val path: String) : ApiError()
    /** 5xx or anything unexpected from the server. */
    data class Server(val code: Int, val message: String?) : ApiError()
    /** The server answered 200 but not with Kimai JSON (wrong URL, a login page, a proxy). */
    data class BadResponse(val detail: String) : ApiError()
    data class Tls(val detail: String) : ApiError()
    data object NotConfigured : ApiError()
    data class InvalidUrl(val url: String) : ApiError()
}

sealed class ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>()
    data class Failure(val error: ApiError) : ApiResult<Nothing>()

    fun getOrNull(): T? = (this as? Ok)?.value
    inline fun <R> map(f: (T) -> R): ApiResult<R> = when (this) {
        is Ok -> Ok(f(value))
        is Failure -> this
    }
}

/**
 * Minimal Kimai 2.x REST client. Auth is `Authorization: Bearer <API token>`, which Kimai
 * supports for tokens made under "API access" in the user profile.
 */
class KimaiClient(
    val baseUrl: HttpUrl,
    private val token: String,
    private val http: OkHttpClient = defaultHttp,
) {
    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
            coerceInputValues = true
        }

        val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        /**
         * Accepts what people type: "time.example.com", "https://time.example.com/",
         * ".../api", a sub-path install ("https://example.com/kimai"). Returns the server root
         * (without /api), or null when it is not a usable https (or http) URL.
         */
        fun normalizeBaseUrl(input: String): HttpUrl? {
            var s = input.trim()
            if (s.isEmpty()) return null
            if (!s.contains("://")) s = "https://$s"
            val url = s.toHttpUrlOrNull() ?: return null
            if (url.host.isBlank()) return null
            val segments = url.pathSegments.filter { it.isNotEmpty() }.toMutableList()
            if (segments.lastOrNull()?.equals("api", ignoreCase = true) == true) segments.removeAt(segments.size - 1)
            val b = url.newBuilder().query(null).fragment(null).encodedPath("/")
            segments.forEach { b.addPathSegment(it) }
            return b.build()
        }

        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private fun url(path: String, query: Map<String, String> = emptyMap()): HttpUrl {
        val b = baseUrl.newBuilder()
        ("api/" + path).split('/').filter { it.isNotEmpty() }.forEach { b.addPathSegment(it) }
        query.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return b.build()
    }

    suspend fun version(): ApiResult<VersionDto> = get("version")
    suspend fun me(): ApiResult<UserDto> = get("users/me")
    suspend fun active(): ApiResult<List<TimesheetDto>> = get("timesheets/active")
    suspend fun recent(size: Int = 10): ApiResult<List<TimesheetDto>> =
        get("timesheets/recent", mapOf("size" to size.toString()))

    /** Timesheets of the current user beginning in [begin, end), as Kimai local date-times. */
    suspend fun timesheets(begin: String?, end: String?, size: Int = 500): ApiResult<List<TimesheetDto>> {
        val q = linkedMapOf("full" to "true", "size" to size.toString(), "orderBy" to "begin", "order" to "DESC")
        if (begin != null) q["begin"] = begin
        if (end != null) q["end"] = end
        return get("timesheets", q)
    }

    suspend fun projects(): ApiResult<List<ProjectDto>> = get("projects", mapOf("visible" to "1"))
    suspend fun activities(projectId: Int): ApiResult<List<ActivityDto>> =
        get("activities", mapOf("project" to projectId.toString(), "visible" to "1"))

    suspend fun start(projectId: Int, activityId: Int): ApiResult<TimesheetDto> =
        send("POST", "timesheets", json.encodeToString(StartTimesheetRequest.serializer(), StartTimesheetRequest(projectId, activityId)))

    suspend fun stop(timesheetId: Int): ApiResult<TimesheetDto> = send("PATCH", "timesheets/$timesheetId/stop", null)

    private suspend inline fun <reified T> get(path: String, query: Map<String, String> = emptyMap()): ApiResult<T> =
        execute(Request.Builder().url(url(path, query)).get()) { body -> json.decodeFromString<T>(body) }

    private suspend inline fun <reified T> send(method: String, path: String, body: String?): ApiResult<T> {
        val rb = (body ?: "").toRequestBody(JSON_TYPE)
        return execute(Request.Builder().url(url(path)).method(method, rb)) { b -> json.decodeFromString<T>(b) }
    }

    private suspend fun <T> execute(builder: Request.Builder, parse: (String) -> T): ApiResult<T> =
        withContext(Dispatchers.IO) {
            val request = builder
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
            try {
                http.newCall(request).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    when {
                        resp.code == 401 -> ApiResult.Failure(ApiError.Unauthorized)
                        resp.code == 403 -> ApiResult.Failure(ApiError.Forbidden)
                        resp.code == 404 -> ApiResult.Failure(ApiError.NotFound(request.url.encodedPath))
                        resp.code == 400 -> ApiResult.Failure(ApiError.Rejected(validationMessage(text)))
                        !resp.isSuccessful -> ApiResult.Failure(ApiError.Server(resp.code, errorMessage(text)))
                        else -> try {
                            ApiResult.Ok(parse(text))
                        } catch (e: SerializationException) {
                            ApiResult.Failure(ApiError.BadResponse(notKimaiHint(text)))
                        } catch (e: IllegalArgumentException) {
                            ApiResult.Failure(ApiError.BadResponse(notKimaiHint(text)))
                        }
                    }
                }
            } catch (e: SSLException) {
                ApiResult.Failure(ApiError.Tls(e.message ?: "TLS error"))
            } catch (e: UnknownHostException) {
                ApiResult.Failure(ApiError.Offline("Cannot reach ${request.url.host}"))
            } catch (e: InterruptedIOException) {
                ApiResult.Failure(ApiError.Offline("Timed out"))
            } catch (e: IOException) {
                ApiResult.Failure(ApiError.Offline(e.message ?: "Network error"))
            }
        }

    private fun errorMessage(text: String): String? =
        runCatching { json.decodeFromString(KimaiErrorDto.serializer(), text).message }.getOrNull()

    private fun notKimaiHint(text: String): String =
        if (text.trimStart().startsWith("<")) "The server sent a web page, not Kimai API data. Check the server address."
        else "Unexpected answer from the server."
}

/**
 * Pulls the human messages out of Kimai's 400 body, e.g.
 * {"code":400,"message":"Validation Failed","errors":{"children":{"activity":{"errors":["An activity needs to be selected."]}}}}
 */
internal fun validationMessage(text: String): String {
    val messages = mutableListOf<String>()
    fun walk(e: kotlinx.serialization.json.JsonElement) {
        when (e) {
            is kotlinx.serialization.json.JsonObject -> e.forEach { (k, v) ->
                if (k == "errors" && v is kotlinx.serialization.json.JsonArray) {
                    v.forEach { item -> (item as? kotlinx.serialization.json.JsonPrimitive)?.content?.let(messages::add) }
                } else walk(v)
            }
            is kotlinx.serialization.json.JsonArray -> e.forEach(::walk)
            else -> {}
        }
    }
    val root = runCatching { KimaiClient.json.parseToJsonElement(text) }.getOrNull()
    if (root != null) walk(root)
    val distinct = messages.distinct()
    if (distinct.isNotEmpty()) return distinct.joinToString(" ")
    return runCatching { KimaiClient.json.decodeFromString(KimaiErrorDto.serializer(), text).message }.getOrNull()
        ?: "The server rejected the request."
}
