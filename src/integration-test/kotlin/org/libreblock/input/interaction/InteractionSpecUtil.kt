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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.direction.Directions
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.AttributeType
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.SpectatorActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.AttackC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemPickC2SP
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testGamemode
import org.libreblock.util.KUtil.startInit
import java.util.*

/** Common setup of the combat/interaction test vectors: survival player at (0.5, 64, 0.5) on ground, no blocks. */
object InteractionSpecUtil {
    private val AABB_FIELD = EntityPhysics::class.java.getDeclaredField("aabb").apply { isAccessible = true }
    private val INTERACTION = setOf(
        PlayerActionC2SP::class, PunchC2SP::class, BlockInteractC2SP::class, UseItemC2SP::class, AttackC2SP::class, EntityInteractPositionC2SP::class,
        HotbarSlotC2SP::class, ItemPickC2SP::class, PickItemFromEntityC2SP::class, SpectatorActionC2SP::class,
    )

    fun create(pitch: Float = 0.0f, yaw: Float = 0.0f, floor: Boolean = false): LocalPlayerEntity {
        val session = createSession(1)
        session.world.loaded = true
        val player = createPlayer(session)
        if (floor) for (x in -8..8) for (z in -8..8) session.world[BlockPosition(x, 63, z)] = stone(session)
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.physics.forceSetRotation(EntityRotation(yaw, pitch))
        player.physics.onGround = true
        if (floor) repeat(2) { player.clientTick() }
        return player
    }

    /** The registry item, or an item with that id when the test registries (an older version) lack it. */
    fun item(session: PlaySession, name: String): Item = session.registries.item[minecraft(name)] ?: object : Item(minecraft(name)) {}

    fun stone(session: PlaySession) = state(session, "stone")
    fun state(session: PlaySession, name: String): BlockState = session.registries.block[minecraft(name)]!!.states.default

    fun LocalPlayerEntity.hold(name: String?, slot: EquipmentSlots = EquipmentSlots.MAIN_HAND): ItemStack? {
        val stack = name?.let { ItemStack(item(session, it)) }
        items.inventory[slot] = stack
        return stack
    }

    fun LocalPlayerEntity.modify(type: AttributeType, amount: Double, operation: AttributeOperations = AttributeOperations.ADD) {
        attributes.add(type, AttributeModifier(null, ResourceLocation("libreblock", "test/${UUID.randomUUID()}"), amount, operation))
    }

    fun LocalPlayerEntity.creative() {
        testGamemode(Gamemodes.CREATIVE)
        modify(MinecraftAttributes.BLOCK_INTERACTION_RANGE, 0.5)
        modify(MinecraftAttributes.ENTITY_INTERACTION_RANGE, 2.0)
    }

    fun PlaySession.tags(vararg tags: Pair<String, Set<String>>) {
        val list = tags.associate { (tag, blocks) -> minecraft(tag) to Tag(blocks.map { registries.block[minecraft(it)]!! }.toSet()) }
        this.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(list)).unsafeCast())
    }

    fun PlaySession.entity(box: AABB, position: Vec3d = box.center, id: Int = 10): Entity {
        val entity = spawn(Pig, position, id)
        AABB_FIELD.set(entity.physics, box)
        return entity
    }

    /** An entity of [factory] at [position] with the bounding box of its type, added like a spawn packet does. */
    fun <T : Entity> PlaySession.spawn(factory: EntityFactory<T>, position: Vec3d, id: Int = 10): T {
        val entity = factory.build(this, registries.entityType[factory]!!, EntityData(this, Int2ObjectOpenHashMap()), position, EntityRotation.EMPTY)!!
        entity.startInit()
        world.entities.add(id, UUID.randomUUID(), entity)
        return entity
    }

    /** All interaction packets sent since the last call, movement packets dropped. */
    fun PlaySession.packets(): List<C2SPacket> {
        val network = connection as TestNetwork
        val packets = ArrayList<C2SPacket>()
        while (true) packets += network.take() ?: break
        return packets.filter { it::class in INTERACTION }
    }

    /** One client tick: key processing, then the player tick. */
    fun LocalPlayerEntity.clientTick(): List<C2SPacket> {
        session.camera.interactions.tick()
        forceTick()
        return session.packets()
    }

    fun LocalPlayerEntity.press(key: InteractionManager.Keys) {
        val interactions = session.camera.interactions
        when (key) {
            InteractionManager.Keys.ATTACK -> interactions.attackDown = true
            InteractionManager.Keys.USE -> interactions.useDown = true
            else -> Unit
        }
        interactions.press(key)
    }

    fun PlaySession.body(packet: PlayC2SPacket): ByteArray {
        val buffer = PlayOutByteBuffer(this)
        packet.write(buffer)
        return buffer.toArray()
    }

    /** The encoded packet: id and body. */
    fun PlaySession.encode(packet: PlayC2SPacket): ByteArray {
        val type = DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]!!
        val id = Versions["26.4"]!!.c2s[ProtocolStates.PLAY, type]
        return OutByteBuffer().apply { writeVarInt(id) }.toArray() + body(packet)
    }

    fun action(packet: Any?) = (packet as PlayerActionC2SP).let { listOf(it.action, it.position, it.direction, it.sequence) }
    fun action(action: PlayerActionC2SP.Actions, position: BlockPosition, direction: Directions, sequence: Int) = listOf(action, position, direction, sequence)

    fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
