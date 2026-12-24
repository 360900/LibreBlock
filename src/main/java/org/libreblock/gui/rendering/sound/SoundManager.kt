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

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import org.libreblock.gui.rendering.sound.sounds.Sound
import org.libreblock.gui.rendering.sound.sounds.SoundType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

/** The merged sounds.json definitions (sound/engine section 1). */
class SoundManager {
    val sounds: MutableMap<ResourceLocation, SoundType> = mutableMapOf()

    operator fun get(sound: ResourceLocation) = sounds[sound]

    fun select(sound: ResourceLocation, random: Random): ResolvedSound? = sounds[sound]?.select(random, sounds::get)

    fun subtitle(sound: ResourceLocation) = sounds[sound]?.subtitle

    /** Rebuilds the definitions from [assets]; the previous ones stay if that throws. */
    fun load(assets: AssetsManager) {
        val previous = sounds.toMap()
        try {
            rebuild(assets)
        } catch (error: Throwable) {
            sounds.clear()
            sounds += previous
            throw error
        }
    }

    private fun rebuild(assets: AssetsManager) {
        sounds.clear()
        val namespaces = TreeSet(assets.namespaces).apply { add(Namespaces.DEFAULT) }
        for (namespace in namespaces) {
            val files = assets.getAllOrNull(ResourceLocation(namespace, "sounds.json")) ?: continue
            for (file in files.asReversed()) {
                try {
                    add(namespace, file.readJsonObject(), assets::contains)
                } catch (error: Exception) {
                    Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Invalid $namespace:sounds.json: $error" }
                }
            }
        }
    }

    /** Merges one sounds.json file; throws without changing anything if the file does not validate (sound/engine 1.1 to 1.4). */
    fun add(namespace: String, file: Map<String, Any?>, exists: (ResourceLocation) -> Boolean) {
        val entries = file.map { (key, value) ->
            require(value is Map<*, *>) { "Sound event $key must be an object" }
            val replace = value["replace"] ?: false
            require(replace is Boolean) { "replace must be a Boolean" }
            val subtitle = value["subtitle"]
            require(subtitle == null || subtitle is String) { "subtitle must be a string" }
            val elements = value["sounds"] ?: emptyList<Any>()
            require(elements is List<*>) { "sounds must be an array" }
            Entry(key, replace, subtitle as String?, elements.map { Sound.parse(it) })
        }
        val missing = ArrayList<String>()
        for (entry in entries) {
            if (!Sound.validPath(entry.key)) {
                Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Invalid sound event $namespace:${entry.key}" }
                break
            }
            val identifier = ResourceLocation(namespace, entry.key)
            var type = sounds[identifier]
            if (type == null || entry.replace) {
                type = SoundType(identifier, entry.subtitle)
                sounds[identifier] = type
            }
            for (sound in entry.sounds) {
                if (sound.event || exists(sound.path)) {
                    type.sounds += sound
                } else {
                    missing += "${sound.path} in $identifier"
                }
            }
        }
        if (missing.isEmpty()) return
        Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Missing ${missing.size} sound files of $namespace:sounds.json" }
        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Missing sound files: ${missing.joinToString()}" }
    }

    /** Files to decode ahead of use; walks every event reference and fails on reference cycles (sound/engine 1.6). */
    fun preload(): Set<ResourceLocation> {
        val paths: MutableSet<ResourceLocation> = mutableSetOf()
        fun walk(type: SoundType, path: MutableSet<ResourceLocation>) {
            check(path.add(type.identifier)) { "Sound event reference cycle: $path" }
            for (sound in type.sounds) {
                if (!sound.event) {
                    if (sound.preload) paths += sound.path
                    continue
                }
                walk(sounds[sound.name] ?: continue, path)
            }
            path.remove(type.identifier)
        }
        for (type in sounds.values) walk(type, LinkedHashSet())
        return paths
    }

    private class Entry(val key: String, val replace: Boolean, val subtitle: String?, val sounds: List<Sound>)
}
