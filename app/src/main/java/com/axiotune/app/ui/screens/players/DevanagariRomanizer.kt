package com.axiotune.app.ui.screens.players

/**
 * Deterministic, 100% offline Devanagari -> Latin (Hinglish-style) transliterator.
 * Preserves English/punctuation untouched and never crashes on partial/mixed scripts.
 */
object DevanagariRomanizer {
    private val vowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
        'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e",
        'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "ae"
    )
    private val matras = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u",
        'ू' to "oo", 'ृ' to "ri", 'े' to "e", 'ै' to "ai",
        'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "ae"
    )
    private val consonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y"
    )
    private val nuktaMap = mapOf(
        'क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z",
        'ड' to "r", 'ढ' to "rh", 'फ' to "f", 'य' to "y"
    )

    fun containsDevanagari(text: String): Boolean {
        for (ch in text) {
            if (ch in '\u0900'..'\u097F') return true
        }
        return false
    }

    fun romanize(input: String): String {
        if (!containsDevanagari(input)) return input
        val sb = StringBuilder(input.length + 12)
        var i = 0
        val n = input.length
        while (i < n) {
            val ch = input[i]
            val next = if (i + 1 < n) input[i + 1] else '\u0000'
            when {
                vowels.containsKey(ch) -> {
                    sb.append(vowels[ch])
                    i++
                }
                consonants.containsKey(ch) -> {
                    var base = consonants[ch].orEmpty()
                    var consumed = 1
                    if (next == '़') {
                        base = nuktaMap[ch] ?: base
                        consumed = 2
                    }
                    val after = if (i + consumed < n) input[i + consumed] else '\u0000'
                    sb.append(base)
                    when {
                        after == '्' -> {
                            i += consumed + 1
                        }
                        matras.containsKey(after) -> {
                            sb.append(matras[after])
                            i += consumed + 1
                        }
                        after == '\u0000' || after.isWhitespace() || isPunctuation(after) -> {
                            // Schwa deletion at word end
                            i += consumed
                        }
                        else -> {
                            sb.append('a')
                            i += consumed
                        }
                    }
                }
                ch == 'ं' || ch == 'ँ' -> {
                    sb.append('n')
                    i++
                }
                ch == 'ः' -> {
                    sb.append('h')
                    i++
                }
                ch == '।' || ch == '॥' -> {
                    sb.append('.')
                    i++
                }
                ch == '्' || ch == '़' -> {
                    i++
                }
                ch in '०'..'९' -> {
                    sb.append((ch - '०' + '0'.code).toChar())
                    i++
                }
                matras.containsKey(ch) -> {
                    sb.append(matras[ch])
                    i++
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString().replace(Regex("\\s{2,}"), " ").trim()
    }

    private fun isPunctuation(ch: Char): Boolean =
        ch == ',' || ch == '.' || ch == '!' || ch == '?' || ch == ';' || ch == ':' ||
            ch == ')' || ch == ']' || ch == '"' || ch == '\'' || ch == '।' || ch == '॥' || ch == '-'
}
