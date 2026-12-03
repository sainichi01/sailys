package com.ayashii.kuro.data.streak

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

data class StreakState(
    val current: Int,
    val best: Int,
    val doneToday: Boolean,
    val todayMs: Long,
    val totalMs: Long
)

class StreakManager private constructor(context: Context) {

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private var lastDay = prefs.getLong(KEY_LAST_DAY, -1L)
    private var streak = prefs.getInt(KEY_STREAK, 0)
    private var best = prefs.getInt(KEY_BEST, 0)
    private var todayDay = prefs.getLong(KEY_TODAY_DAY, -1L)
    private var todayMs = prefs.getLong(KEY_TODAY_MS, 0L)
    private var totalMs = prefs.getLong(KEY_TOTAL_MS, 0L)

    private var trackId: String? = null
    private var trackMs = 0L
    private var lastPersistAt = 0L

    private val _state = MutableStateFlow(compute())
    val state: StateFlow<StreakState> = _state.asStateFlow()

    private fun today(): Long = LocalDate.now().toEpochDay()

    private fun compute(): StreakState {
        val today = today()
        val alive = lastDay == today || lastDay == today - 1
        return StreakState(
            current = if (alive) streak else 0,
            best = best,
            doneToday = lastDay == today,
            todayMs = if (todayDay == today) todayMs else 0L,
            totalMs = totalMs
        )
    }

    @Synchronized
    fun refresh() {
        _state.value = compute()
    }

    @Synchronized
    fun tick(id: String, deltaMs: Long, durationMs: Long) {
        val today = today()
        if (todayDay != today) {
            todayDay = today
            todayMs = 0L
        }
        todayMs += deltaMs
        totalMs += deltaMs
        if (id != trackId) {
            trackId = id
            trackMs = 0L
        }
        trackMs += deltaMs

        var changed = false
        if (lastDay != today) {
            val fullSong = durationMs > 0L && trackMs >= durationMs * 9L / 10L
            if (todayMs >= GOAL_MS || fullSong) {
                streak = if (lastDay == today - 1) streak + 1 else 1
                lastDay = today
                if (streak > best) best = streak
                changed = true
            }
        }

        val now = SystemClock.elapsedRealtime()
        if (changed || now - lastPersistAt >= PERSIST_EVERY_MS) {
            lastPersistAt = now
            prefs.edit()
                .putLong(KEY_LAST_DAY, lastDay)
                .putInt(KEY_STREAK, streak)
                .putInt(KEY_BEST, best)
                .putLong(KEY_TODAY_DAY, todayDay)
                .putLong(KEY_TODAY_MS, todayMs)
                .putLong(KEY_TOTAL_MS, totalMs)
                .apply()
        }
        val next = compute()
        if (next != _state.value) _state.value = next
    }

    companion object {
        const val GOAL_MS = 180_000L
        private const val PERSIST_EVERY_MS = 10_000L
        private const val PREF_NAME = "sailys_streak"
        private const val KEY_LAST_DAY = "last_day"
        private const val KEY_STREAK = "streak"
        private const val KEY_BEST = "best"
        private const val KEY_TODAY_DAY = "today_day"
        private const val KEY_TODAY_MS = "today_ms"
        private const val KEY_TOTAL_MS = "total_ms"

        @Volatile
        private var instance: StreakManager? = null

        fun get(context: Context): StreakManager {
            return instance ?: synchronized(this) {
                instance ?: StreakManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
