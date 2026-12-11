package com.homeflix.tv.util

import android.util.Log
import com.google.gson.JsonParser
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/**
 * Finds HomeFlix servers on the home network so nobody has to type an IP.
 *
 * Broadcasts [PROBE] to UDP [PORT]; each server answers with
 * `{"service":"homeflix","name":…,"port":8252,"api_path":"/api"}` and the
 * server's address is taken from where the answer came from.
 * Server side: backend/internal/services/discovery in homeflix-wifi.
 *
 * Blocking: call from a background thread.
 */
object ServerDiscovery {
    const val PORT = 8253
    const val PROBE = "HOMEFLIX_DISCOVER_V1"
    private const val TAG = "ServerDiscovery"

    /** A server that answered: [apiBase] is ready for [ServerConfig.setLocal]. */
    data class Found(val name: String, val apiBase: String)

    /**
     * Turns one reply into a [Found], or null if it isn't a HomeFlix answer.
     * [fromHost] is the IP the reply came from.
     */
    fun parseReply(payload: String, fromHost: String): Found? {
        val obj = runCatching { JsonParser.parseString(payload).asJsonObject }.getOrNull() ?: return null
        val service = runCatching { obj.get("service")?.asString }.getOrNull()
        if (service != "homeflix") return null
        val port = runCatching { obj.get("port")?.asInt }.getOrNull() ?: return null
        if (port !in 1..65535) return null
        val host = fromHost.trim().removePrefix("/")
        if (host.isEmpty()) return null
        val hostPart = if (host.contains(':')) "[$host]" else host // IPv6 literal
        val base = ServerConfig.normalize("http://$hostPart:$port") ?: return null
        val name = runCatching { obj.get("name")?.asString }.getOrNull()?.trim().orEmpty()
        return Found(name.ifEmpty { host }, base)
    }

    /**
     * Broadcasts a probe and collects answers for [timeoutMs].
     * Returns each server once, in the order they answered.
     */
    fun discover(timeoutMs: Int = 1500): List<Found> {
        val found = LinkedHashMap<String, Found>()
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val probe = PROBE.toByteArray(Charsets.UTF_8)
                for (target in broadcastTargets()) {
                    runCatching { socket.send(DatagramPacket(probe, probe.size, target, PORT)) }
                        .onFailure { Log.d(TAG, "probe to $target failed: ${it.message}") }
                }
                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(1024)
                while (true) {
                    val left = deadline - System.currentTimeMillis()
                    if (left <= 0) break
                    socket.soTimeout = left.toInt().coerceAtLeast(1)
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        break
                    }
                    val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    val host = packet.address?.hostAddress ?: continue
                    parseReply(text, host)?.let { found.putIfAbsent(it.apiBase, it) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "discovery failed: ${e.message}")
        }
        Log.i(TAG, "found ${found.size} server(s): ${found.values.joinToString { it.apiBase }}")
        return found.values.toList()
    }

    /** 255.255.255.255 plus each IPv4 interface's own broadcast address. */
    private fun broadcastTargets(): List<InetAddress> {
        val out = linkedSetOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }
                .filter { it.address is Inet4Address }
                .mapNotNull { it.broadcast }
                .forEach { out.add(it) }
        }
        return out.toList()
    }
}
