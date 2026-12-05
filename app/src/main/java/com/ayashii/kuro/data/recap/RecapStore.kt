package com.ayashii.kuro.data.recap

import android.content.Context
import android.os.SystemClock
import org.json.JSONObject
import java.time.LocalDate

data class RecapSong(
    val id: String,
    val title: String,
    val artist: String,
    val art: String,
    val ms: Long,
    val plays: Int
)

data class RecapArtist(
    val name: String,
    val art: String,
    val ms: Long
)

data class RecapSummary(
    val totalMs: Long,
    val songCount: Int,
    val artistCount: Int,
    val topSongs: List<RecapSong>,
    val topArtists: List<RecapArtist>
)

/**
 * Mencatat waktu dengar nyata per lagu dan per hari untuk fitur Recap.
 * Data lama (lebih dari KEEP_DAYS hari) digabung ke arsip agar ukuran tetap kecil.
 */
class RecapStore private constructor(context: Context) {

    private class Entry(
        var title: String,
        var artist: String,
        var art: String,
        var ms: Long,
        var plays: Int
    )

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private val days = HashMap<Long, HashMap<String, Entry>>()
    private val archive = HashMap<String, Entry>()
    private var lastPersistAt = 0L

    private var curId: String? = null
    private var curMs = 0L
    private var counted = false

    init {
        load()
    }

    private fun readMap(obj: JSONObject, into: HashMap<String, Entry>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val o = obj.optJSONObject(id) ?: continue
            into[id] = Entry(
                title = o.optString("t"),
                artist = o.optString("a"),
                art = o.optString("u"),
                ms = o.optLong("ms"),
                plays = o.optInt("p")
            )
        }
    }

    private fun writeMap(map: Map<String, Entry>): JSONObject {
        val obj = JSONObject()
        for ((id, e) in map) {
            obj.put(
                id,
                JSONObject()
                    .put("t", e.title)
                    .put("a", e.artist)
                    .put("u", e.art)
                    .put("ms", e.ms)
                    .put("p", e.plays)
            )
        }
        return obj
    }

    private fun load() {
        val raw = prefs.getString(KEY_DATA, null) ?: return
        try {
            val root = JSONObject(raw)
            root.optJSONObject("archive")?.let { readMap(it, archive) }
            val d = root.optJSONObject("days")
            if (d != null) {
                val keys = d.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val day = k.toLongOrNull() ?: continue
                    val map = HashMap<String, Entry>()
                    val dayObj = d.optJSONObject(k) ?: continue
                    readMap(dayObj, map)
                    days[day] = map
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun mergeInto(target: HashMap<String, Entry>, id: String, e: Entry) {
        val t = target.getOrPut(id) { Entry(e.title, e.artist, e.art, 0L, 0) }
        t.ms += e.ms
        t.plays += e.plays
        if (e.title.isNotBlank()) t.title = e.title
        if (e.artist.isNotBlank()) t.artist = e.artist
        if (e.art.isNotBlank()) t.art = e.art
    }

    private fun compactAndPersist(today: Long) {
        val old = days.keys.filter { it <= today - KEEP_DAYS }
        for (day in old) {
            val map = days.remove(day) ?: continue
            for ((id, e) in map) mergeInto(archive, id, e)
        }
        if (archive.size > MAX_ARCHIVE) {
            val keep = archive.entries
                .sortedByDescending { it.value.ms }
                .take(MAX_ARCHIVE)
                .map { it.key }
                .toHashSet()
            archive.keys.retainAll(keep)
        }
        val root = JSONObject()
        root.put("archive", writeMap(archive))
        val daysObj = JSONObject()
        for ((day, map) in days) daysObj.put(day.toString(), writeMap(map))
        root.put("days", daysObj)
        prefs.edit().putString(KEY_DATA, root.toString()).apply()
    }

    @Synchronized
    fun record(
        id: String,
        title: String,
        artist: String,
        art: String,
        deltaMs: Long,
        durationMs: Long
    ) {
        if (id.isBlank() || deltaMs <= 0L) return
        val today = LocalDate.now().toEpochDay()
        val map = days.getOrPut(today) { HashMap() }
        val e = map.getOrPut(id) { Entry(title, artist, art, 0L, 0) }
        if (title.isNotBlank()) e.title = title
        if (artist.isNotBlank()) e.artist = artist
        if (art.isNotBlank()) e.art = art
        e.ms += deltaMs

        if (id != curId) {
            curId = id
            curMs = 0L
            counted = false
        }
        curMs += deltaMs
        val threshold = if (durationMs > 0L) minOf(30_000L, durationMs / 2) else 30_000L
        if (!counted && curMs >= threshold) {
            e.plays += 1
            counted = true
        }
        val loopAt = if (durationMs > 0L) durationMs else 240_000L
        if (curMs >= loopAt) {
            curMs = 0L
            counted = false
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastPersistAt >= PERSIST_EVERY_MS) {
            lastPersistAt = now
            compactAndPersist(today)
        }
    }

    @Synchronized
    fun flush() {
        compactAndPersist(LocalDate.now().toEpochDay())
    }

    /** daysBack = null berarti sepanjang waktu; 30 berarti 30 hari terakhir. */
    @Synchronized
    fun summary(daysBack: Int?, top: Int = 5): RecapSummary {
        val agg = HashMap<String, Entry>()
        val today = LocalDate.now().toEpochDay()
        if (daysBack == null) {
            for ((id, e) in archive) mergeInto(agg, id, e)
        }
        for ((day, map) in days) {
            if (daysBack == null || day > today - daysBack) {
                for ((id, e) in map) mergeInto(agg, id, e)
            }
        }
        val songs = agg.entries
            .filter { it.value.ms > 0L }
            .map { RecapSong(it.key, it.value.title, it.value.artist, it.value.art, it.value.ms, it.value.plays) }

        val artistMs = HashMap<String, Long>()
        val artistName = HashMap<String, String>()
        val artistArt = HashMap<String, Pair<Long, String>>()
        for (s in songs) {
            val name = s.artist.trim()
            if (name.isBlank() || name.equals("Unknown Artist", ignoreCase = true)) continue
            val key = name.lowercase()
            artistMs[key] = (artistMs[key] ?: 0L) + s.ms
            artistName.putIfAbsent(key, name)
            val best = artistArt[key]
            if (best == null || s.ms > best.first) artistArt[key] = Pair(s.ms, s.art)
        }
        val artists = artistMs.entries
            .sortedByDescending { it.value }
            .map { RecapArtist(artistName[it.key].orEmpty(), artistArt[it.key]?.second.orEmpty(), it.value) }

        return RecapSummary(
            totalMs = songs.sumOf { it.ms },
            songCount = songs.size,
            artistCount = artists.size,
            topSongs = songs.sortedWith(compareByDescending<RecapSong> { it.plays }.thenByDescending { it.ms }).take(top),
            topArtists = artists.take(top)
        )
    }

    companion object {
        private const val PREF_NAME = "sailys_recap"
        private const val KEY_DATA = "data"
        private const val PERSIST_EVERY_MS = 15_000L
        private const val KEEP_DAYS = 120L
        private const val MAX_ARCHIVE = 400

        @Volatile
        private var instance: RecapStore? = null

        fun get(context: Context): RecapStore {
            return instance ?: synchronized(this) {
                instance ?: RecapStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
