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

package org.libreblock.assets.resource

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLConnection
import java.nio.file.Path

object DefaultResourcePack {
    internal const val URL = "https://github.com/360900/LibreBlock/releases/download/pack-1/libreblock-pack-1.zip"
    internal const val SIZE = 13_545_781L
    internal const val SHA512 = "9a05e6cf74e40b3c6eefb69e3c5fd698b70ec48b7c99df9990655b231f93a4d7fdc975110bf075f114d123a057f527e9b4e969e12de3401447691bb9d39ff394"

    private val download = ResourcePackDownload(SIZE, SHA512, name = "the default resource pack")

    fun path(): Path? {
        if (System.getenv("LIBREBLOCK_DEFAULT_PACK") == "off") return null
        return download.path { open(URI.create(URL).toURL().openConnection()) }
    }

    internal fun open(connection: URLConnection, connectTimeoutMillis: Int = 5_000, readTimeoutMillis: Int = 30_000): InputStream {
        connection.connectTimeout = connectTimeoutMillis
        connection.readTimeout = readTimeoutMillis
        return try {
            connection.inputStream
        } catch (error: IOException) {
            // No stream was handed to the downloader to close (e.g. a missing release).
            if (connection is HttpURLConnection) connection.disconnect()
            throw error
        }
    }
}
