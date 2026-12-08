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
import de.bixilon.kutil.json.JsonUtil.toMutableJsonObject
import org.libreblock.config.DebugOptions
import org.libreblock.data.chat.signature.ChatSignatureProperties
import org.libreblock.data.chat.signature.MessageHeader
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.*
import org.libreblock.data.registries.particle.data.vibration.VibrationSource
import org.libreblock.data.registries.particle.data.vibration.VibrationSources
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.enums.EnumRegistry
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.sound.PlayedSound
import org.libreblock.protocol.protocol.ProtocolDefinition.VELOCITY_NETWORK_DIVIDER
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.recipes.Ingredient
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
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


    fun readBlockPosition(): BlockPosition {
        // ToDo: protocol id 7
        val raw = readLong()
        val x = (raw shr 38).toInt()
        val y = (raw shl 52 shr 52).toInt()
        val z = (raw shl 26 shr 38).toInt()
        return BlockPosition(x, y, z)
    }

    override fun readChatComponent(): ChatComponent {
        val string = readString()
        if (DebugOptions.LOG_RAW_CHAT) {
            Log.log(LogMessageType.CHAT_IN, LogLevels.VERBOSE) { TextComponent(string) }
        }
        return ChatComponent.of(string, session.language, null, restricted = true)
    }

    fun readNbtChatComponent(): ChatComponent {
        val nbt = readNBT()
        if (DebugOptions.LOG_RAW_CHAT) {
            Log.log(LogMessageType.CHAT_IN, LogLevels.VERBOSE) { TextComponent(Jackson.MAPPER.writeValueAsString(nbt)) }
        }
        return ChatComponent.of(nbt, session.language, null, restricted = true)
    }

    fun readParticleData(): ParticleData {
        val type = session.registries.particleType[readVarInt()]
        return readParticleData(type)
    }

    @Deprecated("Should be made with factories")
    fun readParticleData(type: ParticleType): ParticleData {
        type.factory?.read(session, this, type)?.let { return it }

        // TODO: Implement those particles
        return when (type.identifier.toString()) {
            "minecraft:falling_dust", "minecraft:block_marker" -> BlockParticleData.read(this, type)
            "minecraft:item" -> ItemParticleData.read(this, type)
            "minecraft:shriek" -> ShriekParticleData.read(this, type)
            "minecraft:sculk_charge" -> SculkChargeParticleData.read(this, type)
            "minecraft:vibration" -> VibrationParticleData.read(this, type)
            else -> ParticleData(type)
        }
    }

    fun readNBT(): Any? {
        return readNBTTag(false, false)
    }

    fun readItemStack(): ItemStack? {
        return readOptional {
            val item = readRegistryItemOrNull(session.registries.item)
            val count = readUnsignedByte()
            val nbt = readNBT()?.toMutableJsonObject()

            if (item == null) return null

            ItemStackUtil.of(item, count, session, nbt ?: mutableMapOf())
        }
    }

    fun readEntityData(): Int2ObjectOpenHashMap<Any?> {
        val data: Int2ObjectOpenHashMap<Any?> = Int2ObjectOpenHashMap()
        var index = readUnsignedByte()
        while (index != 0xFF) {
            val id = readVarInt()
            val type = session.registries.entityDataTypes[id] ?: throw IllegalArgumentException("Can not get entity data type (id=$id)")
            data[index] = type.type.read(this)
            index = readUnsignedByte()
        }
        return data
    }

    fun readIngredient(): Ingredient {
        return Ingredient(readArray { readItemStack() })
    }

    fun readEntityId(): Int {
        return readVarInt()
    }

    fun readEntityIdArray(length: Int = readVarInt()): IntArray {
        val array = IntArray(length)
        for (i in array.indices) {
            array[i] = readEntityId()
        }
        return array
    }

    fun readPlayerProperties(): PlayerProperties {
        var textures: PlayerTextures? = null

        for (i in 0 until readVarInt()) {
            val name = readString()
            val value = readString()
            val signature = readOptional { readString() }
            when (name) {
                PlayerProperties.TEXTURE_PROPERTIES -> {
                    check(textures == null) { "Textures duplicated" }
                    if (signature == null) {
                        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Server tried to send unsigned texture data, ignoring." }
                        continue
                    }
                    textures = PlayerTextures.of(value, signature)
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

    fun <T> readRegistryItem(registry: AbstractRegistry<T>): T {
        return registry[readVarInt()]
    }

    fun <T> readRegistryItemOrNull(registry: AbstractRegistry<T>): T? {
        return registry.getOrNull(readVarInt())
    }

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

    fun readPlayerPublicKey(): PlayerPublicKey? {
        readUUID()
        return PlayerPublicKey(readInstant(), CryptManager.getPlayerPublicKey(readByteArray()), readByteArray())
    }

    fun readMessageHeader(): MessageHeader {
        return MessageHeader(readOptional { readByteArray() }, readUUID())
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

    fun readLegacyBitSet(bytes: Int): BitSet {
        val array = ByteArray(bytes)
        for (index in (array.size - 1) downTo 0) { // java BitSet.valueOf is little endian
            array[index] = readByte()
        }
        return BitSet.valueOf(array)
    }

    fun readSound(): PlayedSound {
        val id = readVarInt()
        if (id != 0) {
            return PlayedSound(session.registries.soundEvent[id - 1])
        }
        return readNamedSound()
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
}
