package com.example.games

import android.content.Context
import android.net.*
import org.json.JSONObject
import org.json.JSONTokener
import java.net.*
import java.util.concurrent.*
import kotlin.concurrent.thread

private const val PORT = 47800

/** اتصال الهوتسبوت: المضيف خادم، والباقون يتصلون بعنوان البوابة */
class Session(private val context: Context, private val gameId: String,
              private val emit: (JSONObject) -> Unit) {
    private val out = Executors.newSingleThreadScheduledExecutor()
    private val peers = ConcurrentHashMap<String, Socket>()
    private var server: ServerSocket? = null
    @Volatile private var closed = false

    init { // نبضة كل ثانيتين لاكتشاف الانقطاع
        out.scheduleWithFixedDelay({ peers.values.forEach { write(it, msg("ping")) } },
            2, 2, TimeUnit.SECONDS)
    }

    private fun msg(type: String) = JSONObject().put("type", type)
    private fun write(s: Socket, m: JSONObject) {
        runCatching { s.getOutputStream().write("$m\n".toByteArray()) }.onFailure { s.close() }
    }
    private fun read(s: Socket, on: (JSONObject) -> Unit) {
        s.soTimeout = 7000
        s.getInputStream().bufferedReader().forEachLine { on(JSONObject(it)) }
    }

    fun host() {
        if (server != null) return
        val ss = runCatching {
            ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) }
        }.getOrNull() ?: return emit(msg("error"))
        server = ss
        emit(msg("hosting"))
        thread { runCatching { while (!closed) { val s = ss.accept(); thread { client(s) } } } }
    }

    private fun client(s: Socket) {
        var id = ""
        runCatching {
            read(s) { m ->
                if (id.isEmpty()) {
                    require(m.getString("type") == "hello" && m.getString("game") == gameId)
                    id = m.getString("id")
                    peers.put(id, s)?.close()
                    out.execute { write(s, msg("welcome")) }
                    emit(msg("joined").put("id", id).put("name", m.getString("name")))
                } else if (m.getString("type") == "data") {
                    emit(msg("message").put("from", id).put("data", m.get("data")))
                }
            }
        }
        s.close()
        if (peers.remove(id, s) && !closed) emit(msg("left").put("id", id))
    }

    private fun gateway(): Pair<Network, InetAddress> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        for (n in cm.allNetworks) {
            if (cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) continue
            val g = cm.getLinkProperties(n)?.routes
                ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway
            if (g != null) return n to g
        }
        error("no wifi")
    }

    fun join(playerId: String, name: String) {
        thread {
            val socket = Socket()
            var connected = false
            runCatching {
                val (network, address) = gateway()
                network.bindSocket(socket) // حتى لا يذهب الاتصال عبر بيانات الهاتف
                socket.connect(InetSocketAddress(address, PORT), 5000)
                peers.put("host", socket)?.close()
                out.execute { write(socket, msg("hello").put("game", gameId)
                    .put("id", playerId).put("name", name)) }
                read(socket) { m ->
                    when (m.getString("type")) {
                        "welcome" -> { connected = true; emit(msg("connected")) }
                        "data" -> emit(msg("message").put("from", "host").put("data", m.get("data")))
                    }
                }
            }
            socket.close()
            val current = peers.remove("host", socket)
            if (!closed) {
                if (!connected) emit(msg("error")) else if (current) emit(msg("hostLost"))
            }
        }
    }

    fun send(data: String, to: String) {
        if (closed) return
        val m = msg("data").put("data", JSONTokener(data).nextValue())
        out.execute {
            if (to.isEmpty()) peers.values.forEach { write(it, m) }
            else peers[to]?.let { write(it, m) }
        }
    }

    fun close() {
        closed = true
        out.shutdownNow()
        server?.close()
        peers.values.forEach { it.close() }
        peers.clear()
    }
}
