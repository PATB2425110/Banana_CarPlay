package com.dbtool.carplay.ecarx.media

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket

/**
 * 零依赖的自签名 TLS 上下文构建器（仅用于 `127.0.0.1` 封面回环服务）。
 *
 * ## 为什么自己编 DER 而不引 BouncyCastle / 调 `sun.security.*`
 *
 * - Android 9（API 28）没有公开的 X.509 签发 API，`sun.security.*` 在真机上不存在；
 * - 为一张回环测试证书引几 MB 的 BouncyCastle 依赖不值得；
 * - 一张最小合法的 X.509 v3 自签名证书（`CN=127.0.0.1` + SAN `IP:127.0.0.1, DNS:localhost`）
 *   的 DER 编码只有几十行纯 JDK 代码，API 21～36 与桌面 JVM 行为完全一致。
 */
internal object LocalCoverTlsSupport {

    private val KEY_STORE_PASSWORD = charArrayOf('d', 'b', 'p', 'l', 'a', 'y')

    /** `1.2.840.113549.1.1.11` = `sha256WithRSAEncryption` */
    private val OID_SHA256_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 11)

    /** `2.5.4.3` = `commonName` */
    private val OID_COMMON_NAME = intArrayOf(2, 5, 4, 3)

    /** `2.5.29.17` = `subjectAltName` */
    private val OID_SUBJECT_ALT_NAME = intArrayOf(2, 5, 29, 17)

    @Volatile
    private var cachedContext: SSLContext? = null

    /** 创建绑定到 `127.0.0.1` 随机端口的 `SSLServerSocket`。 */
    fun createLoopbackServerSocket(backlog: Int): SSLServerSocket {
        val context = getOrCreateContext()
        val server = context.serverSocketFactory.createServerSocket(
            0,
            backlog,
            InetAddress.getByName("127.0.0.1"),
        ) as SSLServerSocket
        server.needClientAuth = false
        return server
    }

    @Synchronized
    private fun getOrCreateContext(): SSLContext {
        cachedContext?.let { return it }
        val keyPair = KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048)
        }.generateKeyPair()
        val cert = buildSelfSignedCertificate(keyPair.public, keyPair.private)
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, KEY_STORE_PASSWORD)
            setKeyEntry("cover", keyPair.private, KEY_STORE_PASSWORD, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, KEY_STORE_PASSWORD)
        }
        val context = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, null)
        }
        cachedContext = context
        return context
    }

    internal fun buildSelfSignedCertificate(
        publicKey: PublicKey,
        privateKey: PrivateKey,
    ): X509Certificate {
        val algId = derSequence(derOid(OID_SHA256_WITH_RSA), derNull())
        val name = derSequence(
            derSet(
                derSequence(
                    derOid(OID_COMMON_NAME),
                    derUtf8String("127.0.0.1"),
                ),
            ),
        )
        // 覆盖 2020～2040（UTCTime 格式），避免车机时钟略偏时提前失效。
        val validity = derSequence(
            derUtcTime("200101000000Z"),
            derUtcTime("400101000000Z"),
        )
        val sanValue = derSequence(
            // [2] IMPLICIT IA5String = dNSName "localhost"
            derTagged(0x82, "localhost".toByteArray(Charsets.US_ASCII)),
            // [7] IMPLICIT OCTET STRING = iPAddress 127.0.0.1
            derTagged(0x87, byteArrayOf(127, 0, 0, 1)),
        )
        val extensions = derTagged(
            0xA3,
            derSequence(
                derSequence(
                    derOid(OID_SUBJECT_ALT_NAME),
                    derOctetString(sanValue),
                ),
            ),
        )
        val tbsCertificate = derSequence(
            derTagged(0xA0, derInteger(byteArrayOf(0x02))), // v3
            derInteger(byteArrayOf(0x01, 0x23, 0x45, 0x67)),
            algId,
            name,
            validity,
            name,
            publicKey.encoded,
            extensions,
        )
        val sigBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(privateKey)
            update(tbsCertificate)
            sign()
        }
        val certDer = derSequence(
            tbsCertificate,
            algId,
            derBitString(sigBytes),
        )
        val factory = CertificateFactory.getInstance("X.509")
        return factory.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    // --------------------------------------------------------------- DER 编码

    private fun derLength(len: Int): ByteArray = when {
        len < 0x80 -> byteArrayOf(len.toByte())
        len <= 0xFF -> byteArrayOf(0x81.toByte(), len.toByte())
        len <= 0xFFFF -> byteArrayOf(
            0x82.toByte(),
            (len ushr 8).toByte(),
            len.toByte(),
        )
        else -> byteArrayOf(
            0x83.toByte(),
            (len ushr 16).toByte(),
            (len ushr 8).toByte(),
            len.toByte(),
        )
    }

    private fun derWrap(tag: Int, content: ByteArray): ByteArray {
        val len = derLength(content.size)
        return ByteArray(1 + len.size + content.size).also { out ->
            out[0] = tag.toByte()
            System.arraycopy(len, 0, out, 1, len.size)
            System.arraycopy(content, 0, out, 1 + len.size, content.size)
        }
    }

    private fun concat(parts: Array<out ByteArray>): ByteArray {
        val total = parts.sumOf { it.size }
        return ByteArray(total).also { out ->
            var offset = 0
            for (part in parts) {
                System.arraycopy(part, 0, out, offset, part.size)
                offset += part.size
            }
        }
    }

    private fun derSequence(vararg parts: ByteArray): ByteArray = derWrap(0x30, concat(parts))

    private fun derSet(vararg parts: ByteArray): ByteArray = derWrap(0x31, concat(parts))

    private fun derTagged(tag: Int, content: ByteArray): ByteArray = derWrap(tag, content)

    private fun derInteger(value: ByteArray): ByteArray = derWrap(0x02, value)

    private fun derBitString(value: ByteArray): ByteArray {
        val content = ByteArray(1 + value.size)
        content[0] = 0x00 // unused bits
        System.arraycopy(value, 0, content, 1, value.size)
        return derWrap(0x03, content)
    }

    private fun derOctetString(value: ByteArray): ByteArray = derWrap(0x04, value)

    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

    private fun derUtf8String(value: String): ByteArray =
        derWrap(0x0C, value.toByteArray(Charsets.UTF_8))

    private fun derUtcTime(value: String): ByteArray =
        derWrap(0x17, value.toByteArray(Charsets.US_ASCII))

    private fun derOid(arcs: IntArray): ByteArray {
        require(arcs.size >= 2)
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val buf = ByteArray(5)
            var idx = buf.lastIndex
            buf[idx] = (v and 0x7F).toByte()
            v = v ushr 7
            while (v > 0) {
                idx--
                buf[idx] = ((v and 0x7F) or 0x80).toByte()
                v = v ushr 7
            }
            out.write(buf, idx, buf.size - idx)
        }
        return derWrap(0x06, out.toByteArray())
    }
}
