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

package org.libreblock.assets.sounds

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.file.LazyZipAssetsManager
import org.libreblock.assets.resource.ResourcePackDownload
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.builtin.SoundSubtitles
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.http.DownloadUtil
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.file.Path

object DefaultSounds {
    private const val URL = "https://github.com/360900/LibreBlock/releases/download/sounds-1/libreblock-sounds-1.zip"
    private const val SIZE = 48_904_131L
    private const val SHA256 = "8b7ffb0c5c0c2852144272970a8a9aa8c85a00bfd7923ff03383dbb11e9999de"

    private val download = ResourcePackDownload(SIZE, SHA256, FileAssetsTypes.SOUNDS, "the default sounds")

    private val enabled get() = System.getenv("LIBREBLOCK_DEFAULT_SOUNDS") != "off"

    val steps get() = if (enabled) download.steps else 0

    /** The events of the default sounds, once they were loaded. */
    @Volatile
    private var events: Set<String>? = null

    /** Whether the loaded default sounds have no entry for [event]. */
    fun lacks(event: ResourceLocation) = event.namespace == Namespaces.MINECRAFT && events?.let { event.path !in it } == true

    fun pack(progress: AssetsProgress? = null) = open { download.path(progress) { DownloadUtil.open(URI.create(URL).toURL()) } }

    /** The sounds if they were downloaded before. */
    fun stored() = open(download::stored)

    private fun open(path: () -> Path?): AssetsManager? {
        if (!enabled) return null
        return try {
            path()?.let { Pack(it.toFile()) }
        } catch (error: Throwable) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Failed to load the default sounds: $error" }
            null
        }
    }

    /** The pack's sounds.json replaces events without their subtitles; they keep the built-in keys (spec `data/sound-subtitles`, statement 2). */
    internal class Pack(file: File) : LazyZipAssetsManager(file) {
        override fun replace(name: String, stream: () -> InputStream): ByteArray? {
            if (name != SOUNDS) return null
            val file = stream().use { it.readJsonObject(false) }
            events = file.keys.toSet()
            return Jackson.MAPPER.writeValueAsBytes(names(SoundSubtitles.fill(file)))
        }
    }

    /** The pack names its files with their full path; ns:sounds/p.ogg becomes ns:p, the name of that file. */
    internal fun names(file: Map<String, Any?>): Map<String, Any?> = file.mapValues { (_, entry) ->
        val sounds = (entry as? Map<*, *>)?.get("sounds") as? List<*> ?: return@mapValues entry
        entry.unsafeCast<Map<String, Any?>>() + ("sounds" to sounds.map { sound ->
            when {
                sound is String -> name(sound)
                sound is Map<*, *> && sound["type"].let { it == null || it == "file" } && sound["name"] is String -> sound.unsafeCast<Map<String, Any?>>() + ("name" to name(sound["name"] as String))
                else -> sound
            }
        })
    }

    private fun name(name: String): String {
        val path = name.substringAfter(':')
        if (!path.startsWith("sounds/") || !path.endsWith(".ogg")) return name
        return name.removeSuffix(path) + path.removePrefix("sounds/").removeSuffix(".ogg")
    }

    private const val SOUNDS = "assets/minecraft/sounds.json"
}
