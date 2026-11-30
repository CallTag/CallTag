package id.calltag.app.data.remote

import com.google.gson.JsonParser
import retrofit2.HttpException

private const val MAX_SERVER_ERROR_LEN = 240

internal fun extractServerErrorMessageFromBody(rawBody: String?): String? {
    val trimmed = rawBody?.trim().orEmpty()
    if (!trimmed.startsWith("{")) return null
    val msg = runCatching {
        val elem = JsonParser.parseString(trimmed)
        if (!elem.isJsonObject) return null
        val field = elem.asJsonObject.get("message") ?: return null
        if (field.isJsonNull || !field.isJsonPrimitive) return null
        field.asString.trim()
    }.getOrNull().orEmpty()
    if (msg.isBlank()) return null
    return if (msg.length > MAX_SERVER_ERROR_LEN) msg.take(MAX_SERVER_ERROR_LEN) else msg
}

internal fun extractServerErrorMessage(error: HttpException): String? {
    val raw = runCatching { error.response()?.errorBody()?.string() }.getOrNull()
    return extractServerErrorMessageFromBody(raw)
}

