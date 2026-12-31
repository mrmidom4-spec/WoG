package com.example.games

import android.content.Context
import org.json.JSONObject
import java.io.File

/** جلسة المضيف: في التخزين الدائم، وتنتهي بعد 15 دقيقة من آخر نشاط */
class Session(context: Context, id: String, private val room: String) {
    private val file = File(context.filesDir, "sessions/$id.json")

    @Synchronized fun load(): JSONObject? {
        if (System.currentTimeMillis() - file.lastModified() > 15 * 60_000L) file.delete()
        return runCatching { JSONObject(file.readText()) }.getOrNull()
            ?.takeIf { it.optString("room") == room }
    }

    @Synchronized fun save(state: String, seats: Map<String, Int>) {
        file.parentFile!!.mkdirs()
        val json = JSONObject().put("room", room).put("state", state).put("seats", JSONObject(seats))
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use {
            it.write(json.toString().toByteArray())
            it.fd.sync() // حتى لا يضيع إذا انطفأ الهاتف فجأة
        }
        tmp.renameTo(file)
    }

    @Synchronized fun touch() { if (file.exists()) file.setLastModified(System.currentTimeMillis()) }
    @Synchronized fun delete() { file.delete() }
}
