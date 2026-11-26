package it.tvlauncher.home.cast.web

import android.content.Context
import android.util.Log
import it.tvlauncher.home.cast.Cast
import it.tvlauncher.home.cast.sender.CastHub
import it.tvlauncher.home.cast.sender.WebViewer
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Tiny HTTP server for browsers, no PIN: `/` is the viewer page, `/live.mp4` is the never-ending stream.
 * Anyone on the LAN who knows the address can watch.
 */
class WebServer(private val context: Context, private val hub: CastHub) {
    private var server: ServerSocket? = null

    fun start() {
        val s = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(Cast.WEB_PORT))
        }
        server = s
        Thread({ acceptLoop(s) }, "cast-web").start()
    }

    fun stop() {
        runCatching { server?.close() }
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val c = try {
                s.accept()
            } catch (e: IOException) {
                break
            }
            Thread({ handle(c) }, "cast-web-request").start()
        }
    }

    private fun handle(c: Socket) {
        var handedOver = false
        try {
            c.soTimeout = REQUEST_TIMEOUT_MS
            val path = readPath(c) ?: return
            c.soTimeout = 0
            val out = c.getOutputStream()
            when (path) {
                "/", "/index.html" -> page(out)
                "/live.mp4" -> {
                    c.tcpNoDelay = true
                    if (hub.add(WebViewer(c))) handedOver = true else reply(out, 503, "Troppi spettatori")
                }
                else -> reply(out, 404, "Non trovato")
            }
        } catch (e: IOException) {
            // browser went away
        } catch (e: Exception) {
            Log.w(TAG, "request failed", e)
        } finally {
            if (!handedOver) runCatching { c.close() }
        }
    }

    /** Path of a GET request without its query string, or null for anything else. */
    private fun readPath(c: Socket): String? {
        val reader = BufferedReader(InputStreamReader(c.getInputStream(), Charsets.ISO_8859_1))
        val parts = reader.readLine()?.split(' ') ?: return null
        if (parts.size < 2 || parts[0] != "GET") return null
        repeat(MAX_HEADER_LINES) { if (reader.readLine().isNullOrEmpty()) return parts[1].substringBefore('?') }
        return null
    }

    private fun page(out: OutputStream) {
        val body = context.assets.open(PAGE_ASSET).use { it.readBytes() }
        val head = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private fun reply(out: OutputStream, code: Int, text: String) {
        val body = text.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code $text\r\nContent-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private companion object {
        const val TAG = "WebServer"
        const val PAGE_ASSET = "cast_viewer.html"
        const val REQUEST_TIMEOUT_MS = 5_000
        const val MAX_HEADER_LINES = 100
    }
}
