package com.bigshelf.app.data

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

internal fun File.sha256(): ByteArray = inputStream().use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
    }
    digest.digest()
}

/** Decode .github/scripts/apk_delta.py records with bounded memory and output size. */
internal fun applyDelta(base: File, patch: InputStream, output: OutputStream, apkSize: Long) {
    DataInputStream(GZIPInputStream(patch).buffered()).use { data ->
        require(data.readInt() == 0x42534431) // BSD1
        val hash = ByteArray(32)
        data.readFully(hash)
        require(hash.contentEquals(base.sha256()))
        var remaining = data.readInt().toLong()
        require(remaining == apkSize && remaining > 0)
        val buffer = ByteArray(65536)
        RandomAccessFile(base, "r").use { source ->
            while (remaining > 0) {
                val record = data.readInt()
                var length = kotlin.math.abs(record.toLong())
                require(length in 1..remaining)
                remaining -= length
                if (record > 0) {
                    val offset = data.readInt().toLong()
                    require(offset >= 0 && offset + length <= source.length())
                    source.seek(offset)
                }
                while (length > 0) {
                    val n = minOf(length, buffer.size.toLong()).toInt()
                    if (record > 0) source.readFully(buffer, 0, n) else data.readFully(buffer, 0, n)
                    output.write(buffer, 0, n)
                    length -= n
                }
            }
        }
        require(data.read() == -1)
    }
}
