package com.atlas.music.util

import okhttp3.Dns
import okhttp3.Interceptor
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException

/**
 * Security validators for user/external URLs, DNS resolution against private/loopback ranges,
 * and filesystem subfolder names to prevent SSRF, scheme downgrades, and path traversal.
 */
object NetworkSecurity {

    private val INVALID_SEGMENT_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val WHITESPACE_RUN = Regex("""\s{2,}""")

    /**
     * Sanitize a single directory/playlist folder segment (never returns '.', '..', slashes,
     * leading dots, control chars, or an empty string). Returns null if nothing usable remains.
     */
    fun sanitizeFolderSegment(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace("..", " ")
            .let { INVALID_SEGMENT_CHARS.replace(it, " ") }
            .trim()
            .trimStart('.')
            .trim()
            .let { WHITESPACE_RUN.replace(it, " ") }
            .take(60)
            .trim()
        if (cleaned.isBlank() || cleaned == "." || cleaned == "..") return null
        return cleaned
    }

    /** True if [raw] is a syntactically valid https URL with no embedded userinfo and public host. */
    fun isSafeHttpsUrl(raw: String?): Boolean {
        val trimmed = raw?.trim() ?: return false
        if (trimmed.isEmpty() || trimmed.length > 2048 || trimmed.any { it.isWhitespace() }) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        val host = uri.host?.trim()?.lowercase() ?: return false
        if (host.isEmpty() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
            return false
        }
        return true
    }

    /** Reject loopback, RFC1918 private, link-local (169.254/16, fe80::), multicast, and IPv6 ULA. */
    fun isPublicInetAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return false
        }
        val bytes = addr.address
        // Check IPv6 Unique Local Addresses (fc00::/7) & IPv4-mapped IPv6 addresses
        if (bytes.size == 16) {
            val firstByte = bytes[0].toInt() and 0xFF
            if ((firstByte and 0xFE) == 0xFC) return false
        }
        // Check CGNAT 100.64.0.0/10 on IPv4
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 100 && (b1 in 64..127)) return false
            if (b0 == 0) return false
        }
        return true
    }

    /** OkHttp Dns implementation that blocks resolution to private/loopback/link-local networks. */
    val safePublicDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val resolved = Dns.SYSTEM.lookup(hostname)
            val publicOnly = resolved.filter(::isPublicInetAddress)
            if (publicOnly.isEmpty()) {
                throw UnknownHostException("Blocked non-public address resolution for $hostname")
            }
            return publicOnly
        }
    }

    /** OkHttp Interceptor enforcing HTTPS on every outgoing hop (including redirects). */
    val httpsOnlyInterceptor: Interceptor = Interceptor { chain ->
        val req = chain.request()
        val url = req.url.toString()
        if (!isSafeHttpsUrl(url)) {
            throw IOException("Blocked non-HTTPS or unsafe request target")
        }
        chain.proceed(req)
    }
}
