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

package org.libreblock.util.http

import de.bixilon.kutil.json.JsonObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection

object DownloadUtil {
    private const val CONNECT_TIMEOUT = 10_000
    private const val READ_TIMEOUT = 30_000

    /** Opens [connection]; a network that stays silent ends the download instead of blocking it forever. */
    fun open(connection: URLConnection, connectTimeout: Int = CONNECT_TIMEOUT, readTimeout: Int = READ_TIMEOUT): InputStream {
        limit(connection, connectTimeout, readTimeout)
        return try {
            connection.inputStream
        } catch (error: IOException) {
            // no stream was handed out to close (a missing release, for example)
            if (connection is HttpURLConnection) connection.disconnect()
            throw error
        }
    }

    fun open(url: URL): InputStream = open(url.openConnection())

    fun limit(connection: URLConnection, connectTimeout: Int = CONNECT_TIMEOUT, readTimeout: Int = READ_TIMEOUT) {
        connection.connectTimeout = connectTimeout
        connection.readTimeout = readTimeout
    }

    fun retry(urls: List<String>, loader: (String) -> JsonObject): Map<String, Any> {
        if (urls.isEmpty()) throw IllegalArgumentException("No urls provided!")

        var first: Throwable? = null
        for (url in urls) {
            try {
                return loader.invoke(url)
            } catch (error: Throwable) {
                first = error
                error.printStackTrace()
            }
        }
        throw first!!
    }
}
