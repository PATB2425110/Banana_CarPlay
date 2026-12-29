package com.dbtool.carplay.ecarx.media

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import java.io.FileNotFoundException

/**
 * 跨进程只读专辑封面 Provider（`content://<applicationId>.cover/cover.jpg?v=<n>`）。
 *
 * ## 为什么比本地 HTTP/HTTPS 更适合 CS11 仪表盘
 *
 * 实车日志（2026-12-29 `21:54:29`，`QUALCOMM CS11`）证实：
 * 即使发的是明文 `http://127.0.0.1:<port>/cover.jpg?v=1`，车机仪表盘对应的客户端
 * 仍会强走 TLS/HTTPS 并强校验 CA 证书链，导致自签名 TLS 也被拒
 * （`SSLHandshakeException: Handshake failed`）。
 *
 * `content://` URI 直接通过 Android Binder 传 `ParcelFileDescriptor`，
 * 完全绕开 HTTP/HTTPS/TLS 与证书校验，同时在 `openFile` 里能直接打印 `callingPackage`。
 */
class CoverContentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = MIME_JPEG

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!mode.startsWith("r")) {
            throw SecurityException("CoverContentProvider is read-only (mode=$mode)")
        }
        val ctx = context ?: throw FileNotFoundException("no context")
        val file = coverFile(ctx)
        if (!file.exists() || file.length() <= 0L) {
            Log.d(TAG, "openFile 404 uri=$uri caller=$callingPackage")
            throw FileNotFoundException("cover not ready: $uri")
        }
        Log.i(TAG, "openFile 200 uri=$uri size=${file.length()} caller=$callingPackage")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        private const val TAG = "DBPlay-CoverUri"
        private const val FILE_NAME = "album_cover.jpg"
        private const val TMP_FILE_NAME = "album_cover.jpg.tmp"
        private const val MIME_JPEG = "image/jpeg"

        @Volatile
        private var hasCover: Boolean = false

        private val writeLock = Any()

        private fun coverFile(context: Context): File = File(context.cacheDir, FILE_NAME)

        fun authority(context: Context): String = "${context.packageName}.cover"

        /** 当前封面 `content://` URI；尚未写入任何真实封面字节时返回 `null`。 */
        fun coverUrl(context: Context, tag: String): String? {
            if (!hasCover) return null
            val file = coverFile(context)
            if (!file.exists() || file.length() <= 0L) return null
            return "content://${authority(context)}/cover.jpg?v=$tag"
        }

        /** 原子写入最新封面字节并返回带 `?v=<tag>` 的 `content://` URI。 */
        fun updateCover(context: Context, bytes: ByteArray?, tag: String): String? {
            if (bytes == null || bytes.isEmpty()) {
                clear(context)
                return null
            }
            return synchronized(writeLock) {
                runCatching {
                    val dir = context.cacheDir
                    if (!dir.exists()) dir.mkdirs()
                    val tmp = File(dir, TMP_FILE_NAME)
                    val target = coverFile(context)
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(target)) {
                        target.writeBytes(bytes)
                        tmp.delete()
                    }
                    hasCover = true
                    val url = "content://${authority(context)}/cover.jpg?v=$tag"
                    Log.i(TAG, "封面已写入：$url（${bytes.size} 字节）")
                    url
                }.getOrElse { error ->
                    Log.w(TAG, "写入封面文件失败：$error")
                    null
                }
            }
        }

        fun clear(context: Context) {
            synchronized(writeLock) {
                hasCover = false
                runCatching { coverFile(context).delete() }
                runCatching { File(context.cacheDir, TMP_FILE_NAME).delete() }
            }
        }
    }
}
