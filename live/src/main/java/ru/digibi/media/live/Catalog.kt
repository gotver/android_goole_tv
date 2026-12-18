package ru.digibi.media.live

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal const val DIGIBI_URL = "https://media.digibi.ru/cgi-bin/tv"

internal data class Channel(
    val id: String,
    val name: String,
    val group: String,
    val url: String,
    val logo: String = "",
    val number: Int = 0,
    val epgId: Long = 0,
    val archiveHours: Int = 0,
    val hls: Boolean = false,
) {
    fun toJson() = JSONObject().put("id", id).put("name", name).put("group", group)
        .put("url", url).put("logo", logo).put("number", number).put("epgId", epgId)
        .put("archiveHours", archiveHours).put("hls", hls)

    companion object {
        fun fromJson(json: JSONObject) = Channel(
            json.getString("id"), json.getString("name"), json.getString("group"),
            json.getString("url"), json.optString("logo"), json.optInt("number"),
            json.optLong("epgId"), json.optInt("archiveHours"), json.optBoolean("hls"),
        )
    }
}

internal data class Programme(
    val id: Long,
    val name: String,
    val startsAt: Long,
    val endsAt: Long,
    val description: String,
    val current: Boolean,
    val archiveUrl: String,
    val archiveOffset: Int,
)

internal data class Schedule(val date: String, val programmes: List<Programme>)

internal object Catalog {
    private val attribute = Regex("([\\w-]+)=(?:\"([^\"]*)\"|'([^']*)'|([^\\s,]+))")

    fun load(source: String): List<Channel> {
        val (body, effectiveUrl) = download(source)
        if (source == DIGIBI_URL) {
            val json = JSONObject(body)
            return json.getJSONArray("channels").objects().map { item ->
                val id = item.getLong("id")
                val logo = item.optString("logo_url")
                Channel(
                    id = "digibi-$id",
                    name = item.getString("name"),
                    group = item.optString("genre_title").replaceFirstChar { it.titlecase() }
                        .ifBlank { "Другие" },
                    url = item.optString("stream_url").takeIf(::isWebUrl).orEmpty(),
                    logo = logo.takeIf(::isWebUrl).orEmpty(),
                    number = item.optInt("number"),
                    epgId = id,
                    archiveHours = item.optInt("tv_archive_duration").takeIf {
                        item.optBoolean("enable_tv_archive")
                    } ?: 0,
                    hls = isHlsUrl(item.optString("stream_url")),
                )
            }
        }

        return parsePlaylist(body, effectiveUrl, source)
    }

    fun schedule(channel: Channel, date: String): Schedule {
        val dateQuery = if (date.isBlank()) "" else "&date=${URLEncoder.encode(date, "UTF-8")}"
        val (body) = download("$DIGIBI_URL?action=epg&channel_id=${channel.epgId}$dateQuery")
        val json = JSONObject(body)
        return Schedule(json.getString("date"), json.getJSONArray("epg").objects().map {
            Programme(
                it.getLong("id"), it.getString("name"), it.getLong("start_time"),
                it.getLong("end_time"), it.optString("description"), it.optBoolean("is_current"),
                it.optString("archive_start_url").takeIf { url ->
                    it.optBoolean("has_archive") && isWebUrl(url)
                }.orEmpty(),
                it.optInt("archive_start_offset_seconds"),
            )
        })
    }

