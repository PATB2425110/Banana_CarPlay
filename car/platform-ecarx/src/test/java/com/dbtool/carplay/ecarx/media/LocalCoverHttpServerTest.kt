package com.dbtool.carplay.ecarx.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class LocalCoverHttpServerTest {

    @Test
    fun coverUrlIsNullBeforeFirstCoverBytes() {
        val server = LocalCoverHttpServer()
        try {
            val port = server.start()
            assertTrue(port > 0)
            assertNull(server.coverUrl("0"))
            val written = server.updateCover(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()), "1")
            assertNotNull(written)
            assertTrue(written!!.endsWith("/cover.jpg?v=1"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun plainHttpAndTlsShareSamePort() {
        val payload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val server = LocalCoverHttpServer()
        try {
            val port = server.start()
            assertTrue(port > 0)
            server.updateCover(payload, "1")

            // 1. Plain HTTP
            val httpBody = Socket("127.0.0.1", port).use { s ->
                s.soTimeout = 3000
                s.getOutputStream().write(
                    "GET /cover.jpg?v=1 HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nUser-Agent: TestHttp/1.0\r\n\r\n"
                        .toByteArray(Charsets.UTF_8),
                )
                s.getOutputStream().flush()
                readHttpBody(s.getInputStream().readBytes())
            }
            assertArrayEquals(payload, httpBody)

            // 2. TLS (self-signed trust-all client) on the exact same port
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            val clientContext = SSLContext.getInstance("TLS").apply {
                init(null, trustAll, SecureRandom())
            }
            val tlsBody = (clientContext.socketFactory.createSocket("127.0.0.1", port) as SSLSocket).use { s ->
                s.soTimeout = 3000
                s.startHandshake()
                s.getOutputStream().write(
                    "GET /cover.jpg?v=1 HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nUser-Agent: TestTls/1.0\r\n\r\n"
                        .toByteArray(Charsets.UTF_8),
                )
                s.getOutputStream().flush()
                val out = ByteArrayOutputStream()
                val buf = ByteArray(1024)
                val inp = s.getInputStream()
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                readHttpBody(out.toByteArray())
            }
            assertArrayEquals(payload, tlsBody)
        } finally {
            server.stop()
        }
    }

    private fun readHttpBody(raw: ByteArray): ByteArray {
        val text = String(raw, Charsets.ISO_8859_1)
        assertTrue("Expected 200 OK, got: ${text.take(80)}", text.startsWith("HTTP/1.0 200 OK"))
        val split = text.indexOf("\r\n\r\n")
        assertTrue("Missing header separator", split >= 0)
        return raw.copyOfRange(split + 4, raw.size)
    }
}
