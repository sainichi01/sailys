package com.ayashii.kuro.data.lyrics

import android.icu.text.Transliterator

/**
 * Romaji / transliterasi lirik dengan ejaan yang enak dibaca orang Indonesia
 * (sh -> sy, ch -> c, dst). Memakai ICU bawaan Android, tanpa unduhan.
 * Jepang yang memakai kanji belum didukung (butuh kamus, tahap berikutnya).
 */
object Romanizer {

    private enum class Mode { JAPANESE, CHINESE, KOREAN, OTHER }

    private val lock = Any()
    private var ready = false
    private var anyLatin: Transliterator? = null
    private var toAscii: Transliterator? = null

    private fun ensureReady() {
        if (ready) return
        ready = true
        try { anyLatin = Transliterator.getInstance("Any-Latin") } catch (_: Throwable) {}
        try { toAscii = Transliterator.getInstance("Latin-ASCII") } catch (_: Throwable) {}
    }

    fun convert(text: String): String? {
        if (text.isBlank()) return null
        var hasKana = false
        var hasHan = false
        var hasHangul = false
        var hasForeign = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (!Character.isLetter(cp)) continue
            val script = Character.UnicodeScript.of(cp)
            if (script == Character.UnicodeScript.LATIN ||
                script == Character.UnicodeScript.COMMON ||
                script == Character.UnicodeScript.INHERITED
            ) continue
            hasForeign = true
            if (script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA) hasKana = true
            if (script == Character.UnicodeScript.HAN) hasHan = true
            if (script == Character.UnicodeScript.HANGUL) hasHangul = true
        }
        if (!hasForeign) return null
        if (hasHan && hasKana) return null

        val mode = when {
            hasKana -> Mode.JAPANESE
            hasHan -> Mode.CHINESE
            hasHangul -> Mode.KOREAN
            else -> Mode.OTHER
        }

        val raw = transliterate(text, ascii = false) ?: return null
        var s = raw.lowercase()
            .replace("š", "sy").replace("ŝ", "sy")
            .replace("č", "c").replace("ć", "c")
            .replace("ž", "j")
        s = (transliterate(s, ascii = true) ?: s).lowercase()

        s = when (mode) {
            Mode.JAPANESE -> s.replace("sh", "sy").replace("ch", "c").replace(Regex("\\bwo\\b"), "o")
            Mode.CHINESE -> s.replace("zh", "j").replace("ch", "c").replace("sh", "sy").replace("x", "sy").replace("q", "c")
            Mode.KOREAN -> s.replace("yeo", "yo").replace("eo", "o").replace("eu", "u").replace("ae", "e").replace("sh", "sy").replace("ch", "c")
            Mode.OTHER -> s
        }

        s = s.replace(Regex("\\s+"), " ").trim()
        if (s.isBlank() || s.equals(text.trim(), ignoreCase = true)) return null
        return s
    }

    private fun transliterate(input: String, ascii: Boolean): String? {
        synchronized(lock) {
            ensureReady()
            val tr = (if (ascii) toAscii else anyLatin) ?: return null
            return try {
                tr.transliterate(input)
            } catch (_: Throwable) {
                null
            }
        }
    }
}
