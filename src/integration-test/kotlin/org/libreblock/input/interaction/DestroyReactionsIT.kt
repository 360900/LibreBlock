/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.monster.Creaking
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.enchantment.PixLyzerEnchantment
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.action
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.creative
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.modify
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.breaking.DestroyReactions
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP.Actions
import org.libreblock.protocol.packets.s2c.play.block.BlockBreakS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** block/destroy-overrides: test vectors. */
@Test(groups = ["interaction"])
class DestroyReactionsIT {
    private val p = BlockPosition(0, 64, 0)
    private val target = BlockPosition(0, 65, 2)
    private val above = BlockPosition(0, 65, 0)
    private val below = BlockPosition(0, 63, 0)
    private val silkTouch = PixLyzerEnchantment(minecraft("silk_touch"))
    private val breaksPots = listOf("iron_pickaxe", "diamond_sword", "iron_axe", "iron_shovel", "iron_hoe", "trident", "mace")

    private class Setup(val player: LocalPlayerEntity, val particles: LevelEventTestUtil.Recorder, val audio: LevelEventTestUtil.Audio) {
        val session: PlaySession get() = player.session
        val breaking get() = session.camera.interactions.breaking
    }

    private fun setup(floor: Boolean = false): Setup {
        val player = create()
        val session = player.session
        session.registries.parent = CreativeTestUtil.vanilla
        session.world.neighborShapeUpdater = ShapeUpdates.UPDATER
        session.registries.enchantment.add(0, silkTouch)
        session.registries.syncedData[minecraft("block_sound_set")] = CorePackTable.entries("block_sound_set").mapKeys { minecraft(it.key) }
        session.tags = TagManager(
            mapOf(
                MinecraftTagTypes.ITEM to TagList(mapOf(minecraft("breaks_decorated_pots") to Tag(breaksPots.map { item(session, it) }.toSet()))),
                minecraft("enchantment") to TagList(mapOf(minecraft("prevents_decorated_pot_shattering") to Tag(setOf(silkTouch)))),
            ).unsafeCast(),
        )
        if (floor) {
            for (x in -8..8) for (z in -8..8) session.world[BlockPosition(x, 63, z)] = state(session, "stone")
            repeat(2) { player.clientTick() }
        }
        val (particles, audio) = LevelEventTestUtil.setup(session)
        return Setup(player, particles, audio)
    }

    private fun state(session: PlaySession, name: String, vararg properties: Pair<String, Any>): BlockState =
        properties.fold(session.registries.block[minecraft(name)]!!.states.default) { state, (key, value) -> state.with(key, value)!! }

    private fun Setup.state(name: String, vararg properties: Pair<String, Any>) = state(session, name, *properties)
    private fun Setup.place(position: BlockPosition, state: BlockState) = run { session.world[position] = state }
    private fun Setup.destroy(position: BlockPosition = p) = session.world.predictions.predict { breaking.destroy(position) }
    private fun Setup.sounds() = audio.played.map { Triple(it.sound.toString(), it.volume, it.pitch) }
    private fun Setup.particleStates() = particles.spawns.map { (it.data as BlockParticleData).blockState }.toSet()
    private fun Setup.id(state: BlockState?) = if (state == null) 0 else session.registries.blockState.getId(state)

    private fun Setup.blockUpdate(position: BlockPosition, state: BlockState?) {
        val buffer = PlayOutByteBuffer(session).apply { writeBlockPosition(position); writeVarInt(id(state)) }
        BlockS2CP(PlayInByteBuffer(buffer.toArray(), session)).handle(session)
    }

    private fun Setup.ack(sequence: Int) {
        val buffer = PlayOutByteBuffer(session).apply { writeVarInt(sequence) }
        BlockBreakS2CP(PlayInByteBuffer(buffer.toArray(), session)).handle(session)
    }

    private fun Setup.tick() = player.clientTick().filterIsInstance<PlayerActionC2SP>().map { action(it) }

