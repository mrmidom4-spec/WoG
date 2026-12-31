package com.example.games

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.net.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val PORT = 47821

/** اتصال HotSpot: المضيف (رقمه 0) يمرر الرسائل، ومنطق اللعبة داخل اللعبة نفسها */
class Net(private val context: Context, private val store: Session, private val emit: (JSONObject) -> Unit) {
    private class Peer(private val socket: Socket) {
        private val writer = Executors.newSingleThreadScheduledExecutor()

        init {
            socket.soTimeout = 7000
            socket.tcpNoDelay = true
            writer.scheduleWithFixedDelay({ write("{}") }, 2, 2, TimeUnit.SECONDS) // نبض
        }

        fun reader() = socket.getInputStream().bufferedReader()
        fun send(m: JSONObject) { runCatching { writer.execute { write(m.toString()) } } }

        private fun write(line: String) {
            runCatching { socket.getOutputStream().write("$line\n".toByteArray()) }
                .onFailure { close() }
        }

        fun close() {
            writer.shutdown()
            runCatching { socket.close() }
        }
    }

    @Volatile private var server: ServerSocket? = null
    @Volatile private var hostPeer: Peer? = null
    @Volatile private var session = 0
    private val guests = ConcurrentHashMap<Int, Peer>()
    private val seats = HashMap<String, Int>() // معرف الجهاز -> رقم المقعد

    private fun event(type: String) = JSONObject().put("type", type)

    private fun key(): String {
        val prefs = context.getSharedPreferences("wog", Context.MODE_PRIVATE)
        return prefs.getString("key", null)
            ?: UUID.randomUUID().toString().also { prefs.edit().putString("key", it).apply() }
    }

    fun host(room: String, max: Int) {
        close()
        val current = session
        // استعادة مقاعد اللاعبين من الجلسة المحفوظة
        store.load()?.optJSONObject("seats")?.let { saved ->
            synchronized(seats) { saved.keys().forEach { seats[it] = saved.getInt(it) } }
        }
        thread {
            while (current == session) {
                store.touch()
                Thread.sleep(10_000)
            }
        }
        thread {
            runCatching {
                val s = ServerSocket()
                server = s
                s.reuseAddress = true
                s.bind(InetSocketAddress(PORT))
                emit(event("hosted"))
                while (true) {
                    val peer = Peer(s.accept())
                    thread { serve(peer, room, max) }
                }
            }
            if (current == session) emit(event("host_failed"))
        }
    }

    private fun serve(peer: Peer, room: String, max: Int) {
        var id = 0
        runCatching {
            val input = peer.reader()
            val hello = JSONObject(input.readLine())
            require(hello.getString("room") == room)
            val device = hello.getString("key")
            id = synchronized(seats) {
                seats[device] ?: (seats.size + 1).also { require(it < max); seats[device] = it }
            }
            guests.put(id, peer)?.close()
            peer.send(event("joined").put("id", id))
            emit(event("player_joined").put("id", id))
            while (true) {
                val m = JSONObject(input.readLine() ?: break)
                if (m.has("data"))
                    emit(event("message").put("from", id).put("data", m.getString("data")))
            }
        }
        peer.close()
        if (id > 0 && guests.remove(id, peer)) emit(event("player_left").put("id", id))
    }

    fun save(state: String) {
        if (server != null) synchronized(seats) { store.save(state, HashMap(seats)) }
    }

    /** المضيف هو بوابة شبكة الواي فاي (صاحب نقطة الاتصال) */
    private fun connect(): Socket {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
            val gateway = cm.getLinkProperties(network)?.routes
                ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway ?: continue
            val socket = Socket()
            network.bindSocket(socket) // حتى لو كانت بيانات الهاتف مفعلة
            socket.connect(InetSocketAddress(gateway, PORT), 4000)
            return socket
        }
        error("no wifi")
    }

    fun join(room: String) {
        close()
        val current = session
        thread {
            var joined = false
            var peer: Peer? = null
            runCatching {
                val p = Peer(connect())
                peer = p
                check(current == session)
                hostPeer = p
                p.send(JSONObject().put("room", room).put("key", key()))
                val input = p.reader()
                while (true) {
                    val m = JSONObject(input.readLine() ?: break)
                    if (m.optString("type") == "joined") {
                        joined = true
                        emit(m)
                    } else if (m.has("data")) {
                        emit(event("message").put("from", 0).put("data", m.getString("data")))
                    }
                }
            }
            peer?.close()
            if (current == session) emit(event(if (joined) "host_lost" else "join_failed"))
        }
    }

    /** من المضيف: to = -1 للجميع. من الضيف: الرسالة تذهب للمضيف دائما */
    fun send(to: Int, data: String) {
        val m = JSONObject().put("data", data)
        val host = hostPeer
        if (host != null) host.send(m)
        else if (to < 0) guests.values.forEach { it.send(m) }
        else guests[to]?.send(m)
    }

    fun close() {
        session++
        runCatching { server?.close() }
        server = null
        hostPeer?.close()
        hostPeer = null
        val old = guests.values.toList()
        guests.clear()
        old.forEach { it.close() }
        synchronized(seats) { seats.clear() }
    }
}
