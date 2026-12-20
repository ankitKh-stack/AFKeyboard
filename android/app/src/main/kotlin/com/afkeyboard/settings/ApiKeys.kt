package com.afkeyboard.settings

data class ApiKeys(val deepgram: String, val groq: String) {
    override fun toString() = "ApiKeys(hidden)" // so they can't end up in a log
}