    private fun pot(vararg properties: Pair<String, Any>) = arrayOf("cracked" to false, *properties)

    fun stone() {
        val setup = setup()
        val stone = setup.state("stone")
        setup.place(p, stone)
        assertTrue(setup.destroy())
        assertEquals(setup.sounds(), listOf(Triple("minecraft:block.stone.break", 1.0f, 0.8f)))
        assertEquals(setup.particleStates(), setOf(stone))
        assertNull(setup.session.world[p])
    }

    fun `bed foot leaves the head to the server`() {
        val setup = setup()
        val foot = setup.state("red_bed", "facing" to "south", "part" to "foot")
        val head = setup.state("red_bed", "facing" to "south", "part" to "head")
        val headPosition = BlockPosition(0, 64, 1)
        setup.place(p, foot)
        setup.place(headPosition, head)
        setup.destroy()
        assertEquals(setup.sounds(), listOf(Triple("minecraft:block.wood.break", 1.0f, 0.8f)))
        assertEquals(setup.particleStates(), setOf(foot))
        assertNull(setup.session.world[p])
        assertEquals(setup.session.world[headPosition], head)
        assertNull(setup.session.world.predictions[headPosition])
        setup.blockUpdate(headPosition, null)
        assertNull(setup.session.world[headPosition])
    }

    fun `straw bed plays 2001, not 2014`() {
        val setup = setup()
        setup.place(p, setup.state("straw_bed", "part" to "foot"))
        setup.destroy()
        assertEquals(setup.sounds(), listOf(Triple("minecraft:block.straw_bed.break", 1.0f, 0.8f)))
        assertTrue(setup.particleStates().isNotEmpty())
    }

    fun `door lower leaves the upper`() {
        val setup = setup()
        val upper = setup.state("oak_door", "half" to "upper")
        setup.place(p, setup.state("oak_door", "half" to "lower"))
        setup.place(above, upper)
        setup.destroy()
        assertNull(setup.session.world[p])
        assertEquals(setup.session.world[above], upper)
    }

    fun `tall seagrass leaves its water`() {
        val setup = setup()
        val upper = setup.state("tall_seagrass", "half" to "upper")
        setup.place(p, setup.state("tall_seagrass", "half" to "lower"))
        setup.place(above, upper)
        setup.destroy()
        assertEquals(setup.session.world[p], setup.state("water"))
        assertEquals(setup.session.world[above], upper)
    }

    fun `piston head leaves the base extended`() {
        val setup = setup()
        val head = setup.state("piston_head", "facing" to "east")
        val base = setup.state("piston", "facing" to "east", "extended" to true)
        setup.place(p, head)
        setup.place(BlockPosition(-1, 64, 0), base)
        setup.destroy()
        assertEquals(setup.particleStates(), setOf(head))
        assertNull(setup.session.world[p])
        assertEquals(setup.session.world[BlockPosition(-1, 64, 0)], base)
    }

    fun `unstable tnt is not primed`() {
        val setup = setup()
        val entities = setup.session.world.entities.size
        setup.place(p, setup.state("tnt", "unstable" to true))
        setup.destroy()
        assertEquals(setup.sounds(), listOf(Triple("minecraft:block.grass.break", 1.0f, 0.8f)))
        assertEquals(setup.session.world.entities.size, entities)
        assertNull(setup.session.world[p])
    }

    fun `tripwire with shears is not disarmed`() {
        val setup = setup()
        val wire = setup.state("tripwire", "disarmed" to false)
        setup.place(p, wire)
        setup.player.hold("shears")
        setup.destroy()
        assertEquals(setup.particleStates(), setOf(wire))
        assertNull(setup.session.world[p])
    }

