package pe.finanzaspe.app.data.remote.gmail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext

internal const val GMAIL_PAGE_SIZE = 100
internal const val GMAIL_MAX_CANDIDATE_MESSAGES = 500

class GmailApiClient(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 20_000
) {
    suspend fun listMessages(accessToken: String, query: String): List<GmailMessageListItemDto> {
        return withContext(Dispatchers.IO) {
            val all = mutableListOf<GmailMessageListItemDto>()
            var pageToken: String? = null
            do {
                coroutineContext.ensureActive()
                val url = buildString {
                    append("https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=")
                    append(GMAIL_PAGE_SIZE)
                    append("&q=")
                    append(URLEncoder.encode(query, "UTF-8"))
                    pageToken?.let { append("&pageToken=").append(URLEncoder.encode(it, "UTF-8")) }
                }
                val page = parseListResponse(JSONObject(requestWithRetry(accessToken, url)))
                all += page.messages
                pageToken = page.nextPageToken
            } while (pageToken != null && all.size < GMAIL_MAX_CANDIDATE_MESSAGES)
            all.take(GMAIL_MAX_CANDIDATE_MESSAGES)
        }
    }

    suspend fun getMessage(accessToken: String, messageId: String): GmailMessageDto {
        return withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            val url = "https://gmail.googleapis.com/gmail/v1/users/me/messages/$messageId?format=full"
            parseMessage(JSONObject(requestWithRetry(accessToken, url)))
        }
    }

    /** Si Gmail pide ir mas despacio, espera 1, 2, 4 y 8 segundos antes de rendirse. */
    private suspend fun requestWithRetry(accessToken: String, url: String): String {
        var wait = 1_000L
        repeat(4) {
            try {
                return request(accessToken, url)
            } catch (e: GmailApiException.RateLimited) {
                delay(wait)
                wait *= 2
            }
        }
        return request(accessToken, url)
    }

    private fun request(accessToken: String, url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return when (code) {
                in 200..299 -> body
                401 -> throw GmailApiException.Unauthorized()
                403 -> {
                    // Solo el motivo tecnico de Google (por ejemplo, permiso faltante).
                    val reason = Regex(""""reason"\s*:\s*"([A-Za-z_]+)"""").find(body)?.groupValues?.get(1)
                    if (reason in setOf("rateLimitExceeded", "userRateLimitExceeded")) throw GmailApiException.RateLimited()
                    android.util.Log.w("FinanzasGmail", "403 motivo: $reason")
                    throw GmailApiException.Forbidden()
                }
                429 -> throw GmailApiException.RateLimited()
                in 500..599 -> throw GmailApiException.ServerError(code)
                else -> throw GmailApiException.Permanent("Gmail respondio con HTTP $code")
            }
        } catch (e: SocketTimeoutException) {
            throw GmailApiException.Timeout(e)
        } catch (e: InterruptedIOException) {
            throw GmailApiException.Cancelled()
        } catch (e: GmailApiException) {
            throw e
        } catch (e: Exception) {
            throw GmailApiException.Network(e)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseListResponse(json: JSONObject): GmailListResponseDto {
        val messages = json.optJSONArray("messages").orEmpty().mapObjects {
            GmailMessageListItemDto(id = it.optString("id"), threadId = it.optStringOrNull("threadId"))
        }.filter { it.id.isNotBlank() }
        return GmailListResponseDto(messages, json.optStringOrNull("nextPageToken"))
    }

    private fun parseMessage(json: JSONObject): GmailMessageDto {
        return GmailMessageDto(
            id = json.optString("id"),
            threadId = json.optStringOrNull("threadId"),
            internalDate = json.optString("internalDate").toLongOrNull() ?: 0L,
            payload = json.optJSONObject("payload")?.let(::parsePayload)
        )
    }

    private fun parsePayload(json: JSONObject): GmailPayloadDto {
        return GmailPayloadDto(
            mimeType = json.optStringOrNull("mimeType"),
            filename = json.optStringOrNull("filename"),
            headers = json.optJSONArray("headers").orEmpty().mapObjects {
                GmailHeaderDto(it.optString("name"), it.optString("value"))
            },
            body = json.optJSONObject("body")?.let {
                GmailBodyDto(
                    size = it.optInt("size"),
                    data = it.optStringOrNull("data"),
                    attachmentId = it.optStringOrNull("attachmentId")
                )
            },
            parts = json.optJSONArray("parts").orEmpty().mapObjects(::parsePayload)
        )
    }
}

private fun JSONObject.optStringOrNull(name: String): String? = optString(name).takeIf { it.isNotBlank() }

private fun JSONArray?.orEmpty(): JSONArray = this ?: JSONArray()

private inline fun <T> JSONArray.mapObjects(mapper: (JSONObject) -> T): List<T> {
    val list = mutableListOf<T>()
    for (index in 0 until length()) {
        optJSONObject(index)?.let { list += mapper(it) }
    }
    return list
}
