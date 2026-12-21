package com.tripmap.app.engine

import com.tripmap.app.model.Trip
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object TripShareCodec {
    private const val PREFIX = "TRIP1://"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(trip: Trip): String {
        val rawBytes = json.encodeToString(trip).toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(rawBytes) }
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(baos.toByteArray())
        return "$PREFIX$encoded"
    }

    fun decode(input: String): Result<Trip> = runCatching {
        val trimmed = input.trim()
        val payload = when {
            trimmed.startsWith(PREFIX) -> {
                val b64 = trimmed.removePrefix(PREFIX).replace("\\s+".toRegex(), "")
                val compressed = Base64.getUrlDecoder().decode(b64)
                GZIPInputStream(ByteArrayInputStream(compressed)).bufferedReader(Charsets.UTF_8).use {
                    it.readText()
                }
            }
            trimmed.contains(PREFIX) -> {
                val start = trimmed.indexOf(PREFIX) + PREFIX.length
                val token = trimmed.substring(start).takeWhile { !it.isWhitespace() }
                val compressed = Base64.getUrlDecoder().decode(token)
                GZIPInputStream(ByteArrayInputStream(compressed)).bufferedReader(Charsets.UTF_8).use {
                    it.readText()
                }
            }
            trimmed.startsWith("{") -> trimmed
            else -> error("无法识别的行程码，请确认完整复制了 TRIP1:// 开头的口令")
        }

        val parsed = json.decodeFromString<Trip>(payload)
        parsed.copy(
            id = "imported_${UUID.randomUUID().toString().take(8)}",
            title = if (parsed.title.endsWith("(导入)")) parsed.title else "${parsed.title} (导入)"
        )
    }
}
