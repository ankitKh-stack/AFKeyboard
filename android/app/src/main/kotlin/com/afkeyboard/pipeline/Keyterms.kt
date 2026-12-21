package com.afkeyboard.pipeline

import java.util.Locale

/** Parses Vocabulary lines and checks how many terms a Deepgram request can carry. */
object Keyterms {
    const val MAX_TOKENS = 500 // Deepgram rejects the whole request above this

    /** One term per line, without blank lines or duplicates (ignoring case). */
    fun parse(text: String): List<String> {
        val seen = HashSet<String>()
        val result = ArrayList<String>()
        for (line in text.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (seen.add(trimmed.lowercase(Locale.ROOT))) result += trimmed
        }
        return result
    }

    /**
     * Worst-case token count for Deepgram's keyterm limit, matching Windows (measured against the API on 2026-12-16):
     * 1 per ASCII letter, digit or space, up to 4 for anything else, and 1 per term. Ordinary names really cost about half that.
     */
    fun tokenCount(terms: Iterable<String>): Int {
        var total = 0
        for (term in terms) {
            total += 1
            for (c in term) {
                total += if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == ' ') 1 else 4
            }
        }
        return total
    }

    /** How many tokens the terms may be over Deepgram's limit, or 0 if they're sure to fit. */
    fun tokensOverLimit(terms: Iterable<String>): Int =
        maxOf(0, tokenCount(terms) - MAX_TOKENS)
}
