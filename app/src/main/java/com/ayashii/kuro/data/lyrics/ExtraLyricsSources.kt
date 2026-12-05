package com.ayashii.kuro.data.lyrics

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Sumber lirik tambahan (ide dari Metrolist, kode ditulis sendiri):
 * KuGou, Unison, lrc.red, dan lirik bawaan YouTube Music.
 */
object ExtraLyricsSources {

    class Result(val data: LyricsData?, val error: Boolean)

    val NAMES = listOf("KuGou", "Unison", "lrc.red", "YouTube Music")

    private const val UA = "Sailys/1.0 (https://github.com/sainichi01/sailys)"
    private const val YTM_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    private const val YTM_VERSION = "1.20260401.01.00"
    private const val YTM_ORIGIN = "https://music.youtube.com"

    private val CREDIT_REGEX = Regex(
        "^(?:作词|作曲|词|曲|编曲|制作人|词曲|填词|混音|录音|监制|Lyrics|Composer|Composed by|Written by|Arranger|Producer)\\s*[:：]",
        RegexOption.IGNORE_CASE
    )
    private val TS_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun fetch(
        name: String,
        client: OkHttpClient,
        trackId: String,
        title: String,
        artist: String,
        cleanTitle: String,
        cleanArtist: String,
        durationSec: Long
    ): Result {
        val c = client.newBuilder().callTimeout(9, TimeUnit.SECONDS).build()
        return try {
            when (name) {
                "KuGou" -> kugou(c, trackId, title, artist, cleanTitle, cleanArtist, durationSec)
                "Unison" -> unison(c, trackId, title, artist, cleanTitle, durationSec)
                "lrc.red" -> lrcRed(c, trackId, title, artist, cleanTitle, cleanArtist, durationSec)
                "YouTube Music" -> youtube(c, trackId, title, artist)
                else -> Result(null, false)
            }
        } catch (_: Exception) {
            Result(null, true)
        }
    }

    // ---------- util ----------

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun hardError(code: Int) = code >= 500 || code == 429

    private fun get(c: OkHttpClient, url: String, ua: String = UA): Pair<Int, String?> {
        val req = Request.Builder().url(url)
            .header("User-Agent", ua)
            .header("Accept", "application/json")
            .get().build()
        return c.newCall(req).execute().use { it.code to it.body?.string() }
    }

