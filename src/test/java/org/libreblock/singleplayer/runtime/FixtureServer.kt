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

package org.libreblock.singleplayer.runtime

import com.sun.net.httpserver.HttpServer
import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.libreblock.assets.util.HashTypes
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FixtureServer : AutoCloseable {
    val routes = ConcurrentHashMap<String, () -> Response>()
    val requests = CopyOnWriteArrayList<URI>()
    private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            requests += exchange.requestURI
            try {
                val response = routes[exchange.requestURI.path]?.invoke() ?: Response(404)
                if (response.body == null) {
                    exchange.sendResponseHeaders(response.status, -1)
                } else {
                    exchange.sendResponseHeaders(response.status, response.body.size.toLong())
                    exchange.responseBody.use { it.write(response.body) }
                }
            } finally {
                exchange.close()
            }
        }
        start()
    }
    val base get() = "http://127.0.0.1:${http.address.port}"

    fun requests(path: String) = requests.count { it.path == path }

    fun serve(path: String, body: ByteArray) {
        routes[path] = { Response(200, body) }
    }

    fun fixture(name: String, values: Map<String, String> = emptyMap()): ByteArray {
        var text = FixtureServer::class.java.getResourceAsStream("/singleplayer/runtime/$name")!!.readAllBytes().decodeToString().replace("{{base}}", base)
        for ((key, value) in values) text = text.replace("{{$key}}", value)
        return text.encodeToByteArray()
    }

    override fun close() = http.stop(0)

    class Response(val status: Int, val body: ByteArray? = null)

    companion object {
        fun sha1(data: ByteArray) = HashTypes.SHA1.createDigest().digest(data).toHex()
        fun sha512(data: ByteArray) = HashTypes.SHA512.createDigest().digest(data).toHex()

        fun launcherJar(game: String = "26.4", loader: String = "0.20.1", mainClass: Boolean = true): ByteArray {
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zip.write("Manifest-Version: 1.0\n${if (mainClass) "Main-Class: net.example.Launcher\n" else ""}\n".encodeToByteArray())
                zip.putNextEntry(ZipEntry("install.properties"))
                zip.write("fabric-loader-version=$loader\ngame-version=$game".encodeToByteArray())
            }
            return output.toByteArray()
        }
    }
}
