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

package org.libreblock.gui.rendering.sound

import de.bixilon.kutil.json.JsonUtil.asJsonList
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.sound.sounds.Sound
import org.libreblock.gui.rendering.sound.sounds.SoundType
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class SoundManager(
    private val environment: RenderEnvironment,
) {
    private val random = Random()
    private val sounds: MutableMap<ResourceLocation, SoundType> = mutableMapOf()


    fun load() {
        val indexes = environment.assets.getAllOrNull(SOUNDS_INDEX_FILE)?.map { it.readJsonObject() }
        if (indexes == null) {
            Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not find $SOUNDS_INDEX_FILE. Can not load audio files!" }
            return
        }

        val merged = merge(indexes)

        for ((name, data) in merged) {
            val identifier = name.toResourceLocation()
            sounds[identifier] = SoundType(identifier, data)
        }
    }

    @Synchronized
    fun unload() {
        for (soundType in sounds.values) {
            for (sound in soundType.sounds) {
                sound.unload()
            }
        }
    }

    @Synchronized
    fun preload() {
        for (soundType in sounds.values) {
            for (sound in soundType.sounds) {
                if (!sound.preload || sound.stream) {
                    continue
                }
                sound.load(environment.assets)
            }
        }
    }

    operator fun get(sound: ResourceLocation, seed: Long? = null): Sound? {
        val random = if (seed != null) Random(seed) else this.random
        return SoundType.resolve(sound, sounds::get, random)
    }

    fun subtitle(sound: ResourceLocation) = sounds[sound]?.subtitle

    companion object {
        private val SOUNDS_INDEX_FILE = minecraft("sounds.json")

        internal fun merge(indexes: List<Map<String, Any>>): Map<String, Map<String, Any>> {
            val merged = mutableMapOf<String, MutableMap<String, Any>>()
            for (index in indexes.asReversed()) {
                for ((name, data) in index) {
                    val event = data.asJsonObject().toMutableMap()
                    val previous = merged[name]
                    when {
                        previous == null -> merged[name] = event
                        event["replace"] == true -> merged[name] = event
                        else -> {
                            val sounds = previous["sounds"]?.asJsonList().orEmpty() + event["sounds"]?.asJsonList().orEmpty()
                            previous.putAll(event)
                            previous["sounds"] = sounds
                        }
                    }
                }
            }
            return merged
        }
    }
}
