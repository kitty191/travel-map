package com.tripmap.app.engine

import com.tripmap.app.model.LatLngPoint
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
    internal const val MAX_DECOMPRESSED_BYTES = 256 * 1024
    private const val MAX_STOPS = 50
    private const val MAX_TRAVELERS = 20

    private val CONTIGUOUS_TOKEN_REGEX = Regex("TRIP1://([A-Za-z0-9_-]+)")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun canEncode(trip: Trip): Boolean = trip.stops.isNotEmpty() && trip.travelers.isNotEmpty()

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
            trimmed.contains(PREFIX) -> extractAndDecompressToken(trimmed)
            trimmed.startsWith("{") -> {
                val bytes = trimmed.toByteArray(Charsets.UTF_8)
                require(bytes.size <= MAX_DECOMPRESSED_BYTES) { "行程数据过大，已拒绝导入" }
                trimmed
            }
            else -> error("无法识别的行程码，请确认完整复制了 TRIP1:// 开头的口令")
        }

        val parsed = json.decodeFromString<Trip>(payload)
        validateAndSanitize(parsed)
    }

    private fun extractAndDecompressToken(text: String): String {
        // Attempt 1: exact contiguous Base64URL token after TRIP1:// (stops cleanly at spaces or Chinese punctuation)
        val directMatch = CONTIGUOUS_TOKEN_REGEX.find(text)?.groupValues?.getOrNull(1)
        if (!directMatch.isNullOrEmpty()) {
            val directAttempt = runCatching { decodeAndGunzipBounded(directMatch) }
            if (directAttempt.isSuccess) return directAttempt.getOrThrow()
        }

        // Attempt 2: support line-wrapped tokens copied from chat messages where only line breaks split the Base64 body
        val start = text.indexOf(PREFIX) + PREFIX.length
        val wrapped = text.substring(start)
            .replace("\r", "")
            .replace("\n", "")
            .takeWhile { it.isLetterOrDigit() || it == '-' || it == '_' }
        require(wrapped.isNotEmpty()) { "行程码格式无效，请重新完整复制" }
        return decodeAndGunzipBounded(wrapped)
    }

    private fun decodeAndGunzipBounded(base64Token: String): String {
        val compressed = Base64.getUrlDecoder().decode(base64Token)
        require(compressed.size <= MAX_DECOMPRESSED_BYTES) { "行程码体积过大，已拒绝导入" }

        GZIPInputStream(ByteArrayInputStream(compressed)).use { gis ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var total = 0
            while (true) {
                val read = gis.read(buffer)
                if (read < 0) break
                total += read
                require(total <= MAX_DECOMPRESSED_BYTES) { "行程码解压后超出安全限制，已拒绝导入" }
                out.write(buffer, 0, read)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    private fun validateAndSanitize(trip: Trip): Trip {
        require(trip.stops.isNotEmpty()) { "导入的行程不包含任何途经景点" }
        require(trip.stops.size <= MAX_STOPS) { "导入的行程景点过多（上限 $MAX_STOPS 个）" }
        require(trip.travelers.isNotEmpty()) { "导入的行程不包含任何同行成员" }
        require(trip.travelers.size <= MAX_TRAVELERS) { "导入的行程成员过多（上限 $MAX_TRAVELERS 人）" }

        trip.stops.forEach { stop ->
            require(isValidLatLng(stop.point)) { "景点「${stop.name}」坐标无效" }
        }
        trip.travelers.forEach { traveler ->
            require(isValidLatLng(traveler.origin.point)) { "成员「${traveler.name}」起点坐标无效" }
        }

        val cleanTitle = trip.title.trim().take(48).ifEmpty { "导入行程" }
        val cleanCity = trip.city.trim().take(20).ifEmpty { "广州" }
        val sanitizedTravelers = trip.travelers.map { t ->
            t.copy(
                name = t.name.trim().take(24).ifEmpty { "成员" },
                departMinuteOfDay = t.departMinuteOfDay.coerceIn(0, 23 * 60 + 59)
            )
        }
        val sanitizedStops = trip.stops.map { s ->
            s.copy(
                name = s.name.trim().take(40).ifEmpty { "未命名景点" },
                stayMinutes = s.stayMinutes.coerceIn(0, 480)
            )
        }
        val validSharedKeys = buildSet {
            for (i in 0 until sanitizedStops.lastIndex) {
                add("${sanitizedStops[i].id}->${sanitizedStops[i + 1].id}")
            }
        }
        val firstStopId = sanitizedStops.firstOrNull()?.id
        val validAllLegKeys = buildSet {
            addAll(validSharedKeys)
            if (firstStopId != null) {
                sanitizedTravelers.forEach { t -> add("approach:${t.id}->$firstStopId") }
            }
        }

        return trip.copy(
            id = "imported_${UUID.randomUUID().toString().take(8)}",
            title = if (cleanTitle.endsWith("(导入)")) cleanTitle else "$cleanTitle (导入)",
            city = cleanCity,
            targetMeetMinuteOfDay = trip.targetMeetMinuteOfDay.coerceIn(0, 23 * 60 + 59),
            bufferMinutes = trip.bufferMinutes.coerceIn(0, 30),
            travelers = sanitizedTravelers,
            stops = sanitizedStops,
            sharedLegModes = trip.sharedLegModes.filterKeys { it in validSharedKeys },
            selectedOptionIndices = trip.selectedOptionIndices.filterKeys { it in validAllLegKeys }
        )
    }

    private fun isValidLatLng(pt: LatLngPoint): Boolean {
        return pt.lat.isFinite() && pt.lng.isFinite() &&
            pt.lat in -90.0..90.0 && pt.lng in -180.0..180.0
    }
}
