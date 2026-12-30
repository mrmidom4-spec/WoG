package com.example.games

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

object Games {
    val ID = Regex("[a-z0-9]([a-z0-9-]{0,40}[a-z0-9])?")
    private val CATEGORIES = setOf("cards", "board", "strategy", "action", "adventure",
        "horror", "puzzle", "arcade", "racing", "sports")
    private val MODES = setOf("offline", "hotspot", "lan", "bluetooth", "online",
        "bot", "pass_and_play") // القيمتان الأخيرتان قديمتان وتعاملان كـ offline
    private const val HOST = ".wog.invalid"

    fun dir(c: Context) = File(c.filesDir, "games").apply { mkdirs() }
    fun origin(id: String) = "https://$id$HOST"
    private fun read(d: File) =
        JSONObject(File(d, "manifest.json").readText().removePrefix("\uFEFF"))
    fun manifest(c: Context, id: String) = read(File(dir(c), id))
    private fun cover(d: File) = listOf("cover.png", "cover.jpg").firstOrNull { File(d, it).isFile }

    fun list(c: Context): String = JSONArray(dir(c).listFiles().orEmpty().mapNotNull { d ->
        runCatching { read(d).put("cover", "${origin(d.name)}/${cover(d)}") }.getOrNull()
    }).toString()

    /** يعيد id عند النجاح، و null إذا كانت الحزمة غير مطابقة */
    fun install(c: Context, uri: Uri): String? = runCatching {
        val tmp = File(c.cacheDir, "install")
        tmp.deleteRecursively()
        tmp.mkdirs()
        try {
            unzip(c.contentResolver.openInputStream(uri)!!, tmp)
            val m = read(tmp)
            validate(m)
            require(File(tmp, "index.html").isFile && cover(tmp) != null)
            val id = m.getString("id")
            val target = File(dir(c), id)
            target.deleteRecursively()
            check(tmp.renameTo(target))
            id
        } finally {
            tmp.deleteRecursively()
        }
    }.getOrNull()

    private fun validate(m: JSONObject) {
        require((m.get("id") as String).matches(ID))
        for (key in listOf("name", "description")) {
            val o = m.getJSONObject(key)
            for (lang in listOf("ar", "en")) require((o.get(lang) as String).isNotBlank())
        }
        require((m.get("version") as String).isNotBlank())
        require(m.getString("category") in CATEGORIES)
        require(m.get("ageRating") is Int)
        require(m.optString("orientation", "any") in setOf("any", "portrait", "landscape"))
        val players = m.getJSONObject("players")
        val min = players.get("min") as Int
        require(min >= 1 && players.get("max") as Int >= min)
        val modes = m.getJSONArray("modes")
        require(modes.length() > 0 && (0 until modes.length()).all { modes.getString(it) in MODES })
    }

    private fun unzip(input: InputStream, to: File) = ZipInputStream(input).use { zip ->
        val root = to.canonicalPath + File.separator
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
            val entry = zip.nextEntry ?: break
            val file = File(to, entry.name)
            require(file.canonicalPath.startsWith(root))
            if (entry.isDirectory) { file.mkdirs(); continue }
            file.parentFile!!.mkdirs()
            file.outputStream().use { out ->
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total < 500L * 1024 * 1024)
                    out.write(buffer, 0, n)
                }
            }
        }
    }

    /** يقدم ملفات اللعبة محليا، ولكل لعبة نطاق مستقل */
    fun serve(c: Context, uri: Uri): WebResourceResponse? {
        val host = uri.host ?: return null
        if (!host.endsWith(HOST)) return null
        val id = host.removeSuffix(HOST)
        if (!id.matches(ID)) return null
        val root = File(dir(c), id)
        val file = File(root, uri.path.orEmpty().trimStart('/'))
        if (!file.canonicalPath.startsWith(root.canonicalPath + File.separator) || !file.isFile)
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                emptyMap(), "".byteInputStream())
        val ext = file.extension.lowercase()
        val mime = when (ext) {
            "html" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "wasm" -> "application/wasm"
            "json" -> "application/json"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: "application/octet-stream"
        }
        val csp = "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:"
        return WebResourceResponse(mime, "utf-8", 200, "OK",
            mapOf("Content-Security-Policy" to csp), file.inputStream())
    }
}
