package com.ayashii.kuro.data.lyrics

import android.icu.text.Transliterator
import com.atilika.kuromoji.ipadic.Tokenizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Romaji / transliterasi lirik dengan ejaan yang enak dibaca orang Indonesia
 * (sh -> sy, ch -> c, dst). Memakai ICU bawaan Android.
 * Jepang berkanji dibaca lewat kuromoji (kamus IPADIC tertanam), dimuat di latar
 * belakang saat layar lirik dibuka.
 */
object Romanizer {

    private enum class Mode { JAPANESE, CHINESE, KOREAN, OTHER }

    private val lock = Any()
    private var ready = false
    private var anyLatin: Transliterator? = null
    private var toAscii: Transliterator? = null

    private val tokenizerLock = Any()
    @Volatile private var tokenizer: Tokenizer? = null
    @Volatile private var tokenizerFailed = false
    private val _japaneseReady = MutableStateFlow(false)
    val japaneseReady: StateFlow<Boolean> = _japaneseReady

    private fun ensureReady() {
        if (ready) return
        ready = true
        try { anyLatin = Transliterator.getInstance("Any-Latin") } catch (_: Throwable) {}
        try { toAscii = Transliterator.getInstance("Latin-ASCII") } catch (_: Throwable) {}
    }

    /** Memuat kamus kuromoji di thread latar. Aman dipanggil berulang. */
    suspend fun warmUpJapanese() {
        if (tokenizer != null || tokenizerFailed) return
        withContext(Dispatchers.Default) { loadTokenizer() }
    }

    private fun loadTokenizer() {
        synchronized(tokenizerLock) {
            if (tokenizer != null || tokenizerFailed) return
            try {
                tokenizer = Tokenizer()
                _japaneseReady.value = true
            } catch (_: Throwable) {
                tokenizerFailed = true
            }
        }
    }

    fun hasKana(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val script = Character.UnicodeScript.of(cp)
            if (script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA) return true
        }
        return false
    }

    /**
     * @param songJapanese true jika lagu ini jelas berbahasa Jepang (ada kana di liriknya),
     * supaya baris yang hanya berisi kanji tetap dibaca sebagai Jepang, bukan Mandarin.
     */
    fun convert(text: String, songJapanese: Boolean = false): String? {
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

        val japanese = hasKana || (hasHan && songJapanese)
        val mode = when {
            japanese -> Mode.JAPANESE
            hasHan -> Mode.CHINESE
            hasHangul -> Mode.KOREAN
            else -> Mode.OTHER
        }

        var source = text
        if (mode == Mode.JAPANESE) {
            val tk = tokenizer
            if (tk != null) {
                source = kanaReading(tk, text) ?: text
            } else if (hasHan) {
                // kanji butuh kamus; tunggu sampai selesai dimuat
                return null
            }
        }

        val raw = transliterate(source, ascii = false) ?: return null
        var s = raw.lowercase()
            .replace("š", "sy").replace("ŝ", "sy")
            .replace("č", "c").replace("ć", "c")
            .replace("ž", "j")
        s = (transliterate(s, ascii = true) ?: s).lowercase()

        s = when (mode) {
            Mode.JAPANESE -> s.replace("sh", "sy").replace("ch", "c").replace("tc", "cc").replace(Regex("\\bwo\\b"), "o")
            Mode.CHINESE -> s.replace("zh", "j").replace("ch", "c").replace("sh", "sy").replace("x", "sy").replace("q", "c")
            Mode.KOREAN -> s.replace("yeo", "yo").replace("eo", "o").replace("eu", "u").replace("ae", "e").replace("sh", "sy").replace("ch", "c")
            Mode.OTHER -> s
        }

        s = s.replace(Regex("\\s+"), " ").trim()
        if (s.isBlank() || s.equals(text.trim(), ignoreCase = true)) return null
        return s
    }

    // kanji + (hiragana) = furigana; pakai bacaan di kurung saja
    private val furigana = Regex("([\\u4E00-\\u9FFF\\u3005]+)[（(]([\\u3041-\\u3096\\u30A1-\\u30FA\\u30FC]+)[）)]")
    private const val OPENERS = "「『（([【“‘〈《"
    private const val CLOSERS = "」』）)]】”’〉》"

    /** Ubah teks Jepang (kanji/kana) jadi bacaan katakana per kata; partikel は/へ/を jadi wa/e/o. */
    private fun kanaReading(tk: Tokenizer, input: String): String? {
        return try {
            val text = furigana.replace(input, "\$2")
            val sb = StringBuilder()
            var noSpace = true
            var prevUnknown = false
            var quoteOpen = false
            for (t in tk.tokenize(text)) {
                val surface = t.surface
                if (surface.isBlank()) {
                    if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                    noSpace = true
                    prevUnknown = false
                    continue
                }
                val pos1 = t.partOfSpeechLevel1
                val pos2 = t.partOfSpeechLevel2
                val reading = t.reading
                val known = t.isKnown
                val isSymbol = pos1 == "記号"

                var isOpen = false
                var isClose = false
                if (isSymbol) {
                    if (surface == "\"") {
                        isOpen = !quoteOpen
                        isClose = quoteOpen
                        quoteOpen = !quoteOpen
                    } else if (surface.length == 1) {
                        isOpen = OPENERS.contains(surface)
                        isClose = CLOSERS.contains(surface)
                    }
                }
                val isPunct = isSymbol && !isOpen && !isClose

                val piece = when {
                    isSymbol -> surface
                    pos1 == "助詞" && surface == "は" -> "wa"
                    pos1 == "助詞" && surface == "へ" -> "e"
                    pos1 == "助詞" && surface == "を" -> "o"
                    surface == "今" && reading == "コン" -> "イマ"
                    known && !reading.isNullOrBlank() && reading != "*" -> reading
                    else -> surface
                }

                val afterSokuon = sb.isNotEmpty() && (sb.last() == 'ッ' || sb.last() == 'っ')
                val attach = isClose || isPunct || afterSokuon ||
                    (!isSymbol && !known && prevUnknown) ||
                    pos1 == "助動詞" || pos2 == "接続助詞" || pos2 == "接尾" ||
                    (pos1 == "動詞" && pos2 == "非自立")
                if (sb.isNotEmpty() && !noSpace && !attach) sb.append(' ')
                sb.append(piece)
                noSpace = isOpen
                prevUnknown = !isSymbol && !known
            }
            sb.toString()
        } catch (_: Throwable) {
            null
        }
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
