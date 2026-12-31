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
package org.libreblock.protocol.protocol.buffers.play

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.config.DebugOptions
import org.libreblock.data.chat.signature.ChatSignatureProperties
import org.libreblock.data.chat.signature.MessageSignature
import org.libreblock.data.chat.signature.RemoteChatSession
import org.libreblock.data.chat.signature.SignatureCache
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.*
import org.libreblock.data.registries.particle.data.vibration.VibrationSource
import org.libreblock.data.registries.particle.data.vibration.VibrationSources
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.enums.EnumRegistry
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.sound.PlayedSound
import org.libreblock.protocol.protocol.ProtocolDefinition.VELOCITY_NETWORK_DIVIDER
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderOr
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readValue
import org.libreblock.protocol.protocol.buffers.codec.SlotCodec
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.recipes.Ingredient
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.ItemNbt
import org.libreblock.util.nbt.tag.NBTTagTypes
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import java.time.Instant
import java.util.*


class PlayInByteBuffer : InByteBuffer {
    val session: PlaySession
    val versionId: Int

    constructor(data: ArbitraryByteArray, session: PlaySession) : super(data) {
        this.session = session
        versionId = session.version.versionId
    }

    constructor(data: ByteArray, session: PlaySession) : super(data) {
        this.session = session
        versionId = session.version.versionId
    }


    fun readByteArray(): ByteArray {
        return super.readByteArray(readVarInt())
    }

    fun readByteArrayMax(max: Int): ByteArray {
        val length = readVarInt()
        check(length in 0..max) { "Byte array length $length outside 0..$max" }
        return super.readByteArray(length)
    }


    fun readBlockPosition(): BlockPosition {
        // ToDo: protocol id 7
        val raw = readLong()
        val x = (raw shr 38).toInt()
        val y = (raw shl 52 shr 52).toInt()
        val z = (raw shl 26 shr 38).toInt()
        return BlockPosition.unchecked(x, y, z)
    }

    override fun readChatComponent(): ChatComponent {
        val string = readString()
        if (DebugOptions.LOG_RAW_CHAT) {
            Log.log(LogMessageType.CHAT_IN, LogLevels.VERBOSE) { TextComponent(string) }
        }
        return ChatComponent.of(string, session.languageView, null, restricted = true)
    }

    /** A lenient JSON text component of at most 262144 UTF-16 code units (login disconnect). */
    fun readJsonChatComponent(): ChatComponent {
        val length = readVarInt()
        require(length in 0..JSON_TEXT_MAX_LENGTH * 3) { "JSON text component too long: $length bytes" }
        val string = String(readByteArray(length), Charsets.UTF_8)
        require(string.length <= JSON_TEXT_MAX_LENGTH) { "JSON text component too long: ${string.length}" }
        if (DebugOptions.LOG_RAW_CHAT) {
            Log.log(LogMessageType.CHAT_IN, LogLevels.VERBOSE) { TextComponent(string) }
        }
        val tree = TextComponentDecoder.strict { TextComponentDecoder.decode(Jackson.MAPPER_LENIENT.readValue(string, Any::class.java), registries = false) }
        return ChatComponent.ofTree(tree, session.languageView, null, restricted = true)
    }

    fun readNbtChatComponent(maxDepth: Int = NBT_MAX_DEPTH, registryAccess: Boolean = true): ChatComponent {
        return readNbtChatComponent(readNbt(Int.MAX_VALUE, maxDepth, false), registryAccess)
    }

    /** A text component with the 2097152-byte accounted NBT size quota. */
    fun readNbtChatComponentWithQuota(): ChatComponent {
        return readNbtChatComponent(readNbt(NBT_MAX_BYTES, NBT_MAX_DEPTH, accounted = true), true)
    }

    /** A text component with no NBT size quota; only the depth limit applies. */
    fun readNbtChatComponentWithoutQuota(): ChatComponent {
        return readNbtChatComponent(readNbt(Int.MAX_VALUE, NBT_MAX_DEPTH, accounted = false), true)
    }

    /** An unknown id in a hover event fails the packet. Texts of an older server can still hold ids of its release that the translation left alone: those only lose the hover event. */
    fun decodeText(value: Any?, registryAccess: Boolean = true): Any {
        val decode = { TextComponentDecoder.decode(value, registryAccess, session.registries, renamed = true) }
        return if (ViaTranslation.older(session.connection, ViaTranslation.CLIENT)) decode() else TextComponentDecoder.strict(decode)
    }