    private fun findKey(node: Any?, key: String): Any? {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) return node.opt(key)
                val keys = node.keys()
                while (keys.hasNext()) {
                    val r = findKey(node.opt(keys.next()), key)
                    if (r != null) return r
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val r = findKey(node.opt(i), key)
                    if (r != null) return r
                }
            }
        }
        return null
    }

    private fun findBrowseId(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val b = node.optString("browseId", "")
                if (b.startsWith("MPLYt")) return b
                val keys = node.keys()
                while (keys.hasNext()) {
                    val r = findBrowseId(node.opt(keys.next()))
                    if (r != null) return r
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val r = findBrowseId(node.opt(i))
                    if (r != null) return r
                }
            }
        }
        return null
    }

    private fun isSyncedLines(lines: List<LyricLine>) = lines.any { it.timeMs >= 0L }

    private fun norm(s: String?): String =
        (s ?: "").lowercase().replace(Regex("""[^\p{L}\p{N}]"""), "")

    // ---------- KuGou ----------

    private fun kgTitle(t: String): String = t
        .replace(Regex("""\([^)]*\)"""), "")
        .replace(Regex("""（[^）]*）"""), "")
        .replace(Regex("""「[^」]*」"""), "")
        .replace(Regex("""『[^』]*』"""), "")
        .replace(Regex("""《[^》]*》"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun kgArtist(a: String): String = a
        .replace(", ", "、").replace(" & ", "、")
        .replace(Regex("""\([^)]*\)"""), "")
        .replace(Regex("""（[^）]*）"""), "")
        .trim()

    private fun kugou(
        c: OkHttpClient, trackId: String, title: String, artist: String,
        cleanTitle: String, cleanArtist: String, dur: Long
    ): Result {
        val t = kgTitle(cleanTitle.ifBlank { title }).ifBlank { cleanTitle.ifBlank { title } }
        val a = kgArtist(cleanArtist.ifBlank { artist })
        val queries = LinkedHashSet<String>()
        if (a.isNotBlank()) queries.add("$t - $a")
        queries.add(t)
        var err = false
        for (q in queries) {
            if (q.isBlank()) continue
            var url = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=" + enc(q)
            if (dur > 0) url += "&duration=" + (dur * 1000)
            val (code, body) = get(c, url)
            if (code != 200 || body.isNullOrBlank()) {
                if (hardError(code)) err = true
                continue
            }
            val cands = JSONObject(body).optJSONArray("candidates") ?: continue
            var bestId = 0L
            var bestKey = ""
            var bestDiff = Double.MAX_VALUE
            for (i in 0 until cands.length()) {
                val o = cands.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                val key = o.optString("accesskey", "")
                if (id == 0L || key.isBlank()) continue
                val d = o.optDouble("duration", 0.0)
                val known = dur > 0 && d > 0.0
                val diff = if (known) minOf(Math.abs(d - dur), Math.abs(d - dur * 1000.0) / 1000.0) else 0.0
                if (known && diff > 8.0) continue
                if (diff < bestDiff) {
                    bestDiff = diff; bestId = id; bestKey = key
                }
            }
            if (bestKey.isBlank()) continue
            val dl = "https://lyrics.kugou.com/download?fmt=lrc&charset=utf8&client=pc&ver=1&id=$bestId&accesskey=" + enc(bestKey)
            val (code2, body2) = get(c, dl)
            if (code2 != 200 || body2.isNullOrBlank()) {
                if (hardError(code2)) err = true
                continue
            }
            val content = JSONObject(body2).optString("content", "")
            if (content.isBlank()) continue
            val lrc = String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)
            val filtered = lrc.lineSequence().filterNot { line ->
                TS_REGEX.containsMatchIn(line) && CREDIT_REGEX.containsMatchIn(line.replace(TS_REGEX, "").trim())
            }.joinToString("\n")
            val lines = LrcParser.sanitizeLines(LrcParser.parse(filtered))
            if (lines.isEmpty()) continue
            return Result(LyricsData(trackId, title, artist, lines, true, "KuGou"), false)
        }
        return Result(null, err)
    }

    // ---------- Unison ----------

    private fun unison(
        c: OkHttpClient, trackId: String, title: String, artist: String,
        cleanTitle: String, dur: Long
    ): Result {
        val urls = ArrayList<String>()
        if (VIDEO_ID_REGEX.matches(trackId)) urls.add("https://unison.boidu.dev/lyrics?v=" + enc(trackId))
        val t = cleanTitle.ifBlank { title }
        if (t.isNotBlank()) {
            var u = "https://unison.boidu.dev/lyrics?song=" + enc(t)
            if (artist.isNotBlank()) u += "&artist=" + enc(artist)
            if (dur > 0) u += "&duration=$dur"
            urls.add(u)
        }
        var err = false
        for (url in urls) {
            val (code, body) = get(c, url)
            if (code != 200 || body.isNullOrBlank()) {
                if (hardError(code)) err = true
                continue
            }
            val root = JSONObject(body)
            if (!root.optBoolean("success", false)) continue
            val data = root.optJSONObject("data") ?: continue
            val text = data.optString("lyrics", "")
            if (text.isBlank()) continue
            val format = data.optString("format", "").lowercase()
            val lines = when (format) {
                "ttml" -> BetterLyricsTtml.parse(text)
                "lrc" -> LrcParser.parse(text)
                else -> LrcParser.parsePlain(text)
            }.let { LrcParser.sanitizeLines(it) }
            if (lines.isEmpty()) continue
            return Result(LyricsData(trackId, title, artist, lines, isSyncedLines(lines), "Unison"), false)
        }
        return Result(null, err)
    }

    // ---------- lrc.red ----------

    private fun lrcRed(
        c: OkHttpClient, trackId: String, title: String, artist: String,
        cleanTitle: String, cleanArtist: String, dur: Long
    ): Result {
        val t = cleanTitle.ifBlank { title }
        if (t.isBlank()) return Result(null, false)
        val queries = LinkedHashSet<String>()
        queries.add("$t $cleanArtist".trim())
        queries.add(t)
        val targetTitle = norm(t)
        var err = false
        for (q in queries) {
            val (code, body) = get(c, "https://lrc.red/api/v1?q=" + enc(q))
            if (code != 200 || body.isNullOrBlank()) {
                if (hardError(code)) err = true
                continue
            }
            val results = JSONObject(body).optJSONArray("results") ?: continue
            var bestUrl: String? = null
            var bestDiff = Double.MAX_VALUE
            for (i in 0 until results.length()) {
                val o = results.optJSONObject(i) ?: continue
                val url = o.optString("lyricsUrl", "")
                if (url.isBlank()) continue
                val itemTitle = norm(o.optString("track_name", ""))
                if (targetTitle.isNotEmpty() && itemTitle.isNotEmpty() &&
                    !(itemTitle.contains(targetTitle) || targetTitle.contains(itemTitle))
                ) continue
                val d = o.optDouble("duration", 0.0)
                val known = dur > 0 && d > 0.0
                val diff = if (known) Math.abs(d - dur) else 0.0
                if (known && diff > 3.0) continue
                if (diff < bestDiff) {
                    bestDiff = diff; bestUrl = url
                }
            }
            val chosen = bestUrl ?: continue
            val full = if (chosen.startsWith("/")) "https://lrc.red$chosen" else chosen
            val (code2, body2) = get(c, full)
            if (code2 != 200 || body2.isNullOrBlank()) {
                if (hardError(code2)) err = true
                continue
            }
            val lines = LrcParser.sanitizeLines(BetterLyricsTtml.parse(body2))
            if (lines.isEmpty()) continue
            return Result(LyricsData(trackId, title, artist, lines, isSyncedLines(lines), "lrc.red"), false)
        }
        return Result(null, err)
    }

    // ---------- YouTube Music ----------

    private fun ytPost(
        c: OkHttpClient, endpoint: String, body: JSONObject,
        clientName: String, clientId: String, version: String, ua: String
    ): JSONObject? {
        val req = Request.Builder()
            .url("$YTM_ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
            .header("Content-Type", "application/json")
            .header("User-Agent", ua)
            .header("Origin", YTM_ORIGIN)
            .header("Referer", "$YTM_ORIGIN/")
            .header("X-Origin", YTM_ORIGIN)
            .header("X-YouTube-Client-Name", clientId)
            .header("X-YouTube-Client-Version", version)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return c.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()?.let { JSONObject(it) }
        }
    }

    private fun ytContext(clientName: String, version: String, android: Boolean): JSONObject =
        JSONObject().put(
            "client",
            JSONObject().apply {
                put("clientName", clientName)
                put("clientVersion", version)
                put("hl", "en")
                put("gl", "US")
                if (android) put("androidSdkVersion", 34)
            }
        )

    private fun youtube(c: OkHttpClient, trackId: String, title: String, artist: String): Result {
        if (!VIDEO_ID_REGEX.matches(trackId)) return Result(null, false)
        val next = ytPost(
            c, "next",
            JSONObject().put("context", ytContext("WEB_REMIX", YTM_VERSION, false)).put("videoId", trackId),
            "WEB_REMIX", "67", YTM_VERSION, YTM_UA
        ) ?: return Result(null, false)
        val browseId = findBrowseId(next) ?: return Result(null, false)

        // 1) lirik bertanda waktu lewat klien Android Music
        try {
            val androidRes = ytPost(
                c, "browse",
                JSONObject().put("context", ytContext("ANDROID_MUSIC", "8.25.52", true)).put("browseId", browseId),
                "ANDROID_MUSIC", "21", "8.25.52",
                "com.google.android.apps.youtube.music/8.25.52 (Linux; U; Android 14) gzip"
            )
            val arr = androidRes?.let { findKey(it, "timedLyricsData") as? JSONArray }
            if (arr != null) {
                val lines = ArrayList<LyricLine>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val text = o.optString("lyricLine", "")
                    if (text.isBlank()) continue
                    val cue = o.optJSONObject("cueRange")
                    val start = cue?.optString("startTimeMilliseconds", "")?.toLongOrNull() ?: 0L
                    val end = cue?.optString("endTimeMilliseconds", "")?.toLongOrNull() ?: 0L
                    lines.add(LyricLine(timeMs = start, text = text, endTimeMs = if (end > start) end else null))
                }
                val clean = LrcParser.sanitizeLines(lines)
                if (clean.isNotEmpty() && clean.any { it.timeMs > 0L }) {
                    return Result(LyricsData(trackId, title, artist, clean, true, "YouTube Music"), false)
                }
            }
        } catch (_: Exception) {
        }

        // 2) cadangan: lirik biasa (tanpa waktu)
        val web = ytPost(
            c, "browse",
            JSONObject().put("context", ytContext("WEB_REMIX", YTM_VERSION, false)).put("browseId", browseId),
            "WEB_REMIX", "67", YTM_VERSION, YTM_UA
        ) ?: return Result(null, false)
        val shelf = findKey(web, "musicDescriptionShelfRenderer") as? JSONObject ?: return Result(null, false)
        val runs = shelf.optJSONObject("description")?.optJSONArray("runs") ?: return Result(null, false)
        val sb = StringBuilder()
        for (i in 0 until runs.length()) sb.append(runs.optJSONObject(i)?.optString("text", "") ?: "")
        val plain = sb.toString()
        if (plain.isBlank()) return Result(null, false)
        val lines = LrcParser.parsePlain(plain)
        if (lines.isEmpty()) return Result(null, false)
        return Result(LyricsData(trackId, title, artist, lines, false, "YouTube Music"), false)
    }
}
