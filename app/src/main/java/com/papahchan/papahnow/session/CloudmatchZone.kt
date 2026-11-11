package com.papahchan.papahnow.session

/**
 * Validates cloudmatch zone identifiers before they are interpolated into a
 * hostname. A zone must only contain ASCII letters, digits and dashes; any
 * value containing '/', '.', ':' or whitespace is rejected to prevent the
 * GFNJWT bearer token from being sent to an attacker-controlled host.
 */
object CloudmatchZoneValidator {
    private val ZONE_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9-]{0,61}[A-Za-z0-9]$|^[A-Za-z0-9]$")

    fun isValid(zone: String): Boolean {
        val z = zone.trim()
        if (z.isBlank()) return true // empty -> prod fallback
        if (z.contains('/') || z.contains('.') || z.contains(':') || z.contains(' ') ||
            z.contains('\t') || z.contains('\n')) return false
        return ZONE_REGEX.matches(z)
    }

    fun baseUrl(zone: String): String {
        val z = zone.trim().ifBlank { "prod" }
        require(isValid(zone)) { "Invalid cloudmatch zone: $zone" }
        return "https://$z.cloudmatchbeta.nvidiagrid.net"
    }
}