    fun parsePlaylist(body: String, source: String, playlistKey: String): List<Channel> {
        val lines = body.lineSequence().map { it.trim().trimStart('\uFEFF') }.toList()
        require(lines.firstOrNull { it.isNotBlank() }?.startsWith("#EXTM3U", true) == true)
        if (lines.any { it.startsWith("#EXT-X-TARGETDURATION:") || it.startsWith("#EXT-X-STREAM-INF:") }) {
            val name = URI(source).path.substringAfterLast('/').substringBeforeLast('.')
            return listOf(Channel(playlistId(playlistKey, playlistKey), name.ifBlank { "Прямой эфир" }, "Другие", source, hls = true))
        }

        val channels = mutableListOf<Channel>()
        var attributes = emptyMap<String, String>()
        var title = ""
        var group = ""
        for (line in lines) {
            when {
                line.startsWith("#EXTINF:", true) -> {
                    val comma = metadataEnd(line)
                    attributes = attribute.findAll(line.substring(0, comma)).associate { match ->
                        match.groupValues[1].lowercase(Locale.ROOT) to
                            match.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
                    }
                    title = line.drop(comma + 1).trim()
                    group = attributes["group-title"].orEmpty()
                }
                line.startsWith("#EXTGRP:", true) -> group = line.substringAfter(':').trim()
                line.isNotEmpty() && !line.startsWith('#') -> {
                    val url = resolve(source, line)
                    if (url.isNotEmpty()) {
                        val name = title.ifBlank { attributes["tvg-name"].orEmpty() }
                            .ifBlank { URI(url).path.substringAfterLast('/').substringBeforeLast('.') }
                            .ifBlank { "Канал ${channels.size + 1}" }
                        val key = attributes["tvg-id"].orEmpty().takeIf { it.isNotBlank() }
                            ?.let { "$it\n$group\n$name" } ?: url
                        channels += Channel(
                            playlistId(playlistKey, key),
                            name, group.ifBlank { "Другие" }, url,
                            resolve(source, attributes["tvg-logo"].orEmpty()),
                            attributes["tvg-chno"]?.toIntOrNull() ?: 0,
                            hls = isHlsUrl(url),
                        )
                    }
                    attributes = emptyMap()
                    title = ""
                    group = ""
                }
            }
        }
        return channels.distinctBy(Channel::id)
    }

    private fun metadataEnd(line: String): Int {
        var quote: Char? = null
        line.forEachIndexed { index, char ->
            if (quote == char) quote = null
            else if (quote == null) {
                if (char == ',') return index
                if (char == '"' || char == '\'') quote = char
            }
        }
        return line.length
    }

    private fun isHlsUrl(url: String): Boolean = runCatching { URI(url).path.endsWith(".m3u8", true) }.getOrDefault(false)

    private fun playlistId(source: String, key: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest("$source\n$key".toByteArray())
        return "m3u-" + hash.take(12).joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    private fun resolve(source: String, value: String): String = if (value.isBlank()) "" else {
        runCatching { URI(source).resolve(value).toString() }.getOrDefault("").takeIf(::isWebUrl).orEmpty()
    }

    private fun download(source: String): Pair<String, String> {
        require(isWebUrl(source))
        val connection = URL(source).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 6_000
            connection.readTimeout = 8_000
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val text = StringBuilder()
                val buffer = CharArray(8_192)
                while (true) {
                    val length = reader.read(buffer)
                    if (length < 0) break
                    check(text.length + length <= 8_000_000) { "Playlist is too large" }
                    text.append(buffer, 0, length)
                }
                text.toString().trimStart('\uFEFF')
            }
            return body to connection.url.toString()
        } finally {
            connection.disconnect()
        }
    }
}

internal fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)

internal fun isWebUrl(text: String): Boolean = runCatching {
    val uri = URI(text)
    uri.host != null && (uri.scheme.equals("http", true) || uri.scheme.equals("https", true))
}.getOrDefault(false)

internal fun wallClockFormat(pattern: String) = SimpleDateFormat(pattern, Locale.ROOT).apply {
    timeZone = TimeZone.getTimeZone("UTC")
    isLenient = false
}

internal fun epgTimeFormat(pattern: String) = SimpleDateFormat(pattern, Locale.ROOT).apply {
    timeZone = TimeZone.getTimeZone("Asia/Barnaul")
}

internal fun shiftDate(date: String, days: Int): String = if (date.isBlank()) "" else {
    val format = wallClockFormat("yyyy-MM-dd")
    format.format(Date(requireNotNull(format.parse(date)).time + days * 86_400_000L))
}
