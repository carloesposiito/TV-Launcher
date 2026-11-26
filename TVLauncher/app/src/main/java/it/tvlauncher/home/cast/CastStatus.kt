package it.tvlauncher.home.cast

/** The "now sharing" line shown on the home screen and on the cast page. */
object CastStatus {
    /** Plain IP of this TV from the launcher's "ip[:adbPort]" address, or null when offline. */
    fun ip(address: String?): String? = address?.substringBefore(':')?.takeIf { it.isNotEmpty() }

    fun text(ip: String, viewers: Int): String {
        val base = "Trasmettendo su $ip:${Cast.WEB_PORT}"
        return when {
            viewers <= 0 -> base
            viewers == 1 -> "$base · 1 spettatore"
            else -> "$base · $viewers spettatori"
        }
    }
}
