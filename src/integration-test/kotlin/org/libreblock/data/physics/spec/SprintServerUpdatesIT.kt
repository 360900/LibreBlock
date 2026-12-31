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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.effects.attributes.integrated.IntegratedAttributeModifiers
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.camera.CameraTicker
import org.libreblock.gui.rendering.camera.fov.FieldOfView
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP.EntityActions
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.s2c.play.entity.EntityAttributesS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityDataS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Sprinting of the local player against server flag and attribute updates, other/gaps-12 Part 1. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class SprintServerUpdatesIT {
    private val forward = PlayerMovementInput(forward = true)
    private val held = PlayerMovementInput(forward = true, sprint = true)

    private class Modifier(val id: String, val amount: Double, val operation: Int = 2)

    private fun PlaySession.setup() {
        registries.entityDataTypes.initialize(listOf("BYTE"))
        ATTRIBUTES.forEachIndexed { id, name -> registries.attribute.addItem(minecraft(name), id) }
    }

    /** One `minecraft:set_entity_data` packet with entry 0, the flag byte. */
    private fun PlaySession.flags(flags: Int, id: Int = player.id) {
        val body = PlayOutByteBuffer(this).apply { writeVarInt(id); writeByte(0); writeVarInt(0); writeByte(flags); writeByte(0xFF) }.toArray()
        EntityDataS2CP(PlayInByteBuffer(body, this)).handle(this)
    }

    /** One `minecraft:update_attributes` packet. */
    private fun PlaySession.attributes(vararg attributes: Triple<String, Double, List<Modifier>>, id: Int = player.id) {
        val body = PlayOutByteBuffer(this).apply {
            writeVarInt(id)
            writeVarInt(attributes.size)
            for ((name, base, modifiers) in attributes) {
                writeVarInt(ATTRIBUTES.indexOf(name))
                writeDouble(base)
                writeVarInt(modifiers.size)
                for (modifier in modifiers) {
                    writeResourceLocation(minecraft(modifier.id))
                    writeDouble(modifier.amount)
                    writeVarInt(modifier.operation)
                }
            }
        }.toArray()
        EntityAttributesS2CP(PlayInByteBuffer(body, this)).handle(this)
    }

    private fun PlaySession.speed(vararg modifiers: Modifier) = attributes(Triple("movement_speed", 0.1, modifiers.toList()))

    /** One client tick; the sprint commands sent in it. */
    private fun LocalPlayerEntity.step(): List<EntityActions> {
        tick(1)
        return session.packets().filterIsInstance<EntityActionC2SP>().map { it.action }.filter { it == EntityActions.START_SPRINTING || it == EntityActions.STOP_SPRINTING }
    }

    private fun walking(input: PlayerMovementInput = forward): LocalPlayerEntity {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = input)
        player.session.setup()
        player.id = 0
        player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.1
        player.step()
        return player
    }

    /** Sprinting by the held sprint key, forward held, food 20, flag and modifier on, last-sent on. */
    private fun keySprint(): LocalPlayerEntity = walking(held).also { assertSprinting(it, 0.1300000011920929, sent = true) }

    /** Sprinting started by a forward double tap, sprint key up, forward held, last-sent on. */
    private fun tapSprint(): LocalPlayerEntity {
        val player = walking(PlayerMovementInput())
        for (input in listOf(forward, PlayerMovementInput(), forward)) {
            player.input = input
            player.step()
        }
        assertSprinting(player, 0.1300000011920929, sent = true)
        return player
    }

    private val LocalPlayerEntity.speed get() = attributes[MinecraftAttributes.MOVEMENT_SPEED]

    private fun assertSprinting(player: LocalPlayerEntity, speed: Double, sprinting: Boolean = true, sent: Boolean? = null) {
        assertEquals(player.isSprinting, sprinting, "flag")
        assertEquals(player.speed, speed, "movement speed")
        if (sent != null) assertEquals(player.physics().sender.sprinting, sent, "last sent")
    }

    private fun fov(player: LocalPlayerEntity) = FieldOfView.playerModifier(false, player.abilities.walkingSpeed, player.speed.toFloat(), null, false, 1.0f)

    fun `server clear and modifier removal, then the held key restarts without a command`() {
        val player = keySprint()
        player.session.flags(0x00)
        player.session.speed()
        assertSprinting(player, 0.1, sprinting = false, sent = true)
        assertEquals(player.step(), emptyList<EntityActions>())
        assertSprinting(player, 0.1300000011920929, sent = true)
        assertEquals(player.physics().airSpeed, 0.025999999f)
    }

    fun `a later flag byte clears the restarted sprint again`() {
        val player = keySprint()
        player.session.flags(0x00)
        player.session.speed()
        player.step()
        player.session.flags(0x01)
        assertFalse(player.isSprinting)
        assertTrue(player.isOnFire)
        assertEquals(player.step(), emptyList<EntityActions>())
        assertSprinting(player, 0.1300000011920929, sent = true)
    }

    fun `double tap sprint stops with a command and needs a new tap`() {
        val player = tapSprint()
        player.session.flags(0x00)
        player.session.speed()
        assertEquals(player.step(), listOf(EntityActions.STOP_SPRINTING))
        assertSprinting(player, 0.1, sprinting = false, sent = false)
        repeat(40) {
            assertEquals(player.step(), emptyList<EntityActions>())
            assertFalse(player.isSprinting)
        }
        for (input in listOf(PlayerMovementInput(), forward, PlayerMovementInput())) {
            player.input = input
            assertEquals(player.step(), emptyList<EntityActions>())
        }
        player.input = forward
        assertEquals(player.step(), listOf(EntityActions.START_SPRINTING))
        assertSprinting(player, 0.1300000011920929, sent = true)
    }

    fun `an item use that forbids starting blocks the restart until it ends`() {
        val player = keySprint()
        val bread = ItemStack(player.session.registries.item[minecraft("bread")]!!)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = bread
        player.using = ItemUsing(Hands.MAIN, bread, 32)
        player.session.camera.interactions.useDown = true
        assertEquals(player.step(), emptyList<EntityActions>())
        assertNotNull(player.using)
        assertTrue(player.isSprinting)
        player.session.flags(0x00)
        assertEquals(player.step(), listOf(EntityActions.STOP_SPRINTING))
        assertFalse(player.isSprinting)
        player.session.camera.interactions.useDown = false
        player.using = null
        assertEquals(player.step(), listOf(EntityActions.START_SPRINTING))
        assertTrue(player.isSprinting)
    }

    fun `flag cleared alone keeps the modifier`() {
        val player = tapSprint()
        player.session.flags(0x00)
        assertSprinting(player, 0.1300000011920929, sprinting = false)
        assertEquals(player.physics().movementSpeed, 0.1300000011920929.toFloat())
        assertEquals(fov(player), 1.15f, 1.0E-6f)
        player.step()
        assertEquals(player.physics().airSpeed, 0.02f)
        assertSprinting(player, 0.1300000011920929, sprinting = false, sent = false)
    }

    fun `modifier removed alone keeps the flag`() {
        val player = keySprint()
        player.session.speed()
        assertSprinting(player, 0.1)
        assertEquals(fov(player), 1.0f)
        player.step()
        assertSprinting(player, 0.1, sent = true)
        assertEquals(player.physics().airSpeed, 0.025999999f)
        assertEquals(player.physics().movementSpeed, 0.1f)
    }

    fun `modifier removed alone keeps the sprint jump boost`() {
        val sprinting = keySprint()
        sprinting.session.speed()
        val walking = walking()
        for (player in listOf(sprinting, walking)) {
            player.input = player.input.copy(jump = true)
            player.physics().velocity.put(Vec3d.EMPTY)
            player.step()
            assertEquals(player.speed, 0.1)
        }
        assertTrue(sprinting.isSprinting)
        assertTrue(sprinting.physics().velocity.z - walking.physics().velocity.z > 0.1, "${sprinting.physics().velocity} ${walking.physics().velocity}")
    }

    fun `server set flag while walking sends the start`() {
        val player = walking()
        player.session.flags(0x08)
        assertSprinting(player, 0.1, sent = false)
        assertEquals(player.step(), listOf(EntityActions.START_SPRINTING))
        assertSprinting(player, 0.1, sent = true)
    }

    fun `server set flag while standing stops without a command`() {
        val player = walking(PlayerMovementInput())
        player.session.flags(0x08)
        assertTrue(player.isSprinting)
        assertEquals(player.step(), emptyList<EntityActions>())
        assertSprinting(player, 0.1, sprinting = false, sent = false)
    }

    fun `server listed modifier while not sprinting`() {
        val player = walking(PlayerMovementInput())
        player.session.speed(Modifier("sprinting", 0.30000001192092896))
        assertSprinting(player, 0.1300000011920929, sprinting = false)
        player.session.speed()
        assertEquals(player.speed, 0.1)
        player.session.speed(Modifier("sprinting", 0.3))
        assertEquals(player.speed, 0.13)
        player.input = held
        player.step()
        assertSprinting(player, 0.1300000011920929)
    }

    fun `a stop without a local start removes the server modifier`() {
        val player = walking(PlayerMovementInput())
        player.session.speed(Modifier("sprinting", 0.30000001192092896))
        player.session.flags(0x08)
        assertEquals(player.step(), emptyList<EntityActions>())
        assertSprinting(player, 0.1, sprinting = false, sent = false)
    }

    fun `modifier product`() {
        val player = walking(PlayerMovementInput())
        player.session.speed(Modifier("sprinting", 0.30000001192092896))
        assertEquals(player.speed, 0.1300000011920929)
        player.session.speed(Modifier("sprinting", 0.30000001192092896), Modifier("effect.speed", 0.20000000298023224))
        assertEquals(player.speed, 0.156000001817942, 1.0E-15)
    }

    fun `add multiplied base uses the sum after add value`() {
        val player = walking(PlayerMovementInput())
        player.session.speed(Modifier("a", 0.1, 0), Modifier("b", 0.5, 1))
        assertEquals(player.speed, 0.30000000000000004)
    }

    fun `attributes packet replaces modifiers of listed attributes only`() {
        val player = walking(PlayerMovementInput())
        player.attributes.add(MinecraftAttributes.MAX_HEALTH, AttributeModifier(null, minecraft("kept"), 4.0, AttributeOperations.ADD))
        player.session.speed(Modifier("x", 1.0, 0))
        assertEquals(player.attributes[MinecraftAttributes.MAX_HEALTH], 24.0)
        assertEquals(player.speed, 1.1)
    }

    fun `attributes for an item entity are a handling error`() {
        val player = walking(PlayerMovementInput())
        val session = player.session
        val item = session.registries.entityType[minecraft("item")]!!.build(session, Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!!
        item.init()
        session.world.entities.add(20, null, item)
        assertThrows(IllegalStateException::class.java) { session.attributes(Triple("movement_speed", 0.2, emptyList()), id = 20) }
        session.attributes(Triple("movement_speed", 0.2, emptyList()), id = 21)
    }

    fun `a repeated modifier id fails after the earlier attributes applied`() {
        val player = walking(PlayerMovementInput())
        player.attributes.add(MinecraftAttributes.MOVEMENT_SPEED, AttributeModifier(null, minecraft("old"), 1.0, AttributeOperations.ADD))
        val session = player.session
        assertThrows(IllegalStateException::class.java) {
            session.attributes(Triple("max_health", 30.0, emptyList()), Triple("movement_speed", 0.2, listOf(Modifier("x", 1.0, 0), Modifier("x", 2.0, 0))), Triple("attack_knockback", 3.0, emptyList()))
        }
        assertEquals(player.attributes[MinecraftAttributes.MAX_HEALTH], 30.0)
        assertEquals(player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).map { it.id to it.amount }, listOf(minecraft("x") to 1.0))
        assertEquals(player.speed, 1.2)
        assertEquals(player.attributes[MinecraftAttributes.ATTACK_KNOCKBACK], 0.0)
    }

    fun `field of view follows the attribute left by the packets`() {
        val player = keySprint()
        val camera = CameraTicker()
        repeat(40) { camera.tick(1.62f, fov(player)) }
        assertEquals(camera.fov, 1.15f, 1.0E-6f)
        player.session.flags(0x00)
        player.session.speed()
        val expected = listOf(1.0f to 1.075f, 1.15f to 1.1125f, 1.15f to 1.13125f)
        for ((target, current) in expected) {
            assertEquals(fov(player), target, 1.0E-6f)
            camera.tick(1.62f, fov(player))
            player.step()
            assertEquals(camera.fov, current, 1.0E-6f)
        }
    }

    fun `the renderer tick runs before the entity ticks`() {
        val session = walking().session
        val tasks = SessionTicker::class.java.getDeclaredField("tasks").apply { isAccessible = true }
        val entities = SessionTicker::class.java.getDeclaredField("entities").apply { isAccessible = true }
        for (first in listOf(true, false)) {
            val ticker = SessionTicker(session)
            val renderer = Runnable { }
            if (first) ticker.registerRenderer(renderer)
            ticker.init()
            if (!first) ticker.registerRenderer(renderer)
            val list: List<Runnable> = tasks.get(ticker).unsafeCast()
            assertTrue(list.indexOf(renderer) in 0 until list.indexOf(entities.get(ticker)), "renderer first: $first")
        }
    }

    private fun Entity.spawnAt(session: PlaySession, id: Int) = also { it.init(); session.world.entities.add(id, null, it) }

    private fun LocalPlayerEntity.target(vararg names: String): Entity = names.firstNotNullOf { session.registries.entityType[minecraft(it)] }.build(session, Vec3d(0.5, 64.0, 2.0), EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!!.spawnAt(session, 30)

    private fun LocalPlayerEntity.otherPlayer(): Entity = RemotePlayerEntity(session, session.registries.entityType[PlayerEntity]!!, EntityData(session), Vec3d(0.5, 64.0, 2.0), EntityRotation.EMPTY, PlayerAdditional("Other")).spawnAt(session, 31)

    private fun LocalPlayerEntity.attack(entity: Entity, counter: Int = 100) {
        attackCounter = counter
        session.camera.interactions.attack.localAttack(entity)
    }

    fun `sprint attack on a boat stops locally and the pre-step restarts`() {
        val player = keySprint()
        player.attributes.add(MinecraftAttributes.ATTACK_KNOCKBACK, AttributeModifier(null, minecraft("test"), 1.0, AttributeOperations.ADD))
        player.attack(player.target("oak_boat", "boat"))
        assertSprinting(player, 0.1, sprinting = false, sent = true)
        assertEquals(player.step(), emptyList<EntityActions>())
        assertTrue(player.isSprinting)
    }

    fun `sprint attack on a zombie keeps the flag`() {
        val player = keySprint()
        player.attributes.add(MinecraftAttributes.ATTACK_KNOCKBACK, AttributeModifier(null, minecraft("test"), 1.0, AttributeOperations.ADD))
        player.attack(player.target("zombie"))
        assertSprinting(player, 0.1300000011920929)
    }

    fun `full strength sprint attack on another player`() {
        val player = keySprint()
        val other = player.otherPlayer()
        player.physics().velocity.put(Vec3d(0.2, 0.0, 0.3))
        player.attack(other)
        assertEquals(player.physics().velocity.x, 0.2 * 0.6)
        assertEquals(player.physics().velocity.z, 0.3 * 0.6)
        assertEquals(other.physics.velocity.unsafe, Vec3d.EMPTY)
        assertSprinting(player, 0.1, sprinting = false)
        assertEquals(player.step(), emptyList<EntityActions>())
        assertSprinting(player, 0.1300000011920929, sent = true)
    }

    fun `full strength attack on another player after a double tap`() {
        val player = tapSprint()
        player.attack(player.otherPlayer())
        assertFalse(player.isSprinting)
        assertEquals(player.step(), listOf(EntityActions.STOP_SPRINTING))
        assertSprinting(player, 0.1, sprinting = false, sent = false)
    }

    fun `half strength attack on another player keeps the sprint`() {
        val player = keySprint()
        player.physics().velocity.put(Vec3d(0.2, 0.0, 0.3))
        player.attack(player.otherPlayer(), counter = 2)
        assertEquals(player.physics().velocity.x, 0.2)
        assertSprinting(player, 0.1300000011920929)
        assertEquals(player.step(), emptyList<EntityActions>())
    }

    fun `no sprint command while riding a vehicle that is not locally authoritative`() {
        val player = keySprint()
        player.attachment.vehicle = player.target("zombie")
        player.session.flags(0x00)
        player.physics().run { sender.tick(keys) }
        assertEquals(player.session.packets().filterIsInstance<EntityActionC2SP>(), emptyList<Any>())
        assertTrue(player.physics().sender.sprinting)
    }

    fun `a local start replaces a server modifier with the client's own`() {
        val player = walking()
        player.session.speed(Modifier("sprinting", 1.0))
        assertEquals(player.speed, 0.2)
        player.isSprinting = true
        assertEquals(player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).single(), IntegratedAttributeModifiers.SPRINT_SPEED_BOOST.modifier)
        assertNull(player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).firstOrNull { it.amount == 1.0 })
    }

    private companion object {
        val ATTRIBUTES = listOf("movement_speed", "max_health", "attack_knockback")
    }
}
