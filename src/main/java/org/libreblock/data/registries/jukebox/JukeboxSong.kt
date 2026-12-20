/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.registries.jukebox

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.versions.Version
import org.libreblock.util.KUtil.toResourceLocation
import kotlin.math.ceil

/** A jukebox song registry entry; level event 1010 selects one by registry id (sound/music-jukebox rules 18 to 20). */
data class JukeboxSong(
    override val identifier: ResourceLocation,
    val soundEvent: ResourceLocation,
    val description: ChatComponent,
    val lengthSeconds: Float,
    val comparatorOutput: Int,
    private val rawDescription: Any? = null,
    val soundReference: Boolean = false,
) : RegistryItem() {
    val lengthTicks get() = lengthTicks(lengthSeconds)

    fun translatedDescription(translator: Translator): ChatComponent {
        return rawDescription?.let { ChatComponent.ofTree(it, translator, null, false) } ?: description
    }

    fun finished(ticks: Long) = finished(lengthTicks, ticks)

    override fun toString() = identifier.toString()

    /** A song a `minecraft:jukebox_playable` component carries inline instead of naming a registry entry. */
    data class Inline(val lengthSeconds: Float, val comparatorOutput: Int)

    companion object : IdentifierCodec<JukeboxSong> {
        const val END_PADDING = 20

        /** The 23 built-in songs every server has to send. */
        val REQUIRED = listOf(
            "13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal", "strad", "ward", "11", "wait", "pigstep", "otherside",
            "5", "relic", "precipice", "creator", "creator_music_box", "tears", "lava_chicken", "bounce", "flurry",
        ).map { minecraft(it) }

        private val PLAYABLE = minecraft("jukebox_playable")

        /** The song a built-in music disc item binds by default. */
        fun defaultSong(item: ResourceLocation): ResourceLocation? {
            if (item.namespace != Namespaces.MINECRAFT || !item.path.startsWith("music_disc_")) return null
            return minecraft(item.path.removePrefix("music_disc_")).takeIf { it in REQUIRED }
        }

        fun playable(stack: ItemStack) = ItemData.has(stack, PLAYABLE.toString())

        /**
         * The inline song of a `minecraft:jukebox_playable` value, null for a reference. From the network it is an [Codecs.IdOr]
         * without an id holding the wire record (`duration`, `output`); block entity and container NBT keep it as the
         * registry element's map (`length_in_seconds`, `comparator_output`). A map naming an `id` or `song` is a reference.
         */
        fun inline(playable: Any?): Inline? {
            val (map, length, output) = when (playable) {
                is Codecs.IdOr<*> -> if (playable.id >= 0) return null else Triple(playable.value as? Map<*, *> ?: return null, "duration", "output")
                is Map<*, *> -> if ("id" in playable || "song" in playable) return null else Triple(playable, "length_in_seconds", "comparator_output")
                else -> return null
            }
            val seconds = (map[length] as? Number)?.toFloat() ?: return null
            return Inline(seconds, (map[output] as? Number)?.toInt() ?: 0)
        }

        /** The `comparator_output` of the song [stack] names with `minecraft:jukebox_playable`, 0 without one. */
        fun comparatorOutput(stack: ItemStack, registries: Registries): Int {
            val playable = ItemData[stack, "minecraft:jukebox_playable"]
            inline(playable)?.let { return it.comparatorOutput }
            val song = when (playable) {
                is Codecs.IdOr<*> -> if (playable.id >= 0) registries.jukeboxSong.getOrNull(playable.id) else null
                is String -> registries.jukeboxSong[playable.toResourceLocation()]
                null -> if (PLAYABLE in stack.components.removed) null else defaultSong(stack.item.identifier)?.let { registries.jukeboxSong[it] }
                else -> null
            }
            return song?.comparatorOutput ?: 0
        }

        fun lengthTicks(seconds: Float) = ceil(seconds * 20.0f).toInt()

        fun finished(lengthTicks: Int, ticks: Long) = ticks >= (lengthTicks + END_PADDING).toLong()

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): JukeboxSong {
            val sound = data["sound_event"]
            val soundEvent = when (sound) {
                is Map<*, *> -> SoundEvents.identifier(sound["sound_id"] ?: throw IllegalArgumentException("Jukebox song $identifier has no sound event"))
                is String -> SoundEvents.identifier(sound)
                else -> throw IllegalArgumentException("Jukebox song $identifier has no sound event")
            }.toResourceLocation()
            val description = data["description"] ?: throw IllegalArgumentException("Jukebox song $identifier has no description")
            val length = (data["length_in_seconds"] as? Number)?.toFloat() ?: throw IllegalArgumentException("Jukebox song $identifier has no length")
            require(length > 0.0f && length <= Float.MAX_VALUE) { "Invalid length of jukebox song $identifier: $length" }
            val comparator = (data["comparator_output"] as? Number)?.toInt() ?: throw IllegalArgumentException("Jukebox song $identifier has no comparator output")
            require(comparator in 0..15) { "Invalid comparator output of jukebox song $identifier: $comparator" }
            val tree = TextComponentDecoder.decode(description)
            return JukeboxSong(
                identifier = identifier,
                soundEvent = soundEvent,
                description = ChatComponent.ofTree(tree, null, null, false),
                lengthSeconds = length,
                comparatorOutput = comparator,
                rawDescription = tree,
                soundReference = sound !is Map<*, *>,
            )
        }
    }
}

/** Remembers invalid synced entries, so finishing the configuration can fail (sound/music-jukebox rule 19). */
class JukeboxSongRegistry : Registry<JukeboxSong>(codec = JukeboxSong) {
    var error: Throwable? = null
        private set

    override fun clear() {
        super.clear()
        error = null
    }

    override fun updateNbt(data: List<Map<String, Any>>, version: Version, registries: Registries?) {
        try {
            super.updateNbt(data, version, registries)
        } catch (error: Throwable) {
            this.error = error
            throw error
        }
    }

    fun validate(registries: Registries) {
        error?.let { throw IllegalStateException("Invalid jukebox song registry", it) }
        val sounds = registries.soundEvent
        for (song in identifierMap.values) {
            if (song.soundReference && sounds.size > 0 && sounds.getId(song.soundEvent) < 0) throw IllegalStateException("Unknown sound event of jukebox song $song: ${song.soundEvent}")
        }
        for (required in JukeboxSong.REQUIRED) {
            if (this[required] == null) throw IllegalStateException("Missing jukebox song $required")
        }
    }
}
