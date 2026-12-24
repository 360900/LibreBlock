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
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.UseResultKind
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.action
import org.libreblock.input.interaction.InteractionSpecUtil.bytes
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.creative
import org.libreblock.input.interaction.InteractionSpecUtil.encode
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP.Actions
import org.libreblock.protocol.packets.c2s.play.item.ItemPickC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** combat/interaction, Use key, Using an item over time, Placing blocks, Picking: test vectors. */
@Test(groups = ["interaction"])
class UseIT {

    fun `place stone obstructed by the player`() {
        val player = create(pitch = 90.0f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        val stack = player.hold("stone")
        player.press(Keys.USE)
        val packets = player.clientTick()
        assertEquals(packets.size, 1)
        assertEquals(session.encode(packets[0] as BlockInteractC2SP), bytes(0x42, 0x00, 0, 0, 0, 0, 0, 0, 0, 0x3F, 0x01, 0x3F, 0x00, 0x00, 0x00, 0x3F, 0x80, 0x00, 0x00, 0x3F, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01))
        assertNull(session.world[BlockPosition(0, 64, 0)])
        assertNull(player.swing.active)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND], stack)
    }

    fun `place stone`() {
        val player = create(floor = true)
        val session = player.session
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        player.hold("stone")
        player.press(Keys.USE)
        val packet = player.clientTick().single() as BlockInteractC2SP
        assertEquals(packet.direction, Directions.NORTH)
        assertEquals(session.world[BlockPosition(0, 65, 1)], stone(session))
        assertNotNull(player.swing.active)
        assertNull(player.items.inventory[EquipmentSlots.MAIN_HAND])
        assertNotNull(session.predictions[BlockPosition(0, 65, 1)])
    }

    fun `use repeats every 4 ticks`() {
        val player = create(pitch = 90.0f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        player.hold("stone")
        player.press(Keys.USE)
        val starts = ArrayList<Int>()
        for (tick in 0..9) {
            if (player.clientTick().any { it is BlockInteractC2SP }) starts += tick
        }
        assertEquals(starts, listOf(0, 4, 8))
    }

    fun `use item packet`() {
        val player = create(pitch = 90.0f)
        val session = player.session
        player.hold("stick")
        session.predictions.predict { }
        player.press(Keys.USE)
        val packet = player.clientTick().single() as UseItemC2SP
        assertEquals(packet.sequence, 2)
        assertEquals(session.encode(packet), bytes(0x43, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x42, 0xB4, 0x00, 0x00))
    }

    fun `release a bow`() {
        val player = create()
        val session = player.session
        val bow = player.hold("bow")
        session.camera.interactions.use.startUsing(Hands.MAIN, bow)
        session.camera.interactions.useDown = false
        val packets = player.clientTick()
        assertEquals(packets.size, 1)
        assertEquals(action(packets[0]), action(Actions.RELEASE_ITEM, BlockPosition(0, 0, 0), Directions.DOWN, 0))
        assertEquals(session.encode(packets[0] as PlayerActionC2SP), bytes(0x29, 0x06, 0, 0, 0, 0, 0, 0, 0, 0, 0x00, 0x00))
        assertNull(player.using)
    }

    fun `interact with an entity`() {
        val player = create()
        val session = player.session
        val entity = session.entity(AABB(0.0, 65.0, 2.5, 1.0, 66.0, 3.0), Vec3d(0.5, 65.0, 2.75))
        player.press(Keys.USE)
        val packets = player.clientTick().map { it as EntityInteractPositionC2SP }
        assertEquals(packets.map { it.hand }, listOf(Hands.MAIN, Hands.OFF))
        val packet = packets[0]
        assertEquals(packet.entityId, 10)
        assertEquals(packet.position, Vec3d(0.0, 0.6200000047683716, -0.25))
        assertEquals((session.camera.interactions.camera.target.target as EntityTarget).entity, entity)
    }

    fun `pick block with control`() {
        val player = create(pitch = 90.0f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        session.camera.interactions.control = { true }
        player.press(Keys.PICK)
        val packet = player.clientTick().single() as ItemPickC2SP
        assertEquals(session.encode(packet), bytes(0x24, 0, 0, 0, 0, 0, 0, 0, 0x3F, 0x01))
    }

    fun `pick uses the tick hit result, not the frame target`() {
        val player = create(pitch = 90.0f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        player.clientTick()
        val target = session.camera.interactions.camera.target
        target.update(Vec3d(0.5, 65.62, 0.5), EntityRotation(0.0f, 0.0f))
        assertEquals((target.target as BlockTarget).blockPosition, BlockPosition(0, 65, 2))
        session.camera.interactions.pick.pick(false)
        assertEquals((session.packets().single() as ItemPickC2SP).position, BlockPosition(0, 63, 0))
    }

    /** A player looking down at stone, on a server that does not pick for the client. */
    private fun picking() = create(pitch = 90.0f).apply {
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        (session.connection as TestNetwork).serverProtocol = 47
    }

    private fun LocalPlayerEntity.stack(name: String) = ItemStack(session.registries.item[minecraft(name)]!!)

    /** Every packet, also the container ones that [packets] leaves out. */
    private fun PlaySession.sent() = generateSequence { (connection as TestNetwork).take() }.toList()

    fun `pick on an old server selects the hotbar slot`() {
        val player = picking()
        player.items.inventory.setHotbarSlot(4, player.stack("stone"))
        player.press(Keys.PICK)
        val packets = player.clientTick() + player.clientTick()
        assertEquals(player.items.hotbar, 4)
        assertTrue(packets.none { it is ItemPickC2SP })
        assertEquals(packets.filterIsInstance<HotbarSlotC2SP>().size, 1)
    }

    fun `pick on an old server swaps the item into a free hotbar slot`() {
        val player = picking()
        player.items.inventory.setHotbarSlot(0, player.stack("dirt"))
        player.items.inventory.setInventoryItem(20, player.stack("stone"))
        player.clientTick()
        player.session.camera.interactions.pick.pick(false)
        assertEquals(player.items.hotbar, 1)
        assertEquals(player.items.inventory.getHotbarSlot(1), player.stack("stone"))
        assertNull(player.items.inventory.getInventoryItem(20))
        val click = player.session.sent().filterIsInstance<ContainerClickC2SP>().single()
        assertEquals(listOf(click.containerId, click.slot, click.button, click.mode), listOf(0, 20, 1, 2))
    }

    fun `pick on an old server creates the item in creative mode only`() {
        val survival = picking()
        survival.clientTick()
        survival.session.camera.interactions.pick.pick(false)
        assertEquals(survival.session.sent(), emptyList<Any>())
        assertNull(survival.items.inventory.getHotbarSlot(0))

        val creative = picking()
        creative.creative()
        creative.clientTick()
        creative.session.camera.interactions.pick.pick(false)
        val packet = creative.session.sent().filterIsInstance<ItemStackCreateC2SP>().single()
        assertEquals(packet.slot, 36)
        assertEquals(packet.item, creative.stack("stone"))
        assertEquals(creative.items.inventory.getHotbarSlot(0), creative.stack("stone"))
    }

    fun `pick nothing on a miss`() {
        val player = create()
        player.press(Keys.PICK)
        assertEquals(player.clientTick(), emptyList<Any>())
    }

    fun `selected slot sync`() {
        val player = create()
        player.items.hotbar = 3
        assertEquals((player.clientTick().single() as HotbarSlotC2SP).slot, 3)
        assertEquals(player.clientTick(), emptyList<Any>())
    }

    fun `consume effect ticks`() {
        val ticks = (1..32).filter { UseHandler.consumeEffect(32, it) }
        assertEquals(ticks, listOf(4, 8, 12, 16, 20, 24))
    }

    fun `sweet berries complete only on entity event 9`() {
        val player = create(floor = true)
        val session = player.session
        val consumable = linkedMapOf("consume_seconds" to 1.6f, "animation" to 1, "sound" to Codecs.IdOr(-1, mapOf("sound_name" to "minecraft:entity.generic.eat")), "has_consume_particles" to true, "effects" to emptyList<Any>())
        val stack = ItemStack(item(session, "sweet_berries"), 3, components = ItemComponents(mapOf(minecraft("consumable") to consumable)))
        player.healthCondition = HealthCondition(hunger = 10)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = stack
        player.press(Keys.USE)
        player.clientTick()
        assertEquals(player.using!!.stack, stack)
        repeat(40) { player.clientTick() }
        assertNotNull(player.using)
        session.camera.interactions.use.complete()
        assertNull(player.using)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]!!.count, 2)
    }

    fun `remote player finishes eating on entity event 9`() {
        val session = create(floor = true).session
        val (particles, _) = LevelEventTestUtil.setup(session)
        val remote = RemotePlayerEntity(session, session.registries.entityType[PlayerEntity]!!, EntityData(session), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, PlayerAdditional("Remote")).apply {
            init()
            session.world.entities.add(null, UUID.randomUUID(), this)
        }
        val consumable = linkedMapOf("consume_seconds" to 1.6f, "animation" to 1, "has_consume_particles" to true, "effects" to emptyList<Any>())
        remote.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(item(session, "sweet_berries"), 3, components = ItemComponents(mapOf(minecraft("consumable") to consumable)))
        remote.data[LivingEntity.LIVING_FLAGS_DATA] = 0x01
        assertEquals(remote.usingHand, Hands.MAIN)
        remote.handleEvent(9)
        assertNull(remote.usingHand)
        assertEquals(remote.equipment[EquipmentSlots.MAIN_HAND]!!.count, 2)
        assertEquals(particles.spawns.count { it.type == minecraft("item") }, 16)
    }

    fun `failed placement falling back to eating starts the use cooldown`() {
        val player = create(pitch = 90.0f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        val consumable = linkedMapOf("consume_seconds" to 1.6f, "animation" to 1, "sound" to null, "has_consume_particles" to true, "effects" to emptyList<Any>())
        val stack = ItemStack(item(session, "stone"), components = ItemComponents(mapOf(minecraft("consumable") to consumable, minecraft("use_cooldown") to mapOf("seconds" to 1.0f))))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = stack
        player.press(Keys.USE)
        assertTrue(player.clientTick().single() is BlockInteractC2SP)
        assertNull(session.world[BlockPosition(0, 64, 0)])
        assertEquals(player.using!!.stack, stack)
        assertTrue(stack in player.items.cooldown)
    }

    fun `use duration`() {
        val player = create()
        val use = player.session.camera.interactions.use
        assertEquals(use.duration(ItemStack(item(player.session, "bow"))), 72000)
        assertEquals(use.duration(ItemStack(item(player.session, "spyglass"))), 1200)
        assertEquals(use.duration(ItemStack(item(player.session, "iron_spear"))), 72000)
        assertEquals(use.duration(ItemStack(item(player.session, "stick"))), 0)
    }

    fun `cooldown blocks use`() {
        val player = create()
        val stack = player.hold("ender_pearl")!!
        player.items.cooldown[minecraft("ender_pearl")] = 20
        assertTrue(stack in player.items.cooldown)
        assertEquals(player.items.cooldown.fraction(stack), 1.0f)
        repeat(10) { player.items.cooldown.tick() }
        assertEquals(player.items.cooldown.fraction(stack), 0.5f)
        player.items.cooldown[minecraft("ender_pearl")] = 0
        assertTrue(stack !in player.items.cooldown)
    }

    fun `riptide uses the rain test`() {
        fun use(rain: Float, height: Int, biome: Biome?): UseResultKind {
            val player = create()
            val session = player.session
            session.world.dimension = session.world.dimension.copy(light = true, skyLight = true)
            session.world.weather = WorldWeather.SUNNY.withRain(rain)
            val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
            chunk.biomeSource = DummyBiomeSource(biome)
            chunk.heightmaps[4]!![0] = height
            val stack = ItemStack(item(session, "trident"), components = ItemComponents(added = mapOf(minecraft("enchantments") to mapOf("minecraft:riptide" to 1))))
            return session.camera.interactions.use.predictions.useItem(Hands.MAIN, stack).kind
        }
        val rainy = Biome(minecraft("rainy"), 0.5f, 0.5f, precipitation = BiomePrecipitation.RAIN)
        assertEquals(use(1.0f, 0, rainy), UseResultKind.CONSUME)
        assertEquals(use(0.1f, 0, rainy), UseResultKind.FAIL)
        assertEquals(use(1.0f, 70, rainy), UseResultKind.FAIL)
        assertEquals(use(1.0f, 0, Biome(minecraft("dry"), 0.5f, 0.5f)), UseResultKind.FAIL)
    }

    fun `heightmap surface outside the coordinate limit`() {
        val player = create()
        val level = player.session.camera.interactions.use.predictions.level
        val seaLevel = player.session.world.seaLevel
        assertEquals(level.surface(1, 30_000_000, 0), seaLevel + 1)
        assertEquals(level.surface(1, 0, -30_000_001), seaLevel + 1)
        assertEquals(level.surface(1, 29_999_999, 0), level.minY)
    }

    fun `a use press queued before a screen opened acts after it closes`() {
        val player = create(pitch = 90.0f)
        val interactions = player.session.camera.interactions
        player.hold("stick")
        player.press(Keys.USE)
        player.press(Keys.DROP)
        var screen = true
        interactions.screen = { screen }
        interactions.useDown = false
        interactions.screenOpened()
        assertTrue(player.clientTick().isEmpty())
        screen = false
        assertTrue(player.clientTick().single() is UseItemC2SP)
    }
}
