/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.sound.sounds

import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.FloatUtil.toFloat
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.sound.SoundUtil.sound
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException

data class Sound(
    val soundEvent: ResourceLocation,
    val path: ResourceLocation? = null,
    val volume: Float = 1.0f,
    val pitch: Float = 1.0f,
    val weight: Int = 1,
    val stream: Boolean = false,
    val attenuationDistance: Int = 16,
    val preload: Boolean = false,
    val event: ResourceLocation? = null,
) {
    var data: SoundData? = null
        private set
    var buffer: OpenALBuffer? = null
        private set
    private var missing = false

    @Synchronized
    fun load(assetsManager: AssetsManager) {
        val path = this.path
        if (path == null || data != null || missing) {
            return
        }
        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Loading audio file: $path" }
        try {
            val data = SoundData(assetsManager, this)
            this.data = data
            this.buffer = OpenALBuffer(data)
        } catch (exception: IOException) {
            missing = true
            Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Missing sound: $path: $exception" }
        }
    }

    @Synchronized
    fun unload() {
        data?.unload()
        data = null

        buffer?.unload()
        buffer = null
        missing = false
    }

    protected fun finalize() {
        unload()
    }

    companion object {

        operator fun invoke(soundEvent: ResourceLocation, data: Any): Sound {
            if (data is String) {
                return Sound(
                    soundEvent = soundEvent,
                    path = data.toResourceLocation().sound(),
                )
            }

            check(data is Map<*, *>)

            val name = data["name"].toResourceLocation()
            val event = data["type"]?.toString() == "event"

            return Sound(
                soundEvent = soundEvent,
                path = if (event) null else name.sound(),
                volume = data["volume"]?.toFloat() ?: 1.0f,
                pitch = data["pitch"]?.toFloat() ?: 1.0f,
                weight = (data["weight"]?.toInt() ?: 1).coerceAtLeast(1),
                stream = data["stream"]?.toBoolean() ?: false,
                attenuationDistance = data["attenuation_distance"]?.toInt() ?: 16,
                preload = data["preload"]?.toBoolean() ?: false,
                event = if (event) name else null,
            )
        }
    }
}