    fun `shulker box generates nothing`() {
        val setup = setup()
        setup.place(p, setup.state("shulker_box"))
        setup.session.world.getBlockEntity(p)?.load(mapOf("LootTable" to "minecraft:chests/simple_dungeon"))
        setup.destroy()
        assertEquals(setup.sounds().map { it.first }, listOf("minecraft:block.stone.break"))
        assertNull(setup.session.world.getBlockEntityOrNull(p))
        assertNull(setup.session.world[p])
    }

    fun `creative beehive plays 2001 only`() {
        val setup = setup()
        setup.player.creative()
        setup.place(p, setup.state("beehive", "honey_level" to 5))
        setup.destroy()
        assertEquals(setup.sounds().size, 1)
        assertNull(setup.session.world.getBlockEntityOrNull(p))
        assertNull(setup.session.world[p])
    }

    fun `creaking heart leaves its creaking alone`() {
        val setup = setup()
        val session = setup.session
        val creaking = Creaking(session, session.registries.entityType[minecraft("creaking")]!!, EntityData(session), Vec3d(3.0, 64.0, 3.0), EntityRotation.EMPTY)
        creaking.init()
        val uuid = UUID.randomUUID()
        session.world.entities.add(null, uuid, creaking)
        val entities = session.world.entities.size
        val health = creaking.health
        setup.place(p, setup.state("creaking_heart", "natural" to true))
        session.world.getBlockEntity(p)?.load(mapOf("creaking" to uuid.toString()))
        setup.player.hold("iron_axe")
        setup.destroy()
        assertEquals(setup.sounds(), listOf(Triple("minecraft:block.creaking_heart.break", 1.0f, 0.8f)))
        assertEquals(session.world.entities.size, entities)
        assertEquals(creaking.health, health)
        assertFalse(creaking.isDeadOrDying)
        assertNull(session.world.getBlockEntityOrNull(p))
    }

    fun `creaking heart without a block entity`() {
        val setup = setup()
        setup.place(p, setup.state("creaking_heart"))
        DestroyReactions.before(setup.session, p, setup.session.world[p]!!, null)
        assertEquals(setup.sounds().map { it.first }, listOf("minecraft:block.creaking_heart.break"))
        assertTrue(setup.session.world.setBlock(p, null))
        assertNull(setup.session.world.getBlockEntityOrNull(p))
    }

    fun `creative upper door and sunflower halves`() {
        for ((block, sound) in listOf("oak_door" to "minecraft:block.wood.break", "sunflower" to "minecraft:block.grass.break")) {
            val setup = setup()
            setup.player.creative()
            setup.player.hold(null)
            val upper = setup.state(block, "half" to "upper")
            val lower = setup.state(block, "half" to "lower")
            setup.place(p, lower)
            setup.place(above, upper)
            assertTrue(setup.destroy(above))
            assertEquals(setup.sounds(), listOf(Triple(sound, 1.0f, 0.8f)), block)
            assertEquals(setup.particleStates(), setOf(upper), block)
            assertNull(setup.session.world[above], block)
            assertEquals(setup.session.world[p], lower, block)
        }
    }

    private fun potBreak(hand: ItemStack?, vararg properties: Pair<String, Any>, creative: Boolean = false): Setup {
        val setup = setup()
        if (creative) setup.player.creative()
        setup.player.items.inventory[EquipmentSlots.MAIN_HAND] = hand
        setup.place(p, setup.state("decorated_pot", *pot(*properties)))
        setup.destroy()
        return setup
    }

    fun `iron pickaxe cracks the pot`() {
        val setup = setup()
        setup.player.hold("iron_pickaxe")
        val pot = setup.state("decorated_pot", *pot())
        setup.place(p, pot)
        assertTrue(setup.destroy())
        val cracked = setup.state("decorated_pot", "cracked" to true)
        assertEquals(setup.particleStates(), setOf(cracked))
        assertEquals(setup.session.world.predictions[p]!!.state, pot)
        assertEquals(setup.sounds(), listOf(Triple("minecraft:block.decorated_pot.shatter", 1.0f, 0.8f)))
        assertNull(setup.session.world[p])
    }

