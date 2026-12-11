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

import com.fasterxml.jackson.annotation.JsonIgnore
import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.hex.HexUtil.isHexString
import de.bixilon.kutil.string.StringUtil.fill
import de.bixilon.kutil.url.URLUtil.checkWeb
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.HashTypes
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.div

open class PlayerTexture(
    url: URL,
) {
    @JsonIgnore
    var data: ByteArray? = null
        private set

    val url = if (url.protocol == "http") URL("https://" + url.toString().removePrefix("http://")) else url

    init {
        url.checkWeb()
    }

    @JsonIgnore
    fun getHash(): String {
        when (url.host) {
            "textures.minecraft.net" -> {
                val hash = url.file.split("/").last().fill('0', HashTypes.SHA256.length)
                if (hash.length != HashTypes.SHA256.length || !hash.isHexString) {
                    throw IllegalArgumentException("Invalid hash: $hash")
                }
                return hash
            }

            else -> TODO("Can not get texture identifier: $url")
        }
    }

    /** The texture hash string: the last path segment of the texture url. */
    @get:JsonIgnore
    val hashString: String get() = url.path.substringAfterLast('/')

    @get:JsonIgnore
    val digest: String get() = digest(hashString)

    @Synchronized
    fun read(): ByteArray {
        this.data?.let { return it }
        val file = path(digest).toFile()
        if (file.isFile) return file.readBytes().also { this.data = it }

        val connection = url.openConnection() as HttpURLConnection
        val status = connection.responseCode
        if (status !in 200..299) throw IOException("Can not download player texture ($url): HTTP $status")
        val data = connection.inputStream.use { it.readBytes() }
        try {
            file.parentFile.mkdirs()
            file.writeBytes(data)
        } catch (error: IOException) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not cache player texture ($url): $error" }
        }
        Log.log(LogMessageType.ASSETS, LogLevels.VERBOSE) { "Downloaded player texture ($url)" }
        this.data = data
        return data
    }

    companion object {

        /** SHA-1 over the UTF-16LE code units of [hash], as 40 lowercase hex characters. */
        fun digest(hash: String): String {
            val bytes = ByteArray(hash.length * 2)
            for ((index, char) in hash.withIndex()) {
                bytes[index * 2] = char.code.toByte()
                bytes[index * 2 + 1] = (char.code shr 8).toByte()
            }
            return MessageDigest.getInstance("SHA-1").digest(bytes).toHex()
        }

        fun path(digest: String): Path = AssetsOptions.path / FileAssetsTypes.SKINS / (if (digest.length > 2) digest.substring(0, 2) else "xx") / digest
    }
}
