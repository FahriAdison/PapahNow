package com.papahchan.papahnow.diagnostics

/**
 * Strips userinfo (user:pass@) from URLs before they are logged or displayed.
 * Only acts on strings that look like a URL with a known scheme or "://";
 * plain text containing '@' (e.g. emails) is left untouched.
 */
object UrlRedaction {
    private val KNOWN_SCHEMES = setOf("turn", "turns", "stun", "stuns", "http", "https", "ws", "wss")

    fun stripUrlUserinfo(url: String): String {
        val schemeSep = url.indexOf("://")
        val authorityStart: Int
        if (schemeSep >= 0) {
            val schemeEnd = schemeSep
            var schemeStart = schemeEnd - 1
            while (schemeStart >= 0) {
                val c = url[schemeStart]
                if (!c.isLetterOrDigit() && c != '+' && c != '-' && c != '.') break
                schemeStart--
            }
            val scheme = url.substring(schemeStart + 1, schemeEnd).lowercase()
            if (scheme !in KNOWN_SCHEMES) return url
            // Celah A: scheme token must be at a boundary (start of string, whitespace, or punctuation).
            // If preceded by '_' or '$' (identifier chars), it's part of an identifier, not a URL scheme.
            val beforeScheme = schemeStart
            if (beforeScheme >= 0) {
                val c = url[beforeScheme]
                if (c == '_' || c == '$') return url
            }
            authorityStart = schemeSep + 3
        } else {
            val colon = url.indexOf(':')
            if (colon < 0) return url
            val scheme = url.substring(0, colon).lowercase()
            if (scheme !in KNOWN_SCHEMES) return url
            authorityStart = colon + 1
        }
        if (authorityStart <= 0) return url
        var authorityEnd = url.length
        // Celah B: authority ends at first character that is NOT a valid authority character.
        // Valid authority chars: letters, digits, '-', '.', '_', '~', '%', ':', '@'
        for (i in authorityStart until url.length) {
            val c = url[i]
            val isAuthorityChar = c.isLetterOrDigit() ||
                c == '-' || c == '.' || c == '_' || c == '~' || c == '%' || c == ':' || c == '@' ||
                c == '+' || c == '=' || c == '!' || c == '$' || c == '&' || c == '\'' ||
                c == '(' || c == ')' || c == '*'
            if (!isAuthorityChar) { authorityEnd = i; break }
        }
        val at = url.lastIndexOf('@', authorityEnd - 1)
        if (at < authorityStart) return url
        return url.substring(0, authorityStart) + url.substring(at + 1)
    }
}