    fun `which items crack the pot`() {
        val session = setup().session
        val silk = ItemStack(item(session, "iron_pickaxe"), components = ItemComponents(mapOf(minecraft("enchantments") to mapOf(0 to 1))))
        assertEquals(potBreak(silk).sounds(), listOf(Triple("minecraft:block.decorated_pot.break", 1.0f, 0.8f)))
        val saved = ItemStack(item(session, "iron_pickaxe"), components = ItemComponents(mapOf(minecraft("enchantments") to mapOf("minecraft:silk_touch" to 1)), dataForm = true))
        assertEquals(potBreak(saved).sounds().map { it.first }, listOf("minecraft:block.decorated_pot.break"))
        val stored = ItemStack(item(session, "iron_pickaxe"), components = ItemComponents(mapOf(minecraft("stored_enchantments") to mapOf(0 to 1))))
        assertEquals(potBreak(stored).sounds().map { it.first }, listOf("minecraft:block.decorated_pot.shatter"))
        assertEquals(potBreak(null).sounds().map { it.first }, listOf("minecraft:block.decorated_pot.break"))
        assertEquals(potBreak(ItemStack(item(session, "iron_spear"))).sounds().map { it.first }, listOf("minecraft:block.decorated_pot.break"))
        assertEquals(potBreak(ItemStack(item(session, "mace"))).sounds().map { it.first }, listOf("minecraft:block.decorated_pot.shatter"))
    }

    fun `creative sword refuses before the reaction`() {
        val refused = potBreak(ItemStack(item(setup().session, "diamond_sword")), creative = true)
        assertEquals(refused.sounds(), emptyList<Any>())
        assertEquals(refused.session.world[p], refused.state("decorated_pot", *pot()))
        assertNull(refused.session.world.predictions[p])
    }

    fun `survival first attack tick cracks and removes the pot`() {
        val setup = setup(floor = true)
        setup.player.hold("iron_pickaxe")
        setup.place(target, setup.state("decorated_pot", *pot()))
        setup.session.packets()
        assertEquals(setup.breaking.progress(setup.state("decorated_pot", *pot())), Float.POSITIVE_INFINITY)
        setup.player.press(Keys.ATTACK)
        assertEquals(setup.tick(), listOf(action(Actions.START_DIGGING, target, Directions.NORTH, 1)))
        assertEquals(setup.sounds().map { it.first }, listOf("minecraft:block.decorated_pot.shatter"))
        assertEquals(setup.session.world.predictions[target]!!.state, setup.state("decorated_pot", *pot()))
        assertNull(setup.session.world[target])
        assertEquals(setup.breaking.delay, 0)
    }

    fun `creative first attack tick cracks and removes the pot`() {
        val setup = setup(floor = true)
        setup.player.creative()
        setup.player.hold("iron_pickaxe")
        setup.place(target, setup.state("decorated_pot", *pot()))
        setup.session.packets()
        setup.player.press(Keys.ATTACK)
        assertEquals(setup.tick(), listOf(action(Actions.START_DIGGING, target, Directions.NORTH, 1)))
        assertEquals(setup.sounds().map { it.first }, listOf("minecraft:block.decorated_pot.shatter"))
        assertNull(setup.session.world[target])
        assertEquals(setup.breaking.delay, 5)
    }

    private fun Setup.neverBreaks(expected: Float) {
        val pot = state("decorated_pot", *pot())
        place(target, pot)
        session.packets()
        assertEquals(breaking.progress(pot), expected)
        player.press(Keys.ATTACK)
        assertEquals(tick(), listOf(action(Actions.START_DIGGING, target, Directions.NORTH, 1)))
        repeat(20) { assertTrue(tick().none { it[0] == Actions.FINISHED_DIGGING }) }
        assertEquals(breaking.progress, expected)
        assertNull(session.world.breaking.stages()[target])
        assertEquals(session.world[target], pot)
        assertTrue(sounds().none { it.first.endsWith(".break") || it.first.endsWith(".shatter") }, sounds().toString())
    }

