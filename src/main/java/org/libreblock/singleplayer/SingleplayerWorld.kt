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

package org.libreblock.singleplayer

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.core.JsonGenerator
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.SerializerProvider
import com.fasterxml.jackson.databind.annotation.JsonDeserialize
import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.deser.std.StdDeserializer
import com.fasterxml.jackson.databind.ser.std.StdSerializer
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.singleplayer.creation.CreationFiles
import org.libreblock.singleplayer.creation.WorldCreation
import org.libreblock.util.json.Jackson
import org.libreblock.util.nbt.Snbt
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

data class SingleplayerWorld(
    val id: UUID = UUID.randomUUID(),
    var name: String = "New World",
    var created: Instant = Clock.System.now(),
    var lastPlayed: Instant? = null,
    var seed: String = "",
    var gameMode: String = "Survival",
    var difficulty: String = "Normal",
    var hardcore: Boolean = false,
    var allowCommands: Boolean = false,
    var viewDistance: Int = 8,
    var simulationDistance: Int = 8,
    var serverVersion: String = "",
    var clientProtocol: Int = VersionLoader.PROTOCOL,
    var iconPath: String? = null,
    var lastExit: ExitRecord? = null,
    var directory: String? = null,
    var creation: CreationSettings? = null,
    val directSave: Boolean = false,
) {
    /** Legacy worlds without a saved directory keep their UUID folder. */
    @get:JsonIgnore
    val directoryName get() = directory ?: id.toString()

    init {
        // deleting a world must never reach the folder of all of them, or one outside
        require(directory.let { it == null || isFolderName(it) }) { "Not the name of a world folder" }
    }

    companion object {
        /** Whether [name] can be one folder directly in the folder of the worlds, also one that the encoding of this start can not name. */
        fun isFolderName(name: String, windows: Boolean = PlatformInfo.OS == OSTypes.WINDOWS): Boolean {
            if (name.isEmpty() || name == "." || name == ".." || '/' in name || '\u0000' in name) return false
            return !windows || '\\' !in name && ':' !in name && name.trimEnd('.', ' ').isNotEmpty() // Windows drops these at the end
        }
    }
}

/**
 * The settings of spec ui/world-create statements 80 to 82 that the server takes only at first start (`server.properties`) or right after it
 * (game rules, bonus chest); cleared once applied. [gameRules] holds the rules differing from their default by id, kept until the server confirmed each.
 * [features] are the enabled features, folder packs' included (empty in older profiles). [dimensions] keep their tag types in the profile.
 */
data class CreationSettings(
    val levelType: String = "minecraft:normal",
    val generatorSettings: String = "",
    val generateStructures: Boolean = true,
    val bonusChest: Boolean = false,
    val enabledPacks: List<String> = listOf("vanilla"),
    val disabledPacks: List<String> = emptyList(),
    val gameRules: Map<String, Any> = emptyMap(),
    @param:JsonDeserialize(using = TagDimensions.Reader::class)
    @get:JsonSerialize(using = TagDimensions.Writer::class)
    val dimensions: Map<String, Map<*, *>> = emptyMap(),
    val features: List<String> = emptyList(),
) {
    /**
     * Whether the server needs the level files written before its first start: its properties express presets, and flat only with a plain
     * overworld next to the default nether and end (spec protocol/server-management).
     */
    fun writesLevel() = WorldCreation.OVERWORLD in dimensions && (levelType != WorldCreation.FLAT.toString() || !CreationFiles.flatDefault(dimensions))
}

/** Dimension definitions in the profile: SNBT text per dimension, so byte, short, long, float and array tags survive a reload; objects of older profiles read as they are. */
object TagDimensions {

    class Writer : StdSerializer<Map<String, Map<*, *>>>(Map::class.java, false) {
        override fun serialize(value: Map<String, Map<*, *>>, generator: JsonGenerator, provider: SerializerProvider) {
            generator.writeStartObject()
            for ((key, dimension) in value) generator.writeStringField(key, Snbt.write(CreationFiles.tags(dimension)))
            generator.writeEndObject()
        }
    }

    class Reader : StdDeserializer<Map<String, Map<*, *>>>(Map::class.java) {
        override fun deserialize(parser: JsonParser, context: DeserializationContext): Map<String, Map<*, *>> {
            val root = parser.codec.readTree<JsonNode>(parser)
            val result = LinkedHashMap<String, Map<*, *>>()
            for ((key, node) in root.properties()) {
                result[key] = when {
                    node.isTextual -> Snbt.read(node.asText()) as? Map<*, *>
                    node.isObject -> Jackson.MAPPER.treeToValue(node, Map::class.java)
                    else -> null
                } ?: continue
            }
            return result
        }
    }
}

data class ExitRecord(
    val code: Int? = null,
    val expected: Boolean = false,
    val time: Instant = Clock.System.now(),
    val log: String? = null,
)
