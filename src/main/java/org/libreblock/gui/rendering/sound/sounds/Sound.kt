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

import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation

/** One element of a sound event: a file or a reference to another event (sound/engine 1.3). */
data class Sound(
    val name: ResourceLocation,
    val event: Boolean = false,
    val volume: Float = 1.0f,
    val pitch: Float = 1.0f,
    val weight: Int = 1,
    val stream: Boolean = false,
    val preload: Boolean = false,
    val attenuationDistance: Int = 16,
    /** The ogg resource of a file element: ns:p is ns:sounds/p.ogg (sound/engine 1.4). */
    val path: ResourceLocation = ResourceLocation(name.namespace, "sounds/${name.path}.ogg"),
) {
    /** The bundled free sound pack names its files with their full path. */
    val legacyPath: Boolean get() = !event && name.path.startsWith("sounds/") && name.path.endsWith(".ogg")

    fun resolve(event: ResourceLocation) = ResolvedSound(event, path, volume, pitch, stream, preload, attenuationDistance)

    companion object {
        private val PATH = Regex("[a-z0-9/._-]*")
        private val NAMESPACE = Regex("[a-z0-9._-]+")

        fun validPath(path: String) = PATH.matches(path)

        fun id(value: Any?): ResourceLocation {
            require(value is String) { "Sound name must be a string: $value" }
            val split = value.split(':', limit = 2)
            val namespace = if (split.size == 2) split[0] else Namespaces.DEFAULT
            val path = split.last()
            require(NAMESPACE.matches(namespace) && PATH.matches(path)) { "Invalid sound id: $value" }
            return ResourceLocation(namespace, path)
        }

        /** Parses and validates an element; throws for anything that rejects the whole file. */
        fun parse(data: Any?): Sound {
            if (data is String) return Sound(id(data))
            require(data is Map<*, *>) { "Sound element must be a string or an object: $data" }
            val type = data["type"] ?: "file"
            require(type == "file" || type == "event") { "Invalid sound type: $type" }
            fun number(key: String, default: Number): Number {
                val value = data[key] ?: return default
                require(value is Number) { "$key must be a number: $value" }
                return value
            }

            fun int(key: String, default: Int): Int {
                val value = number(key, default)
                if (value is Int || value is Short || value is Byte) return value.toInt()
                val double = value.toDouble()
                require(value !is Long || value in Int.MIN_VALUE..Int.MAX_VALUE) { "$key must be an integer: $value" }
                require(double % 1.0 == 0.0 && double >= Int.MIN_VALUE && double <= Int.MAX_VALUE) { "$key must be an integer: $value" }
                return value.toInt()
            }

            fun bool(key: String): Boolean {
                val value = data[key] ?: return false
                require(value is Boolean) { "$key must be a Boolean: $value" }
                return value
            }

            val volume = number("volume", 1.0f).toFloat()
            val pitch = number("pitch", 1.0f).toFloat()
            val weight = int("weight", 1)
            require(volume > 0.0f) { "Invalid volume: $volume" }
            require(pitch > 0.0f) { "Invalid pitch: $pitch" }
            require(weight > 0) { "Invalid weight: $weight" }
            return Sound(
                name = id(data["name"]),
                event = type == "event",
                volume = volume,
                pitch = pitch,
                weight = weight,
                stream = bool("stream"),
                preload = bool("preload"),
                attenuationDistance = int("attenuation_distance", 16),
            )
        }
    }
}

/** The file variant chosen for one start attempt (sound/engine 1.5 and 2.1). */
data class ResolvedSound(
    val event: ResourceLocation,
    val path: ResourceLocation,
    val volume: Float = 1.0f,
    val pitch: Float = 1.0f,
    val stream: Boolean = false,
    val preload: Boolean = false,
    val attenuationDistance: Int = 16,
)
