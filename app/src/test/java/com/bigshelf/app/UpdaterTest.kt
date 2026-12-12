package com.bigshelf.app

import com.bigshelf.app.data.Updater
import com.bigshelf.app.data.applyDelta
import com.bigshelf.app.data.sha256
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdaterTest {
    @get:Rule val folder = TemporaryFolder()

    private fun asset(name: String, size: Int) = """
        {"name":"$name","size":$size,"digest":"sha256:${"a".repeat(64)}",
         "browser_download_url":"https://github.com/aswin-haridas/bigshelf-android/releases/download/v1.100.0/$name"}
    """

    private fun release(size: Int = 60) = """
        {"tag_name":"v1.100.0","assets":[${asset("bigshelf.apk", 100)},${asset("bigshelf-from-v1.99.0.delta", size)}]}
    """

    @Test fun selectsOnlyNewerVersionsAndMatchingSmallerPatches() {
        assertEquals(60L, Updater.availableRelease(release(), "1.99.0")!!.patch!!.size)
        assertNull(Updater.availableRelease(release(), "1.98.0")!!.patch)
        assertNull(Updater.availableRelease(release(101), "1.99.0")!!.patch)
        assertNull(Updater.availableRelease(release(), "1.100.0"))
        assertNull(Updater.availableRelease(release(), "1.101.0"))
        assertNull(Updater.availableRelease(release().replace("github.com", "example.org"), "1.99.0"))
    }

    @Test fun appliesLiteralAndCopiedBytesAndRejectsInvalidInputs() {
        val old = folder.newFile().apply { writeText("12345") }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes)).use {
            it.writeBytes("BSD1")
            it.write(old.sha256())
            it.writeInt(5)
            it.writeInt(-2)
            it.writeBytes("AB")
            it.writeInt(3)
            it.writeInt(1)
        }
        fun decode(size: Long) = ByteArrayOutputStream().also {
            applyDelta(old, bytes.toByteArray().inputStream(), it, size)
        }.toString("UTF-8")
        assertEquals("AB234", decode(5))
        assertThrows(IllegalArgumentException::class.java) { decode(4) }
        old.writeText("wrong")
        assertThrows(IllegalArgumentException::class.java) { decode(5) }
    }

    @Test fun corruptPatchFallsBackToVerifiedApk() {
        val base = folder.newFile()
        val target = folder.newFile()
        val apk = Updater.Asset("apk", 3, "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        val update = Updater.Release("v1.100.0", apk, apk.copy(url = "delta"))
        val requests = mutableListOf<String>()
        Updater.prepare(base, update, target) { asset, output ->
            requests.add(asset.url)
            output.writeText(if (asset == apk) "abc" else "bad")
        }
        assertEquals(listOf("delta", "apk"), requests)
        assertEquals("abc", target.readText())
        assertThrows(IllegalStateException::class.java) {
            Updater.prepare(base, update, target) { _, output -> output.writeText("bad") }
        }
    }
}
