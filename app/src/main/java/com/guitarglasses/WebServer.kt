package com.guitarglasses

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * A tiny HTTP server that runs on the glasses only while the "receive songs" screen is open.
 * The iPhone opens it in Safari (same Wi-Fi or the iPhone's hotspot). Every API call must carry
 * the 4-digit PIN shown on the glasses, so other people on the network can't edit songs.
 * After 10 wrong PINs the server stops accepting any PIN until the screen is reopened.
 */
class WebServer(
    private val context: Context,
    private val repo: SongRepository,
    /** 4-digit PIN; kept between sessions so Safari remembers it. */
    val pin: String,
    private val onChanged: () -> Unit,
) {
    val port = 8080
    @Volatile private var failures = 0
    private var server: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(4)

    fun start() {
        if (server != null) return
        val s = ServerSocket().apply { reuseAddress = true; bind(java.net.InetSocketAddress(port)) }
        server = s
        Thread({
            while (!s.isClosed) {
                try {
                    val client = s.accept()
                    pool.execute { handle(client) }
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                }
            }
        }, "web-server").start()
    }

    companion object {
        fun newPin(): String = "%04d".format(java.security.SecureRandom().nextInt(10000))
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        server = null
        pool.shutdown()
    }

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: ByteArray)

    private fun handle(socket: Socket) {
        socket.use { sock ->
            try {
                sock.soTimeout = 15000
                val input = BufferedInputStream(sock.getInputStream())
                val req = readRequest(input) ?: return
                val out = sock.getOutputStream()
                route(req, out)
            } catch (_: Exception) {
            }
        }
    }

    private fun readLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) return buf.toString("UTF-8").trimEnd('\r')
            buf.write(b)
            if (buf.size() > 16 * 1024) return null
        }
    }

    private fun readRequest(input: InputStream): Request? {
        val first = readLine(input) ?: return null
        val parts = first.split(' ')
        if (parts.size < 2) return null
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        if (len > 1_000_000) return null
        val body = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(body, read, len - read)
            if (n < 0) break
            read += n
        }
        val target = parts[1]
        val path = URLDecoder.decode(target.substringBefore('?'), "UTF-8")
        val query = target.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
        return Request(parts[0].uppercase(), path, query, headers, body)
    }

    private fun send(out: OutputStream, status: String, type: String, body: ByteArray) {
        val head = "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private fun json(out: OutputStream, status: String, value: Any) =
        send(out, status, "application/json; charset=utf-8", value.toString().toByteArray(Charsets.UTF_8))

    private fun route(req: Request, out: OutputStream) {
        if (req.method == "GET" && (req.path == "/" || req.path == "/index.html")) {
            val html = context.assets.open("web/index.html").use { it.readBytes() }
            send(out, "200 OK", "text/html; charset=utf-8", html)
            return
        }
        val given = req.headers["x-pin"]
        val authed = failures < 10 && given == pin
        if (!authed) {
            if (given != null && given != pin) failures++
            return json(out, "403 Forbidden", JSONObject().put("error", if (failures >= 10) "locked" else "bad pin"))
        }

        val api = "/api/songs"
        when {
            req.path == api && req.method == "GET" -> {
                val arr = JSONArray()
                repo.list().forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist ?: "")) }
                json(out, "200 OK", arr)
            }
            req.path == api && req.method == "POST" -> {
                val id = repo.create(String(req.body, Charsets.UTF_8))
                onChanged()
                json(out, "200 OK", JSONObject().put("id", id))
            }
            req.path.startsWith("$api/") -> {
                val id = req.path.removePrefix("$api/")
                when (req.method) {
                    "GET" -> {
                        val text = repo.read(id) ?: return json(out, "404 Not Found", JSONObject().put("error", "not found"))
                        send(out, "200 OK", "text/plain; charset=utf-8", text.toByteArray(Charsets.UTF_8))
                    }
                    "PUT" -> {
                        val saved = repo.save(id, String(req.body, Charsets.UTF_8))
                            ?: return json(out, "400 Bad Request", JSONObject().put("error", "bad name"))
                        onChanged()
                        json(out, "200 OK", JSONObject().put("id", saved))
                    }
                    "DELETE" -> {
                        repo.delete(id)
                        onChanged()
                        json(out, "200 OK", JSONObject().put("ok", true))
                    }
                    else -> json(out, "405 Method Not Allowed", JSONObject())
                }
            }
            else -> json(out, "404 Not Found", JSONObject().put("error", "not found"))
        }
    }
}
