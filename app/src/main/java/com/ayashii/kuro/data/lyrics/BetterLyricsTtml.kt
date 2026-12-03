package com.ayashii.kuro.data.lyrics

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Pembaca lirik TTML (kata per kata) dari BetterLyrics, mengikuti cara Metrolist. */
internal object BetterLyricsTtml {

    private class RawWord(val text: String, val start: Double, val end: Double, val trailingSpace: Boolean)

    fun parse(ttml: String): List<LyricLine> {
        if (ttml.length > 2_000_000) return emptyList()
        return try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = true
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(ttml.toByteArray(Charsets.UTF_8)))
            val offsetSec = findLyricOffset(doc.documentElement)
            val bodies = doc.getElementsByTagNameNS("*", "body")
            if (bodies.length == 0) return emptyList()
            val body = bodies.item(0) as Element
            val ps = body.getElementsByTagNameNS("*", "p")
            val out = ArrayList<LyricLine>()
            for (i in 0 until ps.length) {
                val p = ps.item(i) as? Element ?: continue
                val line = parseLine(p, offsetSec)
                if (line != null) out.add(line)
            }
            out.sortedBy { it.timeMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun findLyricOffset(root: Element): Double {
        val audios = root.getElementsByTagNameNS("*", "audio")
        for (i in 0 until audios.length) {
            val el = audios.item(i) as? Element ?: continue
            val v = attr(el, "lyricOffset")
            if (v.isNotEmpty()) return v.toDoubleOrNull() ?: 0.0
        }
        return 0.0
    }

    private fun attr(el: Element, local: String): String {
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            val name = a.localName ?: a.nodeName.substringAfter(':')
            if (name == local) return a.nodeValue ?: ""
        }
        return ""
    }

    private fun isSkippedRole(role: String): Boolean =
        role == "x-bg" || role == "x-translation" || role == "x-roman"

    private fun parseLine(p: Element, offsetSec: Double): LyricLine? {
        val pBegin = attr(p, "begin")
        val pEnd = attr(p, "end")
        val words = ArrayList<RawWord>()

        var node: Node? = p.firstChild
        while (node != null) {
            val cur: Node = node
            if (cur is Element && cur.localName == "span" && !isSkippedRole(attr(cur, "role"))) {
                val b = attr(cur, "begin")
                val e = attr(cur, "end")
                if (b.isNotEmpty() && e.isNotEmpty()) {
                    val text = cur.textContent ?: ""
                    val next = cur.nextSibling
                    val nextText = if (next != null && next.nodeType == Node.TEXT_NODE) (next.nodeValue ?: "") else ""
                    val extra = if (nextText.startsWith("\n") || nextText.startsWith("\r")) {
                        if (nextText.trim().isEmpty()) "" else " "
                    } else {
                        nextText.takeWhile { it == ' ' || it == '\t' }
                    }
                    val full = text + extra
                    val trailing = full.isNotEmpty() && full.last().isWhitespace()
                    val wordText = if (trailing && full.endsWith(" ")) full.dropLast(1) else full
                    if (wordText.isNotEmpty()) {
                        words.add(RawWord(wordText, parseTime(b) + offsetSec, parseTime(e) + offsetSec, trailing))
                    }
                }
            }
            node = cur.nextSibling
        }

        val startSec: Double = if (pBegin.isNotEmpty()) {
            parseTime(pBegin) + offsetSec
        } else {
            val first = words.firstOrNull() ?: return null
            first.start
        }
        val endSec: Double? = if (pEnd.isNotEmpty()) parseTime(pEnd) + offsetSec else words.lastOrNull()?.end
        val startMs = toMs(startSec)
        val endMs = endSec?.let { toMs(it) }?.takeIf { it > startMs }

        if (words.isEmpty()) {
            val direct = directText(p).trim()
            if (direct.isEmpty()) return null
            return LyricLine(timeMs = startMs, text = direct, endTimeMs = endMs)
        }

        val lyricWords = ArrayList<LyricWord>(words.size)
        val sb = StringBuilder()
        for (i in words.indices) {
            val w = words[i]
            val addSpace = w.trailingSpace && !w.text.endsWith("-") && i < words.lastIndex
            val t = if (addSpace) w.text + " " else w.text
            lyricWords.add(LyricWord(toMs(w.start), toMs(w.end), t))
            sb.append(t)
        }
        val joined = sb.toString()
        val trimmed = joined.trim()
        if (trimmed.isEmpty()) return null
        return LyricLine(
            timeMs = startMs,
            text = trimmed,
            endTimeMs = endMs,
            words = if (trimmed == joined) lyricWords else null
        )
    }

    private fun directText(el: Element): String {
        val sb = StringBuilder()
        var node: Node? = el.firstChild
        while (node != null) {
            val cur: Node = node
            if (cur.nodeType == Node.TEXT_NODE) {
                sb.append(cur.nodeValue ?: "")
            } else if (cur is Element && cur.localName == "span" && !isSkippedRole(attr(cur, "role"))) {
                sb.append(cur.textContent ?: "")
            }
            node = cur.nextSibling
        }
        return sb.toString()
    }

    private fun toMs(sec: Double): Long = Math.round(sec * 1000.0).coerceAtLeast(0L)

    private fun parseTime(time: String): Double {
        val t = time.trim()
        val c1 = t.indexOf(':')
        if (c1 != -1) {
            val c2 = t.lastIndexOf(':')
            return if (c1 == c2) {
                (t.substring(0, c1).toIntOrNull() ?: 0) * 60.0 + (t.substring(c1 + 1).toDoubleOrNull() ?: 0.0)
            } else {
                (t.substring(0, c1).toIntOrNull() ?: 0) * 3600.0 +
                    (t.substring(c1 + 1, c2).toIntOrNull() ?: 0) * 60.0 +
                    (t.substring(c2 + 1).toDoubleOrNull() ?: 0.0)
            }
        }
        if (t.endsWith("ms")) return (t.substring(0, t.length - 2).toDoubleOrNull() ?: 0.0) / 1000.0
        val s = if (t.endsWith("s") || t.endsWith("m") || t.endsWith("h")) t.substring(0, t.length - 1) else t
        val v = s.toDoubleOrNull() ?: 0.0
        return when {
            t.endsWith("m") -> v * 60.0
            t.endsWith("h") -> v * 3600.0
            else -> v
        }
    }
}