    private fun readNbtChatComponent(nbt: Any?, registryAccess: Boolean): ChatComponent {
        val normalized = ItemNbt.normalize(nbt)
        if (DebugOptions.LOG_RAW_CHAT) {
            Log.log(LogMessageType.CHAT_IN, LogLevels.VERBOSE) { TextComponent(Jackson.MAPPER.writeValueAsString(normalized)) }
        }
        if (!registryAccess) NbtComponents.validate(normalized, session.registries, registryAccess = false)
        return ChatComponent.ofTree(decodeText(normalized, registryAccess), session.languageView, null, restricted = true)
    }

    fun readParticleData(): ParticleData {
        val id = readVarInt()
        val type = session.registries.particleType[id] ?: throw IllegalArgumentException("Unknown particle type $id")
        return readParticleData(type)
    }

    fun readParticleData(type: ParticleType) = ParticleDataFactories.read(this, type)

    fun readNBT(): Any? {
        return readNBTTag(false, false)
    }

    fun readItemStack() = SlotCodec.read(this)

    fun readEntityDataEntries(): List<EntityDataEntry> {
        val entries = ArrayList<EntityDataEntry>()
        var index = readUnsignedByte()
        while (index != 0xFF) {
            val serializer = readVarInt()
            val type = session.registries.entityDataTypes[serializer] ?: throw IllegalArgumentException("Can not get entity data type (id=$serializer)")
            entries += EntityDataEntry(index, serializer, type.type.read(this))
            index = readUnsignedByte()
        }
        return entries
    }

    fun readEntityData(): Int2ObjectOpenHashMap<Any?> {
        val data: Int2ObjectOpenHashMap<Any?> = Int2ObjectOpenHashMap()
        for (entry in readEntityDataEntries()) data[entry.index] = entry.value
        return data
    }

    fun readIngredient(): Ingredient {
        return Ingredient(readArray { readItemStack() })
    }

    fun readEntityId(): Int {
        return readVarInt()
    }

    fun readEntityIdArray(length: Int = readCount()): IntArray {
        val array = IntArray(length)
        for (i in array.indices) {
            array[i] = readEntityId()
        }
        return array
    }

