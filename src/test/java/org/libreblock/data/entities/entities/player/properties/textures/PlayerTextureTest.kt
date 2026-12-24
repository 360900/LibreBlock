/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.entities.player.properties.textures

import de.bixilon.kutil.url.URLUtil.toURL
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.util.AssetsOptions
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.ServerSocket
import java.net.SocketAddress
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue


class PlayerTextureTest {

    @Test
    fun extractHash() {
        val texture = PlayerTexture("http://textures.minecraft.net/texture/3332bc99aa717270cbcb1a65426a515c97f7462fce85bca05b6fe82d90f3a82f".toURL())
        assertEquals("3332bc99aa717270cbcb1a65426a515c97f7462fce85bca05b6fe82d90f3a82f", texture.getHash())
    }

    @Test
    fun testLeading0Hash() {
        val texture = PlayerTexture("https://textures.minecraft.net/texture/f4639b3bb2b47f0e567e7a1ca094d38dfa57ce80d79b8cf507479d619ae67b7".toURL())
        assertEquals("0f4639b3bb2b47f0e567e7a1ca094d38dfa57ce80d79b8cf507479d619ae67b7", texture.getHash())
    }

    /** rendering/skins-capes statement 12: the texture request goes through the configured proxy, here the proxy selector of the runtime. */
    @Test
    fun `download goes through the configured proxy`() {
        val previous = ProxySelector.getDefault()
        val selected = mutableListOf<URI>()
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val request = CompletableFuture<String>()
            Thread {
                runCatching {
                    server.accept().use {
                        request.complete(it.getInputStream().bufferedReader().readLine())
                        it.getOutputStream().apply { write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray()); flush() }
                    }
                }
            }.apply { isDaemon = true }.start()
            ProxySelector.setDefault(object : ProxySelector() {
                override fun select(uri: URI): List<Proxy> = listOf(Proxy(Proxy.Type.HTTP, server.localSocketAddress)).also { selected += uri }
                override fun connectFailed(uri: URI, address: SocketAddress, exception: IOException) = Unit
            })
            try {
                val hash = "ab".repeat(30) + java.lang.Long.toHexString(System.nanoTime()).padStart(16, '0').takeLast(4)
                val texture = PlayerTexture("https://textures.minecraft.net/texture/$hash".toURL())
                assertThrows<IOException> { texture.read() }
                assertEquals("CONNECT textures.minecraft.net:443 HTTP/1.1", request.get(10, TimeUnit.SECONDS))
                assertEquals(listOf("textures.minecraft.net"), selected.map { it.host }.distinct())
            } finally {
                ProxySelector.setDefault(previous)
            }
        }
    }

    private open class Response(private val body: ByteArray, private val length: Int = body.size) : HttpURLConnection(URI("https://textures.minecraft.net/").toURL()) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = 200
        override fun getContentLengthLong() = length.toLong()
        override fun getInputStream() = ByteArrayInputStream(body)
    }

    private class Served(hash: String, vararg responses: Response) : PlayerTexture("https://textures.minecraft.net/texture/$hash".toURL()) {
        val left = ArrayDeque(responses.toList())
        override fun connect() = left.removeFirst()
    }

    private val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()

    private fun stored(action: (String, File) -> Unit) {
        val previous = AssetsOptions.path
        val root = Files.createTempDirectory("libreblock-skins")
        AssetsOptions.path = root
        try {
            action("ab", PlayerTexture.path(PlayerTexture.digest("ab")).toFile())
        } finally {
            AssetsOptions.path = previous
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a stored texture that was cut off is loaded again`() = stored { hash, file ->
        for (size in listOf(0, 20, 40, png.size - 12, png.size - 1)) {
            file.parentFile.mkdirs()
            file.writeBytes(png.copyOf(size))
            val texture = Served(hash, Response(png))
            assertContentEquals(png, texture.read(), "$size bytes")
            assertContentEquals(png, file.readBytes())
            assertEquals(0, texture.left.size)
        }
        assertContentEquals(png, Served(hash).read())
        assertEquals(listOf(file.name), file.parentFile.list()!!.toList())
    }

    @Test
    fun `a download that is cut off is repeated once and never stored`() = stored { hash, file ->
        val short = Response(png.copyOf(png.size / 2), png.size)
        val unknown = Response(png.copyOf(png.size - 12), -1)
        assertThrows<IOException> { Served(hash, short, unknown).read() }
        assertEquals(false, file.exists())
        assertContentEquals(png, Served(hash, short, Response(png, -1)).read())
        assertContentEquals(png, file.readBytes())
    }

    @Test
    fun `a connection that breaks off is tried once more, with a time limit`() = stored { hash, _ ->
        val broken = object : Response(png) {
            override fun getInputStream() = throw IOException("Connection reset")
        }
        assertContentEquals(png, Served(hash, broken, Response(png)).read())
        assertTrue(broken.connectTimeout > 0 && broken.readTimeout > 0)
    }

    @Test
    fun `an answer that is no picture is not stored`() = stored { hash, file ->
        assertThrows<IOException> { Served(hash, Response("<html>".repeat(20).toByteArray())).read() }
        assertEquals(false, file.exists())
    }

    @Test
    fun invalidHash() {
        val texture = PlayerTexture("https://textures.minecraft.net/texture/r4639b3bb2b47f0e567e7a1ca094d38dfa57ce80d79b8cf507479d619ae67b7".toURL())
        assertThrows<IllegalArgumentException> { texture.getHash() }
    }
}