    private fun Setup.negativeTool() {
        player.items.inventory[EquipmentSlots.MAIN_HAND] =
            ItemStack(item(session, "stick"), components = ItemComponents(mapOf(InteractionComponents.TOOL to mapOf("rules" to emptyList<Any>(), "default_mining_speed" to -1.0f))))
    }

    fun `block break speed 0 never breaks the pot`() {
        val setup = setup(floor = true)
        setup.player.modify(MinecraftAttributes.BLOCK_BREAK_SPEED, -1.0)
        setup.neverBreaks(Float.NaN)
    }

    fun `negative default mining speed never breaks the pot`() {
        val setup = setup(floor = true)
        setup.negativeTool()
        setup.neverBreaks(Float.NEGATIVE_INFINITY)
    }

    fun `negative zero dig speed never breaks the pot`() {
        val setup = setup(floor = true)
        setup.negativeTool()
        setup.player.modify(MinecraftAttributes.BLOCK_BREAK_SPEED, -1.0)
        setup.neverBreaks(Float.NaN)
    }

    fun `continuation onto a pot completes in one tick`() {
        val setup = setup(floor = true)
        setup.player.hold("iron_pickaxe")
        setup.place(target, setup.state("stone"))
        setup.session.packets()
        setup.player.press(Keys.ATTACK)
        assertEquals(setup.tick(), listOf(action(Actions.START_DIGGING, target, Directions.NORTH, 1)))
        setup.player.physics.forceSetRotation(EntityRotation(0.0f, -90.0f))
        assertEquals(setup.tick(), listOf(action(Actions.CANCELLED_DIGGING, target, Directions.DOWN, 0)))
        setup.blockUpdate(target, setup.state("decorated_pot", *pot()))
        setup.audio.played.clear()
        setup.player.physics.forceSetRotation(EntityRotation(0.0f, 0.0f))
        assertEquals(setup.tick(), listOf(action(Actions.FINISHED_DIGGING, target, Directions.NORTH, 2)))
        assertEquals(setup.sounds().map { it.first }, listOf("minecraft:block.decorated_pot.shatter"))
        assertNull(setup.session.world[target])
    }

    fun `server cracked pot is not written again`() {
        val setup = setup()
        val cracked = setup.state("decorated_pot", "cracked" to true)
        setup.place(p, cracked)
        setup.destroy()
        assertEquals(setup.sounds().map { it.first }, listOf("minecraft:block.decorated_pot.shatter"))
        assertEquals(setup.particleStates(), setOf(cracked))
        assertEquals(setup.session.world.predictions[p]!!.state, cracked)
    }

    fun `waterlogged pot keeps its water`() {
        val setup = setup()
        setup.player.hold("iron_pickaxe")
        setup.place(p, setup.state("decorated_pot", *pot("waterlogged" to true)))
        setup.destroy()
        assertEquals(setup.particleStates(), setOf(setup.state("decorated_pot", "cracked" to true, "waterlogged" to true)))
        assertEquals(setup.session.world[p], setup.state("water"))
    }

    fun `refused pot break restores the uncracked pot`() {
        val setup = setup()
        setup.player.hold("iron_pickaxe")
        val pot = setup.state("decorated_pot", *pot())
        setup.place(p, pot)
        setup.destroy()
        setup.blockUpdate(p, pot)
        setup.ack(1)
        assertEquals(setup.session.world[p], pot)
    }

    fun `ice turns into water through the server`() {
        val setup = setup()
        setup.place(below, setup.state("water"))
        setup.place(p, setup.state("ice"))
        setup.destroy()
        assertNull(setup.session.world[p])
        setup.blockUpdate(p, setup.state("water"))
        assertNull(setup.session.world[p])
        setup.player.forceTeleport(Vec3d(0.5, 64.0, 0.7))
        setup.ack(1)
        assertEquals(setup.session.world[p], setup.state("water"))
        assertEquals(setup.player.physics.position, Vec3d(0.5, 64.0, 0.7))
    }