    fun readPlayerProperties(): PlayerProperties {
        var textures: PlayerTextures? = null
        val count = readVarInt()
        require(count <= 16) { "Too many player properties: $count" }

        for (i in 0 until count) {
            val name = readStringLimit(64)
            val value = readStringLimit(32767)
            val signature = readOptional { readStringLimit(1024) }
            when (name) {
                PlayerProperties.TEXTURE_PROPERTIES -> {
                    textures = runCatching { PlayerTextures.of(value, signature) }.getOrElse { Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Can not unpack profile textures: $it" }; null }
                }
            }
        }
        return PlayerProperties(
            textures = textures,
        )
    }

    fun readInstant(): Instant {
        return Instant.ofEpochMilli(readLong())
    }

    fun readBitSet(): BitSet {
        return BitSet.valueOf(readLongArray())
    }

    fun readBitSet(size: Int): BitSet {
        val bytes = ByteArray(-Math.floorDiv(-size, Byte.SIZE_BITS))
        readByteArray(bytes)
        return BitSet.valueOf(bytes)
    }

    /** `Bit set`: varint byte count, then the bytes. */
    fun readNetworkBitSet(): BitSet {
        val count = readVarInt()
        check(count >= 0) { "Negative bit set byte count: $count" }
        if (count > remaining) throw IllegalArgumentException("Bit set byte count $count above the bytes left $remaining")
        val bytes = ByteArray(count)
        readByteArray(bytes)
        return BitSet.valueOf(bytes)
    }

    /** `Optional varint`: 0 absent, otherwise the value plus one. */
    fun readOptionalVarInt(): Int? {
        val value = readVarInt()
        return if (value == 0) null else value - 1
    }

    fun readStringMax(maxChars: Int): String {
        val string = readString()
        check(string.length <= maxChars) { "String length ${string.length} above $maxChars" }
        return string
    }

    fun <T> readRegistryItem(registry: AbstractRegistry<T>): T {
        return registry[readVarInt()]
    }

    /** Direct value lookup of a registry with a default: an id out of range reads as [default]. */
    fun <T> readRegistryItem(registry: AbstractRegistry<T>, default: T?): T = readValue(registry, default)

    fun <T : RegistryItem> readLegacyRegistryItem(registry: Registry<T>): T? {
        val identifier = readResourceLocation()
        return registry[identifier]
    }

    fun <T : Enum<*>> readEnum(registry: EnumRegistry<T>): T? {
        return registry[readVarInt()]
    }

    fun readSignatureData(): ByteArray {
        return readByteArray(ChatSignatureProperties.SIGNATURE_SIZE)
    }

    /** Packed signature (spec protocol/secure-chat statement 24). */
    fun readPackedSignature(): SignatureCache.PackedSignature {
        val id = readVarInt() - 1
        return SignatureCache.PackedSignature(id, if (id == -1) MessageSignature(readSignatureData()) else null)
    }

    fun readChatSession(): RemoteChatSession {
        return RemoteChatSession(readUUID(), PlayerPublicKey(readInstant(), CryptManager.getPlayerPublicKey(readByteArrayMax(512)), readByteArrayMax(4096)))
    }

    inline fun <reified T : Enum<T>> readEnumSet(enum: ValuesEnum<T>): Set<T> {
        val bitset = readBitSet(enum.VALUES.size)
        if (bitset.isEmpty) {
            return emptySet()
        }
        val set = enum.set()
        readEnumSet(bitset, set, enum.VALUES)
        return set
    }

    fun <T : Enum<T>> readEnumSet(bitset: BitSet, set: MutableSet<T>, values: Array<T>) {
        for (index in 0 until minOf(bitset.length(), values.size)) {
            if (!bitset.get(index)) {
                continue
            }
            set += values[index]
        }
    }

    inline fun <reified T : Enum<T>> readEnumSet(universe: ValuesEnum<T>, values: Array<T>): Set<T> {
        val bitset = readBitSet(values.size)
        if (bitset.isEmpty) {
            return emptySet()
        }
        val set = universe.set()
        readEnumSet(bitset, set, values)
        return set
    }

    fun readChatMessageParameters(parameters: MutableMap<ChatParameter, ChatComponent>) {
        parameters[ChatParameter.SENDER] = readNbtChatComponent()
        readOptional { readNbtChatComponent() }?.let { parameters[ChatParameter.TARGET] = it }
    }

    fun readSoundPitch(): Float {
        return readFloat()
    }

    override fun readVec3d(): Vec3d {
        return super.readVec3d()
    }

    fun readPositionDelta(): Vec3d {
        return Vec3d(readShort() / 4096.0, readShort() / 4096.0, readShort() / 4096.0) // / 128 / 32
    }

    fun readVelocity(): Vec3d {
        return Vec3d(readShort() * (1.0 / VELOCITY_NETWORK_DIVIDER), readShort() * (1.0 / VELOCITY_NETWORK_DIVIDER), readShort() * (1.0 / VELOCITY_NETWORK_DIVIDER))
    }

    fun readVibrationSource(): VibrationSource {
        return VibrationSources.read(this)
    }

    /** `ID or Sound Event` (spec `data/sound-events`, rule 5). */
    fun readSound(): PlayedSound {
        val sounds = session.registries.soundEvent
        return readHolderOr(sounds) { readNamedSound() }.let { it.value ?: PlayedSound(sounds[it.id]) }
    }

    fun readNamedSound(): PlayedSound {
        val name = readResourceLocation()
        val attenuation = readOptional { readFloat() }
        return PlayedSound(name, attenuation)
    }

    fun readLongChunkPosition(): ChunkPosition {
        val long = readLong()
        return ChunkPosition(long.toInt(), (long shr 32).toInt())
    }

    /** An identifier with the metadata namespace and path rules; a leading colon means the minecraft namespace. */
    fun readMetadataIdentifier(): ResourceLocation {
        val text = readStringLimit(32767)
        val namespace: String
        val path: String
        when {
            !text.contains(':') -> {
                namespace = "minecraft"
                path = text
            }

            text.startsWith(':') -> {
                namespace = "minecraft"
                path = text.substring(1)
            }

            else -> {
                val split = text.split(':', limit = 2)
                namespace = split[0]
                path = split[1]
            }
        }
        require(namespace != "..") { "Illegal namespace $namespace" }
        require(namespace.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' || it == '-' }) { "Illegal namespace $namespace" }
        require(path.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' || it == '-' || it == '/' }) { "Illegal path $path" }
        return ResourceLocation(namespace, path)
    }

    /** A text component without a size quota; the root container counts towards the 512 level limit. */
    fun readMetadataChatComponent(): ChatComponent {
        val type = NBTTagTypes[readUnsignedByte()]
        require(type != NBTTagTypes.END) { "Empty text component" }
        return readNbtChatComponent(readNbtTag(type, 1, Int.MAX_VALUE, NBT_MAX_DEPTH, false).first, true)
    }
}

private const val NBT_MAX_DEPTH = 512
private const val NBT_MAX_BYTES = 2097152
private const val JSON_TEXT_MAX_LENGTH = 262144
