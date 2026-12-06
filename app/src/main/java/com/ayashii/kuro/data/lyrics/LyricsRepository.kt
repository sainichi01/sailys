package com.ayashii.kuro.data.lyrics

import android.content.Context
import android.util.Log
import android.util.LruCache
import com.ayashii.kuro.data.settings.LyricsLanguage
import com.ayashii.kuro.data.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

class LyricsRepository(private val context: Context) {

    private val httpClient = com.ayashii.kuro.data.remote.HttpClientProvider.client

    private val memCache = LruCache<String, LyricsData>(100)
    private val negativeCache = LruCache<String, Long>(200)
    private val NEGATIVE_CACHE_TTL = 7 * 24 * 60 * 60 * 1000L
    private val appContext = context.applicationContext
    private val diskCacheDir = File(appContext.cacheDir, "lyrics_cache_v11").apply {
        mkdirs()
    }

    init {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            try {
                val srcFlag = File(diskCacheDir, ".src2")
                if (!srcFlag.exists()) {
                    diskCacheDir.listFiles { f -> f.name.endsWith(".empty") }?.forEach { it.delete() }
                    srcFlag.createNewFile()
                }
            } catch (_: Exception) {}
            try {
                for (v in 4..10) {
                    val oldCache = File(appContext.cacheDir, "lyrics_cache_v$v")
                    if (oldCache.exists()) oldCache.deleteRecursively()
                }
            } catch (_: Exception) {}
        }
    }

    private sealed class LyricsFetchResult {
        data class Success(val data: LyricsData) : LyricsFetchResult()
        object Empty : LyricsFetchResult()
        object Error : LyricsFetchResult()
    }

    private fun resolveTargetLang(): LyricsLanguage {
        return try {
            SettingsManager.getInstance().lyricsLanguage.value
        } catch (_: Throwable) {
            LyricsLanguage.INDONESIAN
        }
    }

    suspend fun getLyrics(
        trackId: String,
        title: String,
        artist: String,
        durationSeconds: Long = 0L,
        autoTranslate: Boolean = true
    ): LyricsData? = withContext(Dispatchers.IO) {
        val targetLang = resolveTargetLang()
        val cacheKey = "${trackId}_${targetLang.deeplCode}"

        synchronized(negativeCache) {
            val emptyAt = negativeCache.get(trackId)
            if (emptyAt != null && System.currentTimeMillis() - emptyAt < NEGATIVE_CACHE_TTL) {
                return@withContext null
            }
        }

        synchronized(memCache) {
            if (autoTranslate) {
                memCache.get(cacheKey)?.let { return@withContext it }
            } else {
                memCache.get(trackId)?.let { return@withContext it }
            }
        }

        val langDiskFile = File(diskCacheDir, "${trackId}_${targetLang.deeplCode}.json")
        val baseDiskFile = File(diskCacheDir, "$trackId.json")

        if (autoTranslate && langDiskFile.exists()) {
            try {
                val cached = parseLyricsJson(langDiskFile.readText())
                if (cached != null && cached.lines.any { !it.translation.isNullOrBlank() }) {
                    synchronized(memCache) {
                        memCache.put(cacheKey, cached)
                    }
                    return@withContext cached
                } else {
                    langDiskFile.delete()
                }
            } catch (e: Exception) {
                Log.d("LyricsRepository", "Disk cache read error: ${e.message}")
            }
        }

        if (baseDiskFile.exists()) {
            try {
                val cached = parseLyricsJson(baseDiskFile.readText())
                if (cached != null) {
                    if (!autoTranslate) {
                        synchronized(memCache) { memCache.put(trackId, cached) }
                        return@withContext cached
                    }
                    val translatedLines = translateLines(cached.lines, targetLang)
                    val localized = cached.copy(lines = translatedLines)
                    val hasTranslation = translatedLines.any { !it.translation.isNullOrBlank() }
                    synchronized(memCache) {
                        memCache.put(trackId, cached)
                        if (hasTranslation) {
                            memCache.put(cacheKey, localized)
                        }
                    }
                    if (hasTranslation) {
                        try {
                            langDiskFile.writeText(serializeLyricsJson(localized))
                        } catch (_: Exception) {}
                    }
                    return@withContext localized
                } else {
                    baseDiskFile.delete()
                }
            } catch (e: Exception) {
                Log.d("LyricsRepository", "Base disk cache read error: ${e.message}")
            }
        }

        val emptyMarker = File(diskCacheDir, "$trackId.empty")
        if (emptyMarker.exists() && System.currentTimeMillis() - emptyMarker.lastModified() < NEGATIVE_CACHE_TTL) {
            synchronized(negativeCache) { negativeCache.put(trackId, emptyMarker.lastModified()) }
            return@withContext null
        }

        val cleanTitle = cleanSearchTerm(title)
        val cleanArtist = cleanSearchTerm(artist)

        val betterResult = fetchFromBetterLyrics(trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
        var lyrics: LyricsData? = null
        if (betterResult is LyricsFetchResult.Success) {
            val betterLines = LrcParser.sanitizeLines(betterResult.data.lines)
            if (isValidLyricsLines(betterLines)) {
                lyrics = betterResult.data.copy(lines = betterLines, source = "BetterLyrics")
            }
        }

        val liriqoResult: LyricsFetchResult = if (lyrics == null) {
            fetchFromLiriqo(trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
        } else {
            LyricsFetchResult.Empty
        }

        if (liriqoResult is LyricsFetchResult.Success) {
            val sanitizedLines = LrcParser.sanitizeLines(liriqoResult.data.lines)
            if (isValidLyricsLines(sanitizedLines)) {
                lyrics = liriqoResult.data.copy(lines = sanitizedLines, source = "Liriqo")
            }
        }

        var fallbackResult: LyricsFetchResult? = null
        if (lyrics == null || !lyrics.isSynced) {
            val fb = fetchFromLrcLib(trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
            fallbackResult = fb
            if (fb is LyricsFetchResult.Success && (lyrics == null || fb.data.isSynced)) {
                val fbLines = LrcParser.sanitizeLines(fb.data.lines)
                if (isValidLyricsLines(fbLines)) {
                    lyrics = fb.data.copy(lines = fbLines, source = "LrcLib")
                }
            }
        }

        var simpResult: LyricsFetchResult? = null
        if (lyrics == null || !lyrics.isSynced) {
            val sm = fetchFromSimpMusic(trackId, title, artist, durationSeconds)
            simpResult = sm
            if (sm is LyricsFetchResult.Success) {
                lyrics = sm.data.copy(source = "SimpMusic")
            }
        }

        var extraHadError = false
        if (lyrics == null || !lyrics.isSynced) {
            val extraResults = coroutineScope {
                ExtraLyricsSources.NAMES.map { n ->
                    n to async {
                        fetchExtra(n, trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
                    }
                }.map { (n, d) -> n to d.await() }
            }
            for ((n, r) in extraResults) {
                if (r is LyricsFetchResult.Error) extraHadError = true
                if (r is LyricsFetchResult.Success) {
                    val ls = LrcParser.sanitizeLines(r.data.lines)
                    if (isValidLyricsLines(ls) && (lyrics == null || (r.data.isSynced && !lyrics.isSynced))) {
                        lyrics = r.data.copy(lines = ls, source = n)
                    }
                }
            }
        }

        if (lyrics != null) {
            try {
                pruneDiskCacheIfNeeded()
                baseDiskFile.writeText(serializeLyricsJson(lyrics))
                if (emptyMarker.exists()) emptyMarker.delete()
            } catch (_: Exception) {}

            val rawLyrics = lyrics
            var translatedReady = false
            if (autoTranslate && lyrics.lines.isNotEmpty()) {
                val translatedLines = translateLines(lyrics.lines, targetLang)
                lyrics = lyrics.copy(lines = translatedLines)
                translatedReady = translatedLines.any { !it.translation.isNullOrBlank() }
                if (translatedReady) {
                    try {
                        langDiskFile.writeText(serializeLyricsJson(lyrics))
                    } catch (_: Exception) {}
                }
            }

            synchronized(memCache) {
                memCache.put(trackId, rawLyrics)
                if (autoTranslate && translatedReady) {
                    memCache.put(cacheKey, lyrics)
                }
            }
        } else {
            val liriqoVerifiedEmpty = liriqoResult is LyricsFetchResult.Empty || liriqoResult is LyricsFetchResult.Success
            val hadNetworkError = betterResult is LyricsFetchResult.Error || liriqoResult is LyricsFetchResult.Error || fallbackResult is LyricsFetchResult.Error || simpResult is LyricsFetchResult.Error || extraHadError

            if (!hadNetworkError && liriqoVerifiedEmpty) {
                synchronized(negativeCache) { negativeCache.put(trackId, System.currentTimeMillis()) }
                try {
                    if (!emptyMarker.createNewFile()) {
                        emptyMarker.setLastModified(System.currentTimeMillis())
                    }
                } catch (_: Exception) {}
            }
        }

        lyrics
    }

    /** Ambil lirik hanya dari satu sumber pilihan pengguna, lalu simpan sebagai lirik lagu itu. */
    suspend fun getLyricsFromSource(
        source: String,
        trackId: String,
        title: String,
        artist: String,
        durationSeconds: Long = 0L
    ): LyricsData? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanSearchTerm(title)
        val cleanArtist = cleanSearchTerm(artist)
        val result = when (source) {
            "BetterLyrics" -> fetchFromBetterLyrics(trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
            "Liriqo" -> fetchFromLiriqo(trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
            "LrcLib" -> fetchFromLrcLib(trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
            "SimpMusic" -> fetchFromSimpMusic(trackId, title, artist, durationSeconds)
            in ExtraLyricsSources.NAMES -> fetchExtra(source, trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
            else -> return@withContext null
        }
        if (result !is LyricsFetchResult.Success) return@withContext null
        val lines = if (source == "SimpMusic") result.data.lines else LrcParser.sanitizeLines(result.data.lines)
        if (!isValidLyricsLines(lines)) return@withContext null
        val chosen = result.data.copy(lines = lines, source = source)
        try {
            pruneDiskCacheIfNeeded()
            File(diskCacheDir, "$trackId.json").writeText(serializeLyricsJson(chosen))
            File(diskCacheDir, "$trackId.empty").delete()
            diskCacheDir.listFiles { f -> f.name.startsWith("${trackId}_") && f.name.endsWith(".json") }
                ?.forEach { it.delete() }
        } catch (_: Exception) {}
        synchronized(memCache) {
            memCache.remove(trackId)
            memCache.snapshot().keys.filter { it.startsWith("${trackId}_") }.forEach { memCache.remove(it) }
        }
        synchronized(negativeCache) { negativeCache.remove(trackId) }
        chosen
    }

    private suspend fun fetchExtra(
        name: String,
        trackId: String,
        title: String,
        artist: String,
        cleanTitle: String,
        cleanArtist: String,
        durationSeconds: Long
    ): LyricsFetchResult = withContext(Dispatchers.IO) {
        val r = ExtraLyricsSources.fetch(name, httpClient, trackId, title, artist, cleanTitle, cleanArtist, durationSeconds)
        val d = r.data
        when {
            d != null -> LyricsFetchResult.Success(d)
            r.error -> LyricsFetchResult.Error
            else -> LyricsFetchResult.Empty
        }
    }

    private fun pruneDiskCacheIfNeeded() {
        try {
            val files = diskCacheDir.listFiles() ?: return
            if (files.size > 500) {
                files.sortedBy { it.lastModified() }.take(files.size - 400).forEach { it.delete() }
            }
        } catch (_: Exception) {}
    }

    private fun lrcEnc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private suspend fun fetchFromLrcLib(
        trackId: String,
        title: String,
        artist: String,
        cleanTitle: String,
        cleanArtist: String,
        durationSeconds: Long
    ): LyricsFetchResult = withContext(Dispatchers.IO) {
        val urls = LinkedHashSet<String>()
        if (cleanTitle.isNotBlank()) {
            urls.add("https://lrclib.net/api/search?track_name=" + lrcEnc(cleanTitle) + "&artist_name=" + lrcEnc(cleanArtist))
            urls.add("https://lrclib.net/api/search?q=" + lrcEnc((cleanTitle + " " + cleanArtist).trim()))
        }
        if (title.isNotBlank() && (title != cleanTitle || artist != cleanArtist)) {
            urls.add("https://lrclib.net/api/search?track_name=" + lrcEnc(title) + "&artist_name=" + lrcEnc(artist))
        }

        var sawError = false
        for (url in urls) {
            val res = queryLrcLib(url, trackId, title, artist, durationSeconds)
            if (res is LyricsFetchResult.Success) return@withContext res
            if (res is LyricsFetchResult.Error) sawError = true
        }

        if (sawError) {
            LyricsFetchResult.Error
        } else {
            LyricsFetchResult.Empty
        }
    }

    private fun lrcLibEntryToLyrics(obj: JSONObject, trackId: String, title: String, artist: String): LyricsData? {
        if (obj.optBoolean("instrumental", false)) return null
        val synced = if (obj.isNull("syncedLyrics")) "" else obj.optString("syncedLyrics", "")
        if (synced.isNotBlank()) {
            val lines = LrcParser.parse(synced)
            if (lines.isNotEmpty()) {
                return LyricsData(trackId = trackId, title = title, artist = artist, lines = lines, isSynced = true)
            }
        }
        val plain = if (obj.isNull("plainLyrics")) "" else obj.optString("plainLyrics", "")
        if (plain.isNotBlank()) {
            val lines = LrcParser.parsePlain(plain)
            if (lines.isNotEmpty()) {
                return LyricsData(trackId = trackId, title = title, artist = artist, lines = lines, isSynced = false)
            }
        }
        return null
    }

    private fun queryLrcLib(
        url: String,
        trackId: String,
        title: String,
        artist: String,
        durationSeconds: Long
    ): LyricsFetchResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Sailys/1.0 (https://github.com/sainichi01/sailys)")
                .header("Accept", "application/json")
                .get()
                .build()

            val (code, body) = httpClient.newCall(request).execute().use { resp ->
                resp.code to resp.body?.string()
            }

            if (code == 200 && !body.isNullOrBlank()) {
                val text = body.trim()
                val scored = ArrayList<Pair<Double, LyricsData>>()
                if (text.startsWith("[")) {
                    val arr = JSONArray(text)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val data = lrcLibEntryToLyrics(obj, trackId, title, artist) ?: continue
                        val dur = obj.optDouble("duration", 0.0)
                        val hasDur = durationSeconds > 0 && dur > 0.0
                        val diff = if (hasDur) Math.abs(dur - durationSeconds) else 0.0
                        if (hasDur && diff > 6.0) continue
                        val rank = (if (data.isSynced) 0.0 else 1000.0) + diff
                        scored.add(rank to data)
                    }
                } else if (text.startsWith("{")) {
                    val data = lrcLibEntryToLyrics(JSONObject(text), trackId, title, artist)
                    if (data != null) scored.add(0.0 to data)
                }
                val best = scored.minByOrNull { it.first }?.second
                if (best != null && isValidLyricsLines(best.lines)) {
                    LyricsFetchResult.Success(best)
                } else {
                    LyricsFetchResult.Empty
                }
            } else if (code == 404 || code == 400) {
                LyricsFetchResult.Empty
            } else {
                LyricsFetchResult.Error
            }
        } catch (_: Exception) {
            LyricsFetchResult.Error
        }
    }

    private suspend fun fetchFromSimpMusic(
        trackId: String,
        title: String,
        artist: String,
        durationSeconds: Long
    ): LyricsFetchResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://api-lyrics.simpmusic.org/v1/" + lrcEnc(trackId))
                .header("User-Agent", "SimpMusicLyrics/1.0")
                .header("Accept", "application/json")
                .get()
                .build()
            val (code, body) = httpClient.newCall(request).execute().use { resp ->
                resp.code to resp.body?.string()
            }
            if (code == 404) return@withContext LyricsFetchResult.Empty
            if (code != 200 || body.isNullOrBlank()) return@withContext LyricsFetchResult.Error
            val root = JSONObject(body.trim())
            val arr = root.optJSONArray("data") ?: return@withContext LyricsFetchResult.Empty
            var best: LyricsData? = null
            var bestRank = Double.MAX_VALUE
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val dur = obj.optDouble("durationSeconds", 0.0)
                val hasDur = durationSeconds > 0 && dur > 0.0
                val diff = if (hasDur) Math.abs(dur - durationSeconds) else 0.0
                var lines: List<LyricLine> = emptyList()
                for (k in listOf("syncedLyrics", "richSyncLyrics")) {
                    val raw = if (obj.isNull(k)) "" else obj.optString(k, "")
                    if (raw.isBlank()) continue
                    val cleaned = raw.lines()
                        .filterNot { it.contains("Synced by Noob.exe", ignoreCase = true) }
                        .joinToString("\n")
                        .replace(Regex("<\\d{1,3}:\\d{2}(?:\\.\\d{1,3})?>"), "")
                    val parsed = LrcParser.sanitizeLines(LrcParser.parse(cleaned))
                    if (parsed.isNotEmpty() && isValidLyricsLines(parsed)) {
                        lines = parsed
                        break
                    }
                }
                if (lines.isEmpty()) continue
                if (diff < bestRank) {
                    bestRank = diff
                    best = LyricsData(trackId = trackId, title = title, artist = artist, lines = lines, isSynced = true)
                }
            }
            if (best != null) LyricsFetchResult.Success(best) else LyricsFetchResult.Empty
        } catch (_: Exception) {
            LyricsFetchResult.Error
        }
    }

    private fun cleanSearchTerm(term: String): String {
        return term
            .replace(Regex("""\((?:official|audio|video|lyric|lyrics|remastered|remaster|hd|4k|hq|visualizer|mv).*?\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[(?:official|audio|video|lyric|lyrics|remastered|remaster|hd|4k|hq|visualizer|mv).*?\]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""feat\..*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""ft\..*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private suspend fun fetchFromLiriqo(
        trackId: String,
        title: String,
        artist: String,
        cleanTitle: String,
        cleanArtist: String,
        durationSeconds: Long
    ): LyricsFetchResult = withContext(Dispatchers.IO) {
        val durationMs = if (durationSeconds > 0) durationSeconds * 1000L else 0L

        var sawError = false
        if (trackId.isNotBlank() && trackId.length in 10..12) {
            val url = "https://api.liriqo-alfarrizi.my.id/v1/lyrics?v=${URLEncoder.encode(trackId, "UTF-8")}"
            val res = queryLiriqoApi(url, trackId, title, artist, durationMs)
            if (res is LyricsFetchResult.Success) return@withContext res
            if (res is LyricsFetchResult.Error) sawError = true
        }

        val directUrl = buildLiriqoSearchUrl(title, artist, durationSeconds)
        val directRes = queryLiriqoApi(directUrl, trackId, title, artist, durationMs)
        if (directRes is LyricsFetchResult.Success) return@withContext directRes
        if (directRes is LyricsFetchResult.Error) sawError = true

        if (cleanTitle != title || cleanArtist != artist) {
            val cleanUrl = buildLiriqoSearchUrl(cleanTitle, cleanArtist, durationSeconds)
            val cleanRes = queryLiriqoApi(cleanUrl, trackId, title, artist, durationMs)
            if (cleanRes is LyricsFetchResult.Success) return@withContext cleanRes
            if (cleanRes is LyricsFetchResult.Error) sawError = true
        }

        if (sawError) {
            LyricsFetchResult.Error
        } else {
            LyricsFetchResult.Empty
        }
    }

    private fun buildLiriqoSearchUrl(t: String, a: String, dSec: Long): String {
        val sb = StringBuilder("https://api.liriqo-alfarrizi.my.id/v1/lyrics?title=")
            .append(URLEncoder.encode(t, "UTF-8"))
            .append("&artist=")
            .append(URLEncoder.encode(a, "UTF-8"))
        if (dSec > 0) {
            sb.append("&duration=").append(dSec)
        }
        return sb.toString()
    }

    private fun queryLiriqoApi(
        url: String,
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long
    ): LyricsFetchResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .header("Accept", "application/json")
                .get()
                .build()

            val (code, body) = httpClient.newCall(request).execute().use { resp ->
                resp.code to resp.body?.string()
            }

            if (code == 200 && !body.isNullOrBlank()) {
                val lyricsData = com.ayashii.kuro.data.native.KuroNativeCore.parseLiriqo(
                    rawJson = body,
                    durationMs = durationMs,
                    trackId = trackId,
                    title = title,
                    artist = artist
                )
                if (lyricsData != null && isValidLyricsLines(lyricsData.lines)) {
                    LyricsFetchResult.Success(lyricsData)
                } else {
                    LyricsFetchResult.Empty
                }
            } else if (code == 404 || code == 400) {
                LyricsFetchResult.Empty
            } else {
                LyricsFetchResult.Error
            }
        } catch (_: Exception) {
            LyricsFetchResult.Error
        }
    }

    private fun parseWordsJson(arr: JSONArray?): List<LyricWord>? {
        if (arr == null || arr.length() == 0) return null
        val out = ArrayList<LyricWord>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(LyricWord(o.optLong("s"), o.optLong("e"), o.optString("t")))
        }
        return if (out.isEmpty()) null else out
    }

    private suspend fun fetchFromBetterLyrics(
        trackId: String,
        title: String,
        artist: String,
        cleanTitle: String,
        cleanArtist: String,
        durationSeconds: Long
    ): LyricsFetchResult = withContext(Dispatchers.IO) {
        val client = httpClient.newBuilder()
            .callTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        var sawError = false
        val attempts = listOf(title to artist, cleanTitle to cleanArtist).distinct()
        for ((t, a) in attempts) {
            if (t.isBlank()) continue
            val url = StringBuilder("https://lyrics-api.boidu.dev/getLyrics?s=")
                .append(encode(t))
                .append("&a=")
                .append(encode(a))
            if (durationSeconds > 0) url.append("&d=").append(durationSeconds)
            try {
                val request = Request.Builder()
                    .url(url.toString())
                    .header("User-Agent", "Sailys/1.0 (https://github.com/sainichi01/sailys)")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                val (code, body) = client.newCall(request).execute().use { resp ->
                    resp.code to resp.body?.string()
                }
                if (code == 200 && !body.isNullOrBlank()) {
                    val ttml = JSONObject(body).optString("ttml")
                    if (ttml.isNotBlank()) {
                        val lines = BetterLyricsTtml.parse(ttml)
                        if (lines.isNotEmpty() && isValidLyricsLines(lines)) {
                            return@withContext LyricsFetchResult.Success(
                                LyricsData(trackId, title, artist, lines, true, "BetterLyrics")
                            )
                        }
                    }
                } else if (code != 404 && code != 400) {
                    sawError = true
                }
            } catch (_: Exception) {
                sawError = true
            }
        }
        if (sawError) LyricsFetchResult.Error else LyricsFetchResult.Empty
    }

    fun isValidLyricsLines(lines: List<LyricLine>): Boolean {
        val sanitized = LrcParser.sanitizeLines(lines)
        if (sanitized.isEmpty()) return false
        val nonBlank = sanitized.filter { it.text.isNotBlank() && !isIntroToken(it.text) }
        if (nonBlank.isEmpty()) return false
        if (nonBlank.size <= 2) {
            val combined = nonBlank.joinToString(" ") { it.text.lowercase().trim() }
            if (combined.contains("null") || combined.contains("batal") || combined.contains("cancel")) {
                return false
            }
        }
        return true
    }

    suspend fun translateLyrics(
        lyrics: LyricsData,
        targetLang: LyricsLanguage = resolveTargetLang()
    ): LyricsData = withContext(Dispatchers.IO) {
        if (lyrics.lines.isEmpty()) return@withContext lyrics
        val cacheKey = "${lyrics.trackId}_${targetLang.deeplCode}"
        val langDiskFile = File(diskCacheDir, "${lyrics.trackId}_${targetLang.deeplCode}.json")
        if (langDiskFile.exists()) {
            try {
                val cached = parseLyricsJson(langDiskFile.readText())
                if (cached != null && cached.lines.any { !it.translation.isNullOrBlank() }) {
                    synchronized(memCache) {
                        memCache.put(cacheKey, cached)
                    }
                    return@withContext cached
                }
            } catch (_: Exception) {}
        }

        val translatedLines = translateLines(lyrics.lines, targetLang)
        val result = lyrics.copy(lines = translatedLines)
        if (translatedLines.any { !it.translation.isNullOrBlank() }) {
            synchronized(memCache) {
                memCache.put(cacheKey, result)
            }
            try {
                langDiskFile.writeText(serializeLyricsJson(result))
            } catch (_: Exception) {}
        }
        result
    }

    /**
     * Terjemah balik: lirik Latin/Inggris -> Jepang (teks utama), Indonesia tetap dari lirik asli.
     * Romaji dibuat oleh UI dari teks Jepang. Hasil terjemahan MESIN, bukan lirik asli.
     */
    suspend fun jaBackLyrics(lyrics: LyricsData): LyricsData = withContext(Dispatchers.IO) {
        val base = LrcParser.sanitizeLines(lyrics.lines)
        if (base.isEmpty()) return@withContext lyrics
        val letters = base.sumOf { l -> l.text.count { it.isLetter() } }
        val latin = base.sumOf { l -> l.text.count { it in 'A'..'Z' || it in 'a'..'z' } }
        if (letters == 0 || latin * 100 / letters < 70) return@withContext lyrics

        val idLang = resolveTargetLang()
        val diskFile = File(diskCacheDir, "${lyrics.trackId}_jaback_${idLang.deeplCode}.json")
        if (diskFile.exists()) {
            try {
                val cached = parseLyricsJson(diskFile.readText())
                if (cached != null && cached.lines.isNotEmpty()) return@withContext cached
            } catch (_: Exception) {}
        }

        val ja = translateLinesCodes(base, "ja", "ja")
        if (ja.none { !it.translation.isNullOrBlank() }) return@withContext lyrics
        val idLines = if (base.any { !it.translation.isNullOrBlank() }) base else translateLines(base, idLang)
        val merged = ja.mapIndexed { i, l ->
            l.copy(
                text = l.translation?.takeIf { it.isNotBlank() } ?: l.text,
                translation = idLines.getOrNull(i)?.translation,
                words = null
            )
        }
        val result = lyrics.copy(lines = merged)
        try { diskFile.writeText(serializeLyricsJson(result)) } catch (_: Exception) {}
        result
    }

    private val DEEPL_ENDPOINTS = listOf(
        "https://oneshot.fal.free.deepl.com/v1/translate",
        "https://oneshot.kef.free.deepl.com/v1/translate"
    )
    private val DEEPL_USER_AGENT = "DeepL/26.41.0 (com.deepl.mobiletranslator; build:264100; Android 14)"

    private fun translateLinesToIndonesian(lines: List<LyricLine>): List<LyricLine> {
        return translateLines(lines, resolveTargetLang())
    }

    private fun translateLines(lines: List<LyricLine>, targetLang: LyricsLanguage): List<LyricLine> =
        translateLinesCodes(lines, targetLang.deeplCode, targetLang.googleCode)

    private fun translateLinesCodes(lines: List<LyricLine>, deeplCode: String, googleCode: String): List<LyricLine> {
        val cleanInput = LrcParser.sanitizeLines(lines)
        if (cleanInput.isEmpty()) return emptyList()

        val rawTexts = cleanInput.map { it.text }
        val payload = com.ayashii.kuro.data.native.KuroNativeCore.buildDeepLRequestPayload(rawTexts, deeplCode)

        for (endpoint in DEEPL_ENDPOINTS) {
            try {
                val req = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", DEEPL_USER_AGENT)
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val respBody = resp.body?.string().orEmpty()
                        val translatedTexts = com.ayashii.kuro.data.native.KuroNativeCore.parseDeepLResponseTranslations(respBody)
                        if (translatedTexts.isNotEmpty()) {
                            return cleanInput.mapIndexed { idx, line ->
                                val trans = translatedTexts.getOrNull(idx)?.trim()
                                val validTrans = if (!trans.isNullOrBlank() && !trans.equals(line.text.trim(), ignoreCase = true) && !LrcParser.isJunkOrCreditLine(trans)) trans else null
                                line.copy(translation = validTrans)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.d("LyricsRepository", "DeepL endpoint $endpoint error: ${e.message}")
            }
        }

        try {
            val textToTranslate = cleanInput.mapIndexed { idx, line ->
                "[[[$idx]]] ${line.text}"
            }.joinToString("\n")

            val formBody = ("client=gtx&sl=auto&tl=${googleCode}&dt=t&q=" + encode(textToTranslate))
                .toRequestBody("application/x-www-form-urlencoded".toMediaType())

            val req = Request.Builder()
                .url("https://translate.googleapis.com/translate_a/single")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .post(formBody)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val jsonArr = JSONArray(resp.body?.string().orEmpty())
                    val segments = jsonArr.optJSONArray(0)
                    if (segments != null) {
                        val sb = StringBuilder()
                        for (i in 0 until segments.length()) {
                            val seg = segments.optJSONArray(i)
                            if (seg != null && !seg.isNull(0)) {
                                sb.append(seg.optString(0, ""))
                            }
                        }
                        val fullTranslated = sb.toString()

                        val tagRegex = Regex("""\[\s*\[\s*\[\s*(\d+)\s*\]\s*\]\s*\]\s*([\s\S]*?)(?=(?:\[\s*\[\s*\[\s*\d+\s*\]\s*\]\s*\]|\Z))""")
                        val tagMatches = tagRegex.findAll(fullTranslated).toList()
                        val translatedMap = mutableMapOf<Int, String>()
                        for (m in tagMatches) {
                            val idx = m.groupValues[1].toIntOrNull()
                            val text = m.groupValues[2].trim()
                            if (idx != null) {
                                translatedMap[idx] = text
                            }
                        }

                        if (translatedMap.isNotEmpty()) {
                            return cleanInput.mapIndexed { idx, line ->
                                val trans = translatedMap[idx]
                                val validTrans = if (!trans.isNullOrBlank() && !trans.equals(line.text.trim(), ignoreCase = true) && !LrcParser.isJunkOrCreditLine(trans)) trans else null
                                line.copy(translation = validTrans)
                            }
                        }

                        val delimiterRegex = Regex("""(?:\r?\n)?\s*(?:~[\s~]+~|\[\s*\[\s*\[\s*\d+\s*\]\s*\]\s*\])\s*(?:\r?\n)?""")
                        val translatedBlocks = if (delimiterRegex.containsMatchIn(fullTranslated)) {
                            fullTranslated.split(delimiterRegex).map { it.trim() }.filter { it.isNotEmpty() }
                        } else {
                            fullTranslated.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        }

                        return cleanInput.mapIndexed { idx, line ->
                            val trans = translatedBlocks.getOrNull(idx)?.trim()
                            val validTrans = if (!trans.isNullOrBlank() && !trans.equals(line.text.trim(), ignoreCase = true) && !trans.matches(Regex("""^\[\s*\[\s*\[.*\]\s*\]\s*\]$""")) && !LrcParser.isJunkOrCreditLine(trans)) trans else null
                            line.copy(translation = validTrans)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.d("LyricsRepository", "Fallback translation error: ${e.message}")
        }
        return cleanInput
    }

    private fun encode(str: String): String = URLEncoder.encode(str, "UTF-8")

    private fun serializeLyricsJson(data: LyricsData): String {
        val root = JSONObject().apply {
            put("trackId", data.trackId)
            put("title", data.title)
            put("artist", data.artist)
            put("isSynced", data.isSynced)
            if (data.source != null) put("source", data.source)
            val linesArr = JSONArray()
            data.lines.forEach { line ->
                val lineObj = JSONObject().apply {
                    put("timeMs", line.timeMs)
                    put("text", line.text)
                    if (line.translation != null) put("translation", line.translation)
                    if (line.endTimeMs != null) put("endTimeMs", line.endTimeMs)
                    val lineWords = line.words
                    if (lineWords != null && lineWords.isNotEmpty()) {
                        val wordsArr = JSONArray()
                        lineWords.forEach { w ->
                            wordsArr.put(JSONObject().apply {
                                put("s", w.startMs)
                                put("e", w.endMs)
                                put("t", w.text)
                            })
                        }
                        put("words", wordsArr)
                    }
                }
                linesArr.put(lineObj)
            }
            put("lines", linesArr)
        }
        return root.toString()
    }

    private fun parseLyricsJson(jsonStr: String): LyricsData? {
        return try {
            val root = JSONObject(jsonStr)
            val trackId = root.getString("trackId")
            val title = root.getString("title")
            val artist = root.getString("artist")
            val isSynced = root.optBoolean("isSynced", true)
            val linesArr = root.getJSONArray("lines")
            val rawLines = mutableListOf<LyricLine>()
            for (i in 0 until linesArr.length()) {
                val obj = linesArr.getJSONObject(i)
                rawLines.add(
                    LyricLine(
                        timeMs = obj.getLong("timeMs"),
                        text = obj.getString("text"),
                        translation = if (obj.has("translation") && !obj.isNull("translation")) obj.optString("translation").takeIf { it.isNotBlank() } else null,
                        endTimeMs = if (obj.has("endTimeMs") && !obj.isNull("endTimeMs")) obj.getLong("endTimeMs") else null,
                        words = parseWordsJson(obj.optJSONArray("words"))
                    )
                )
            }
            val sanitizedLines = LrcParser.sanitizeLines(rawLines)
            if (!isValidLyricsLines(sanitizedLines)) return null
            LyricsData(trackId, title, artist, sanitizedLines, isSynced, root.optString("source").takeIf { it.isNotBlank() })
        } catch (e: Exception) {
            null
        }
    }
}
