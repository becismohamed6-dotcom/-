package com.example.data

import com.example.model.BrowserSettings
import com.example.model.DnsPreset
import com.example.model.DnsTestStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Shared DNS-over-HTTPS (JSON & RFC 8484 DNS wireformat) + UDP/53 custom resolver
 * used across OkHttp downloads, file size probing, HLS manifest fetching, and player streaming.
 */
object CustomDnsResolver {

    enum class TransportKind {
        DOH_JSON,
        DOH_WIREFORMAT,
        UDP_53,
        SYSTEM,
    }

    data class ResolvedEndpoint(
        val transport: TransportKind,
        val target: String,
        val displayLabel: String,
    )

    private data class CachedEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long,
        val cacheKey: String,
    )

    private val IPV4_REGEX = Regex(
        "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$",
    )
    private val HOSTNAME_REGEX = Regex(
        "^([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(:\\d+)?(/.*)?$",
    )

    private val KNOWN_DOH_BY_IP_OR_HOST = mapOf(
        "1.1.1.1" to "https://cloudflare-dns.com/dns-query",
        "1.0.0.1" to "https://cloudflare-dns.com/dns-query",
        "cloudflare-dns.com" to "https://cloudflare-dns.com/dns-query",
        "one.one.one.one" to "https://cloudflare-dns.com/dns-query",
        "8.8.8.8" to "https://dns.google/resolve",
        "8.8.4.4" to "https://dns.google/resolve",
        "dns.google" to "https://dns.google/resolve",
        "94.140.14.14" to "https://dns.adguard-dns.com/resolve",
        "94.140.15.15" to "https://dns.adguard-dns.com/resolve",
        "dns.adguard-dns.com" to "https://dns.adguard-dns.com/resolve",
        "dns.adguard.com" to "https://dns.adguard-dns.com/resolve",
        "9.9.9.9" to "https://dns.quad9.net/dns-query",
        "149.112.112.112" to "https://dns.quad9.net/dns-query",
        "dns.quad9.net" to "https://dns.quad9.net/dns-query",
        "208.67.222.222" to "https://doh.opendns.com/dns-query",
        "208.67.220.220" to "https://doh.opendns.com/dns-query",
        "76.76.2.0" to "https://freedns.controld.com/p0",
    )

    @Volatile
    private var customDnsEnabled: Boolean = false

    @Volatile
    private var activeDnsPreset: DnsPreset = DnsPreset.CLOUDFLARE

    @Volatile
    private var customDnsAddress: String = DnsPreset.CLOUDFLARE.address

    private val cache = ConcurrentHashMap<String, CachedEntry>()

    private val bootstrapHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    val okHttpDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val trimmed = hostname.trim()
            if (trimmed.isEmpty()) return Dns.SYSTEM.lookup(hostname)
            if (IPV4_REGEX.matches(trimmed)) {
                return listOf(InetAddress.getByName(trimmed))
            }
            if (customDnsEnabled) {
                val resolved = resolveWithCustomDns(trimmed)
                if (resolved.isNotEmpty()) {
                    return resolved
                }
            }
            return Dns.SYSTEM.lookup(hostname)
        }
    }

    val sharedHttpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(okHttpDns)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun updateSettings(settings: BrowserSettings) {
        val changed = customDnsEnabled != settings.customDnsEnabled ||
            activeDnsPreset != settings.dnsPreset ||
            !customDnsAddress.equals(settings.customDnsAddress.trim(), ignoreCase = true)
        customDnsEnabled = settings.customDnsEnabled
        activeDnsPreset = settings.dnsPreset
        customDnsAddress = settings.customDnsAddress.trim()
        if (changed) {
            cache.clear()
        }
    }

    fun isValidDnsInput(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false
        if (IPV4_REGEX.matches(trimmed)) return true
        if (trimmed.startsWith("https://", ignoreCase = true)) {
            val afterScheme = trimmed.substringAfter("://")
            return afterScheme.contains('.') && !afterScheme.contains(' ')
        }
        return !trimmed.contains(' ') && HOSTNAME_REGEX.matches(trimmed)
    }

    fun resolveActiveEndpoint(
        enabled: Boolean = customDnsEnabled,
        preset: DnsPreset = activeDnsPreset,
        address: String = customDnsAddress,
    ): ResolvedEndpoint {
        if (!enabled) {
            return ResolvedEndpoint(TransportKind.SYSTEM, "", "System DNS")
        }
        val raw = address.trim()
        val mappedFromRaw = resolveEndpointString(raw)
        if (mappedFromRaw != null) {
            return classifyEndpointUrl(mappedFromRaw)
        }
        if (preset != DnsPreset.CUSTOM && !preset.dohEndpoint.isNullOrBlank()) {
            return classifyEndpointUrl(preset.dohEndpoint)
        }
        if (IPV4_REGEX.matches(raw)) {
            return ResolvedEndpoint(TransportKind.UDP_53, raw, "UDP DNS ($raw:53)")
        }
        if (HOSTNAME_REGEX.matches(raw)) {
            val url = "https://${raw.trimEnd('/')}/dns-query"
            return classifyEndpointUrl(url)
        }
        return ResolvedEndpoint(TransportKind.SYSTEM, "", "System DNS")
    }

    private fun resolveEndpointString(raw: String): String? {
        if (raw.isBlank()) return null
        val lower = raw.lowercase(Locale.US)
        KNOWN_DOH_BY_IP_OR_HOST[lower]?.let { return it }
        if (lower.startsWith("https://")) {
            return raw
        }
        return null
    }

    private fun classifyEndpointUrl(url: String): ResolvedEndpoint {
        val lower = url.lowercase(Locale.US)
        val usesJson = lower.endsWith("/resolve") ||
            lower.contains("cloudflare-dns.com/dns-query") ||
            lower.contains("dns.google/resolve")
        return if (usesJson && !lower.contains("quad9")) {
            ResolvedEndpoint(TransportKind.DOH_JSON, url, "DoH JSON ($url)")
        } else {
            ResolvedEndpoint(TransportKind.DOH_WIREFORMAT, url, "DoH RFC-8484 ($url)")
        }
    }

    fun resolveWithCustomDns(hostname: String): List<InetAddress> {
        val endpoint = resolveActiveEndpoint()
        if (endpoint.transport == TransportKind.SYSTEM || endpoint.target.isBlank()) {
            return emptyList()
        }
        val key = "${endpoint.transport}:${endpoint.target}:${hostname.lowercase(Locale.US)}"
        val now = System.currentTimeMillis()
        cache[key]?.let { cached ->
            if (cached.expiresAtMs > now) return cached.addresses
            cache.remove(key)
        }

        val resolved = when (endpoint.transport) {
            TransportKind.DOH_JSON -> {
                queryDohJson(endpoint.target, hostname).ifEmpty {
                    // Fallback to RFC-8484 wireformat on same host if /resolve isn't supported
                    queryDohWireformat(endpoint.target, hostname)
                }
            }
            TransportKind.DOH_WIREFORMAT -> queryDohWireformat(endpoint.target, hostname)
            TransportKind.UDP_53 -> queryUdpDns(endpoint.target, hostname)
            TransportKind.SYSTEM -> emptyList()
        }

        if (resolved.isNotEmpty()) {
            cache[key] = CachedEntry(
                addresses = resolved,
                expiresAtMs = now + 60_000L,
                cacheKey = key,
            )
        }
        return resolved
    }

    suspend fun testActiveDns(
        settings: BrowserSettings,
        testHost: String = "example.com",
    ): DnsTestStatus = withContext(Dispatchers.IO) {
        updateSettings(settings)
        val endpoint = resolveActiveEndpoint(
            enabled = settings.customDnsEnabled,
            preset = settings.dnsPreset,
            address = settings.customDnsAddress,
        )
        if (!settings.customDnsEnabled) {
            return@withContext DnsTestStatus(
                isTesting = false,
                lastSuccess = true,
                providerSummary = "System DNS",
                resolvedIps = emptyList(),
                latencyMs = 0L,
            )
        }
        if (settings.dnsPreset == DnsPreset.CUSTOM && !isValidDnsInput(settings.customDnsAddress)) {
            return@withContext DnsTestStatus(
                isTesting = false,
                lastSuccess = false,
                providerSummary = settings.customDnsAddress,
                errorMessage = "Invalid DNS server or DoH URL format",
            )
        }

        val started = System.currentTimeMillis()
        try {
            // Bypass cache for live verification
            val resolved = when (endpoint.transport) {
                TransportKind.DOH_JSON -> {
                    queryDohJson(endpoint.target, testHost).ifEmpty {
                        queryDohWireformat(endpoint.target, testHost)
                    }
                }
                TransportKind.DOH_WIREFORMAT -> queryDohWireformat(endpoint.target, testHost)
                TransportKind.UDP_53 -> queryUdpDns(endpoint.target, testHost)
                TransportKind.SYSTEM -> Dns.SYSTEM.lookup(testHost).toList()
            }
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            if (resolved.isNotEmpty()) {
                DnsTestStatus(
                    isTesting = false,
                    lastSuccess = true,
                    providerSummary = endpoint.displayLabel,
                    resolvedIps = resolved.mapNotNull { it.hostAddress }.distinct(),
                    latencyMs = elapsed,
                )
            } else {
                DnsTestStatus(
                    isTesting = false,
                    lastSuccess = false,
                    providerSummary = endpoint.displayLabel,
                    latencyMs = elapsed,
                    errorMessage = "No DNS records returned from ${endpoint.target}",
                )
            }
        } catch (t: Throwable) {
            DnsTestStatus(
                isTesting = false,
                lastSuccess = false,
                providerSummary = endpoint.displayLabel,
                errorMessage = t.message ?: "DNS lookup failed",
            )
        }
    }

    private fun queryDohJson(dohEndpoint: String, hostname: String): List<InetAddress> {
        return try {
            val encodedHost = URLEncoder.encode(hostname, StandardCharsets.UTF_8.name())
            val separator = if (dohEndpoint.contains('?')) '&' else '?'
            val url = "$dohEndpoint${separator}name=$encodedHost&type=A"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .build()
            bootstrapHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val bodyStr = resp.body?.string() ?: return emptyList()
                parseDohJsonBody(bodyStr)
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    internal fun parseDohJsonBody(bodyStr: String): List<InetAddress> {
        val fromAndroidJson: List<InetAddress>? = try {
            val json = JSONObject(bodyStr)
            val answers = json.optJSONArray("Answer")
            if (answers == null) {
                null
            } else {
                buildList<InetAddress> {
                    for (i in 0 until answers.length()) {
                        val ans = answers.optJSONObject(i) ?: continue
                        if (ans.optInt("type", -1) == 1) {
                            val ip = ans.optString("data").trim()
                            if (IPV4_REGEX.matches(ip)) {
                                runCatching { add(InetAddress.getByName(ip)) }
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
        if (fromAndroidJson != null) return fromAndroidJson

        return try {
            val answerSection = Regex("\"Answer\"\\s*:\\s*\\[(.*?)\\]", RegexOption.DOT_MATCHES_ALL)
                .find(bodyStr)
                ?.groupValues
                ?.getOrNull(1)
                ?: return emptyList()
            val objRegex = Regex("\\{([^}]*)\\}")
            val typeRegex = Regex("\"type\"\\s*:\\s*1\\b")
            val dataRegex = Regex("\"data\"\\s*:\\s*\"([^\"]+)\"")
            buildList {
                objRegex.findAll(answerSection).forEach { match ->
                    val objText = match.groupValues[1]
                    if (typeRegex.containsMatchIn(objText)) {
                        val ip = dataRegex.find(objText)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        if (IPV4_REGEX.matches(ip)) {
                            runCatching { add(InetAddress.getByName(ip)) }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun queryDohWireformat(dohEndpoint: String, hostname: String): List<InetAddress> {
        return try {
            val wireQuery = buildDnsQueryPacket(hostname)
            val body = wireQuery.toRequestBody("application/dns-message".toMediaType())
            val req = Request.Builder()
                .url(dohEndpoint)
                .header("Accept", "application/dns-message")
                .post(body)
                .build()
            bootstrapHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val bytes = resp.body?.bytes() ?: return emptyList()
                parseDnsAResponsePacket(bytes)
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun queryUdpDns(serverIp: String, hostname: String): List<InetAddress> {
        return try {
            val query = buildDnsQueryPacket(hostname)
            val serverAddr = InetAddress.getByName(serverIp)
            DatagramSocket().use { socket ->
                socket.soTimeout = 3000
                val requestPacket = DatagramPacket(query, query.size, serverAddr, 53)
                socket.send(requestPacket)
                val responseBuf = ByteArray(512)
                val responsePacket = DatagramPacket(responseBuf, responseBuf.size)
                socket.receive(responsePacket)
                parseDnsAResponsePacket(responseBuf.copyOf(responsePacket.length))
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    internal fun buildDnsQueryPacket(hostname: String): ByteArray {
        val out = ByteArrayOutputStream()
        val txId = Random.nextInt(0, 65535)
        out.write((txId shr 8) and 0xFF)
        out.write(txId and 0xFF)
        // Standard query with recursion desired (RD = 1)
        out.write(0x01)
        out.write(0x00)
        // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        out.write(0x00); out.write(0x01)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)

        hostname.trimEnd('.').split('.').forEach { label ->
            val bytes = label.toByteArray(StandardCharsets.US_ASCII)
            if (bytes.isNotEmpty() && bytes.size <= 63) {
                out.write(bytes.size)
                out.write(bytes)
            }
        }
        out.write(0x00) // root terminator
        // QTYPE = A (1)
        out.write(0x00); out.write(0x01)
        // QCLASS = IN (1)
        out.write(0x00); out.write(0x01)
        return out.toByteArray()
    }

    internal fun parseDnsAResponsePacket(packet: ByteArray): List<InetAddress> {
        if (packet.size < 12) return emptyList()
        val qdCount = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        val anCount = ((packet[6].toInt() and 0xFF) shl 8) or (packet[7].toInt() and 0xFF)
        if (anCount <= 0) return emptyList()

        var pos = 12
        // Skip Question section
        repeat(qdCount) {
            pos = skipDnsName(packet, pos)
            if (pos < 0 || pos + 4 > packet.size) return emptyList()
            pos += 4 // QTYPE + QCLASS
        }

        val results = mutableListOf<InetAddress>()
        repeat(anCount) {
            pos = skipDnsName(packet, pos)
            if (pos < 0 || pos + 10 > packet.size) return results
            val type = ((packet[pos].toInt() and 0xFF) shl 8) or (packet[pos + 1].toInt() and 0xFF)
            val rdLength = ((packet[pos + 8].toInt() and 0xFF) shl 8) or (packet[pos + 9].toInt() and 0xFF)
            pos += 10
            if (pos + rdLength > packet.size) return results
            if (type == 1 && rdLength == 4) {
                val ipv4Bytes = packet.copyOfRange(pos, pos + 4)
                runCatching {
                    val addr = InetAddress.getByAddress(ipv4Bytes)
                    if (addr is Inet4Address) results.add(addr)
                }
            }
            pos += rdLength
        }
        return results
    }

    private fun skipDnsName(packet: ByteArray, start: Int): Int {
        var pos = start
        var steps = 0
        while (pos < packet.size && steps++ < 128) {
            val len = packet[pos].toInt() and 0xFF
            if (len == 0) return pos + 1
            if ((len and 0xC0) == 0xC0) {
                return if (pos + 2 <= packet.size) pos + 2 else -1
            }
            pos += 1 + len
        }
        return -1
    }
}
