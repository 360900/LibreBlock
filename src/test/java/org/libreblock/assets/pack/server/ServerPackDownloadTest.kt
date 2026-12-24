/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.pack.server

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.util.json.Jackson
import java.io.ByteArrayInputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.div
import kotlin.io.path.exists

class ServerPackDownloadTest {
    private val root: Path = Files.createTempDirectory("libreblock-downloads")
    private val id = UUID(0, 1)
    private val url = URI("https://example.invalid/p.zip").toURL()

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private class Recorder : DownloadProgress {
        val events = mutableListOf<String>()
        override fun title(key: String, vararg args: Any) {
            events += "title $key ${args.joinToString()}"
        }

        override fun message(key: String?, vararg args: Any) {
            events += "message $key ${args.joinToString()}"
        }

        override fun size(bytes: Long) {
            events += "size $bytes"
        }

        override fun hide() {
            events += "hide"
        }
    }

    private fun sha1(data: ByteArray) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data))

    @Test
    fun hashes() {
        assertEquals("abcdef0123456789abcdef0123456789abcdef01", ServerPackDownload.hash("ABCDEF0123456789ABCDEF0123456789ABCDEF01"))
        assertNull(ServerPackDownload.hash("abcdef0123456789abcdef0123456789abcdef0"))
        assertNull(ServerPackDownload.hash(""))
        assertNull(ServerPackDownload.hash("gbcdef0123456789abcdef0123456789abcdef01"))
    }

    @Test
    fun headers() {
        val headers = ServerPackDownload.headers("Player", UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"), "26.4", "26.4")
        assertEquals("069a79f444e94726a5befca90e38aaf5", headers["X-Minecraft-UUID"])
        assertEquals("26.4", headers["X-Minecraft-Version"])
        assertEquals("26.4", headers["X-Minecraft-Version-ID"])
        assertEquals("104.0", headers["X-Minecraft-Pack-Format"])
        assertEquals("Minecraft Java/26.4", headers["User-Agent"])
        assertEquals("Player", headers["X-Minecraft-Username"])
    }

    @Test
    fun urls() {
        assertEquals(url, ServerPackDownload.validUrl(url.toString()))
        assertNull(ServerPackDownload.validUrl("ftp://h/p.zip"))
        assertNull(ServerPackDownload.validUrl("not a url"))
        val lenient = ServerPackDownload.validUrl("https://example.invalid/a b|{c}%.zip?x=%zz")!!
        assertEquals("/a%20b%7C%7Bc%7D%25.zip", ServerPackDownload.uri(lenient).rawPath)
        assertEquals("x=%25zz", ServerPackDownload.uri(lenient).rawQuery)
        val escaped = ServerPackDownload.uri(ServerPackDownload.validUrl("https://u%41 v@example.invalid:8080/a%20b c/%e2%82%AC ü.zip?q=%41 %4#f r")!!)
        assertEquals("u%41%20v", escaped.rawUserInfo)
        assertEquals(8080, escaped.port)
        assertEquals("/a%20b%20c/%e2%82%AC%20%C3%BC.zip", escaped.rawPath)
        assertEquals("/a b c/€ ü.zip", escaped.path)
        assertEquals("q=%41%20%254", escaped.rawQuery)
        assertEquals("f%20r", escaped.rawFragment)
        assertEquals(url.toURI(), ServerPackDownload.uri(url))
    }

    @Test
    fun `request hosts are kept, converted or a download failure`() {
        val ipv6 = ServerPackDownload.uri(ServerPackDownload.validUrl("http://[::1]:8080/a b.zip")!!)
        assertEquals("[::1]", ipv6.host)
        assertEquals(8080, ipv6.port)
        assertEquals("/a%20b.zip", ipv6.rawPath)
        assertEquals("[::1]", ServerPackDownload.uri(ServerPackDownload.validUrl("http://[::1]/a.zip")!!).host)
        val zone = ServerPackDownload.uri(ServerPackDownload.validUrl("http://[fe80::1%eth0]/a b.zip")!!)
        assertEquals("[fe80::1%eth0]", zone.host)
        assertEquals("/a%20b.zip", zone.rawPath)
        assertEquals("xn--tda.invalid", ServerPackDownload.uri(ServerPackDownload.validUrl("http://ü.invalid/a.zip")!!).host)
        assertEquals("xn--tda.invalid", ServerPackDownload.uri(ServerPackDownload.validUrl("http://ü.invalid/a b.zip")!!).host)
        for (malformed in listOf("http://a_b.invalid/a.zip", "http://a_b.invalid/a b.zip", "http://%zz/a.zip", "http://a%20b/a.zip", "http://a..b/a b.zip", "http://${"a".repeat(64)}.invalid/a b.zip", "http:///a b.zip", "http://u:p@/a.zip")) {
            val parsed = ServerPackDownload.validUrl(malformed)
            assertNotNull(parsed, malformed)
            assertThrows(DownloadFailedException::class.java, { ServerPackDownload.uri(parsed!!) }, malformed)
            assertThrows(DownloadFailedException::class.java, { ServerPackDownloader.httpFetch(parsed!!, emptyMap()) }, malformed)
        }
        for (rejected in listOf("http://exa mple.invalid/a.zip", "http://[::1/a.zip", "http://[zz]/a b.zip", "http://[::1]x/a.zip")) assertNull(ServerPackDownload.validUrl(rejected), rejected)
    }

    @Test
    fun `size limit`() {
        val target = root / "file"
        ServerPackDownload.copy(ByteArrayInputStream(ByteArray(0)), target, ServerPackDownload.SIZE_LIMIT, Recorder())
        val recorder = Recorder()
        assertThrows(DownloadFailedException::class.java) { ServerPackDownload.copy(ByteArrayInputStream(ByteArray(0)), target, ServerPackDownload.SIZE_LIMIT + 1, recorder) }
        assertEquals(listOf("size ${ServerPackDownload.SIZE_LIMIT + 1}", "message download.pack.progress.percent 0"), recorder.events)
        assertThrows(ArithmeticException::class.java) { ServerPackDownload.copy(ByteArrayInputStream(ByteArray(0)), target, 0, Recorder()) }
    }

    @Test
    fun progress() {
        assertEquals(33, ServerPackDownload.percent(1, 3))
        assertEquals(66, ServerPackDownload.percent(2, 3))
    }

    @Test
    fun `readable sizes`() {
        assertEquals(listOf("1023 B", "2.0 KB", "1.5 KB", "4.8 MB"), listOf(1023L, 2048L, 1536L, 5000000L).map { ServerPackDownload.readableSize(it) })
    }

    private fun downloader(data: ByteArray, calls: MutableList<Map<String, String>>) = ServerPackDownloader(root, { mapOf("User-Agent" to "Minecraft Java/26.4") }) { _, headers ->
        calls += headers
        Pair(ByteArrayInputStream(data), data.size.toLong())
    }

    @Test
    fun `hashed download is cached`() {
        val data = "pack".toByteArray()
        val hash = sha1(data)
        val calls = mutableListOf<Map<String, String>>()
        val recorder = Recorder()
        val file = downloader(data, calls).download(DownloadRequest(id, url, hash), recorder)
        assertEquals(root / id.toString() / hash, file)
        assertEquals(1, calls.size)
        assertTrue(recorder.events.contains("message download.pack.progress.percent 100"))
        downloader(data, calls).download(DownloadRequest(id, url, hash), Recorder())
        assertEquals(1, calls.size)
        assertThrows(DownloadFailedException::class.java) { downloader("other".toByteArray(), calls).download(DownloadRequest(UUID(0, 2), url, hash), Recorder()) }
        assertTrue((root / UUID(0, 2).toString() / hash).exists())
    }

    @Test
    fun `unhashed download is named by its hash`() {
        val data = "pack".toByteArray()
        val file = downloader(data, mutableListOf()).download(DownloadRequest(id, url, null), Recorder())
        assertEquals(root / id.toString() / sha1(data), file)
        assertEquals(listOf(sha1(data)), Files.list(root / id.toString()).use { stream -> stream.map { it.fileName.toString() }.toList() })
        val log = Files.readAllLines(root / "log.json").map { Jackson.MAPPER.readValue(it, Map::class.java) }
        assertEquals(id.toString(), log.single()["id"])
        assertEquals(mapOf("name" to "$id/${sha1(data)}", "size" to 4), log.single()["file"])
        assertFalse(log.single().containsKey("hash"))
    }

    @Test
    fun `batch progress`() {
        val recorder = Recorder()
        val downloader = ServerPackDownloader(root, { emptyMap() }, { recorder }) { _, _ -> throw DownloadFailedException("no") }
        val result = downloader.downloadBatch(listOf(DownloadRequest(id, url, null), DownloadRequest(UUID(0, 2), url, null)))
        assertEquals(setOf(id, UUID(0, 2)), result.failed)
        assertEquals("title download.pack.title 1, 2", recorder.events.first())
        assertEquals("title download.pack.failed 2, 2", recorder.events[recorder.events.size - 2])
        val log = Files.readAllLines(root / "log.json").map { Jackson.MAPPER.readValue(it, Map::class.java) }
        assertEquals(listOf("download_failed", "download_failed"), log.map { it["error"] })
    }

    @Test
    fun `a batch stops with its binding and sends the headers it was requested with`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        val callbacks = AtomicInteger()
        val recorder = Recorder()
        var name = "first"
        val sent = mutableListOf<String?>()
        var current: DownloadProgress = recorder
        val downloader = ServerPackDownloader(root, { mapOf("X-Minecraft-Username" to name) }, { current }) { _, headers ->
            sent += headers["X-Minecraft-Username"]
            entered.countDown()
            check(release.await(30, TimeUnit.SECONDS))
            Pair(ByteArrayInputStream(ByteArray(10)), 10L)
        }
        var live = true
        downloader.download(listOf(DownloadRequest(id, url, null)), { live }) { callbacks.incrementAndGet() }
        assertTrue(entered.await(30, TimeUnit.SECONDS))
        val before = recorder.events.toList()
        live = false
        current = Recorder()
        downloader.download(listOf(DownloadRequest(UUID(0, 2), url, null)), { true }) { done.countDown() }
        name = "second"
        release.countDown()
        assertTrue(done.await(30, TimeUnit.SECONDS))
        assertEquals(0, callbacks.get())
        assertEquals(before, recorder.events)
        assertEquals(listOf<String?>("first", "first"), sent)
    }

    @Test
    fun `toast shows each change and hides after a successful batch`() {
        val shown = mutableListOf<Pair<ToastText, ToastText?>>()
        var hidden = 0
        val data = ByteArray(ServerPackDownload.BUFFER * 2)
        val downloader = ServerPackDownloader(root, { emptyMap() }, { ToastProgress({ title, message -> shown += title to message }) { hidden++ } }) { _, _ -> Pair(ByteArrayInputStream(data), data.size.toLong()) }
        downloader.downloadBatch(listOf(DownloadRequest(id, url, null)))
        val title = ToastText("download.pack.title", listOf(1, 1))
        assertEquals(listOf(title to null) + listOf(0L, 50L, 100L).map { title to ToastText("download.pack.progress.percent", listOf(it)) }, shown)
        assertEquals(1, hidden)
    }

    @Test
    fun `a request start keeps the previous message`() {
        val shown = mutableListOf<Pair<ToastText, ToastText?>>()
        val data = ByteArray(1)
        val downloader = ServerPackDownloader(root, { emptyMap() }, { ToastProgress({ title, message -> shown += title to message }) {} }) { _, _ -> Pair(ByteArrayInputStream(data), data.size.toLong()) }
        downloader.downloadBatch(listOf(DownloadRequest(id, url, null), DownloadRequest(UUID(0, 2), url, null)))
        val percents = listOf(0L, 100L).map { ToastText("download.pack.progress.percent", listOf(it)) }
        val first = ToastText("download.pack.title", listOf(1, 2))
        val second = ToastText("download.pack.title", listOf(2, 2))
        assertEquals(listOf(first to null) + percents.map { first to it } + (second to percents[1]) + percents.map { second to it }, shown)
    }

    @Test
    fun `toast keeps the failure title without a message`() {
        val shown = mutableListOf<Pair<ToastText, ToastText?>>()
        var hidden = 0
        val downloader = ServerPackDownloader(root, { emptyMap() }, { ToastProgress({ title, message -> shown += title to message }) { hidden++ } }) { _, _ -> throw DownloadFailedException("no") }
        downloader.downloadBatch(listOf(DownloadRequest(id, url, null)))
        assertEquals(ToastText("download.pack.failed", listOf(1, 1)) to null, shown.last())
        assertEquals(0, hidden)
    }

    private fun file(folder: String, time: Long): Path {
        val file = Files.createDirectories(root / folder) / "f$time"
        Files.writeString(file, "")
        Files.setLastModifiedTime(file, FileTime.fromMillis(time * 1000))
        return file
    }

    @Test
    fun `vacuum keeps the newest file of each folder`() {
        val x = listOf(file("x", 100), file("x", 90), file("x", 80))
        val others = (1L..19L).map { file("f$it", it) }
        ServerPackDownload.vacuum(root)
        assertEquals(listOf(true, false, false), x.map { it.exists() })
        assertTrue(others.all { it.exists() })
    }

    @Test
    fun `vacuum deletes the oldest file and its folder`() {
        val files = (1L..21L).map { file("f$it", it) }
        Files.writeString(root / "log.json", "")
        ServerPackDownload.vacuum(root)
        assertFalse(files[0].exists())
        assertFalse((root / "f1").exists())
        assertTrue(files.drop(1).all { it.exists() })
        assertTrue((root / "log.json").exists())
    }

    /** The server of the left connection keeps its body open and sends nothing. */
    @Test
    fun `a download that hangs does not hold up the next connection's`() {
        val entered = CountDownLatch(1)
        val never = CountDownLatch(1)
        val done = CountDownLatch(1)
        val callbacks = AtomicInteger()
        val hanging = object : java.io.InputStream() {
            override fun read(): Int {
                entered.countDown()
                try {
                    never.await()
                } catch (error: InterruptedException) {
                    throw java.io.IOException(error)
                }
                return -1
            }
        }
        val downloader = ServerPackDownloader(root, { emptyMap() }) { address, _ -> Pair(if (address == url) hanging else ByteArrayInputStream(ByteArray(10)), null) }
        var live = true
        downloader.download(listOf(DownloadRequest(id, url, null)), { live }) { callbacks.incrementAndGet() }
        assertTrue(entered.await(30, TimeUnit.SECONDS))
        downloader.cancel()
        live = false
        downloader.cancel()
        downloader.download(listOf(DownloadRequest(UUID(0, 2), URI("https://example.invalid/next.zip").toURL(), null)), { true }) { if (it.files.size == 1) done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(0, callbacks.get())
        assertEquals(1, Files.readAllLines(root / "log.json").size)
        assertEquals(0L, Files.list(root / id.toString()).use { it.count() })
        never.countDown()
    }
}