    fun `turtle egg loses one egg through the server`() {
        val setup = setup()
        setup.place(p, setup.state("turtle_egg", "eggs" to 3))
        setup.destroy()
        assertNull(setup.session.world[p])
        setup.blockUpdate(p, setup.state("turtle_egg", "eggs" to 2))
        setup.player.forceTeleport(Vec3d(0.5, 64.0, 0.7))
        setup.ack(1)
        assertEquals(setup.session.world[p], setup.state("turtle_egg", "eggs" to 2))
        assertEquals(setup.player.physics.position, Vec3d(0.5, 64.0, 0.5))
    }

    fun `moving piston is never targeted`() {
        val setup = setup(floor = true)
        val moving = setup.state("moving_piston")
        setup.place(target, moving)
        setup.session.packets()
        setup.player.press(Keys.ATTACK)
        assertEquals(setup.tick(), emptyList<Any>())
        assertEquals(setup.session.world[target], moving)
    }

    fun `moving piston post-destroy removes the extended base behind it`() {
        val setup = setup()
        val behind = BlockPosition(-1, 64, 0)
        setup.place(behind, setup.state("sticky_piston", "facing" to "east", "extended" to true))
        setup.session.world.predictions.predict { DestroyReactions.after(setup.session, p, setup.state("moving_piston", "facing" to "east")) }
        assertNull(setup.session.world[behind])
        assertNotNull(setup.session.world.predictions[behind])
        val retracted = setup.state("piston", "facing" to "east", "extended" to false)
        setup.place(behind, retracted)
        DestroyReactions.after(setup.session, p, setup.state("moving_piston", "facing" to "east"))
        assertEquals(setup.session.world[behind], retracted)
    }

    private class Draws : Random(0) {
        val calls = ArrayList<String>()
        override fun nextInt(bound: Int) = super.nextInt(bound).also { calls += "int $bound" }
        override fun nextInt() = super.nextInt().also { calls += "int" }
        override fun nextLong() = super.nextLong().also { calls += "long" }
        override fun nextFloat() = super.nextFloat().also { calls += "float" }
        override fun nextDouble() = super.nextDouble().also { calls += "double" }
        override fun nextGaussian() = super.nextGaussian().also { calls += "gaussian" }
        override fun nextBoolean() = super.nextBoolean().also { calls += "boolean" }
    }

    fun `draw order with a cracking pot`() {
        val setup = setup()
        setup.player.hold("iron_pickaxe")
        setup.place(BlockPosition(1, 63, 0), setup.state("stone"))
        setup.place(BlockPosition(1, 64, 0), setup.state("tube_coral", "waterlogged" to false))
        setup.place(p, setup.state("decorated_pot", *pot()))
        val draws = Draws()
        LevelEventTestUtil.setRandom(setup.session, draws)
        setup.destroy()
        assertEquals(draws.calls.first(), "int 40")
        assertEquals(draws.calls.last(), "int 40")
        assertEquals(draws.calls.count { it == "int 40" }, 2)
        assertTrue(draws.calls.size > 2)
    }

    fun `fluid legacy states`() {
        val session = setup().session
        assertNull(DestroyReactions.fluid(session, state(session, "stone")))
        assertEquals(DestroyReactions.fluid(session, state(session, "oak_slab", "waterlogged" to true)), state(session, "water"))
        assertEquals(DestroyReactions.fluid(session, state(session, "kelp")), state(session, "water"))
        assertEquals(DestroyReactions.fluid(session, state(session, "water", "level" to 3)), state(session, "water", "level" to 3))
        assertEquals(DestroyReactions.fluid(session, state(session, "lava", "level" to 8)), state(session, "lava", "level" to 8))
    }
}
