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

import de.bixilon.kmath.vec.vec2.d.Vec2d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.Axes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.breaking.BlockBreakingProgress
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.action
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.creative
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.modify
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.state
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.InteractionSpecUtil.tags
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP.Actions
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemPickC2SP
import org.libreblock.protocol.packets.s2c.play.block.BlockBreakS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlocksS2CP
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

/** block/client-prediction: test vectors. */
@Test(groups = ["interaction"])
class ClientPredictionIT {
    private val target = BlockPosition(0, 65, 2)

    private fun player() = create(floor = true).apply {
        session.tags("mineable/pickaxe" to setOf("stone"), "mineable/shovel" to setOf("dirt"))
    }

    private fun LocalPlayerEntity.progress(block: String, tool: String? = null): Float {
        hold(tool)
        return session.camera.interactions.breaking.progress(state(session, block))
    }

    private fun LocalPlayerEntity.effect(effect: StatusEffectType, amplifier: Int) = run { effects += StatusEffectInstance(effect, amplifier, 100000.ticks) }
    private fun LocalPlayerEntity.water() = physics.submersion::eye.forceSet(session.registries.fluid[WaterFluid])

    /** Bare hand on stone (wrong tool, 1.0 / 1.5 / 100) scaled by `minecraft:block_break_speed` to [progress] per tick. */
    private fun LocalPlayerEntity.perTick(progress: Double) = modify(MinecraftAttributes.BLOCK_BREAK_SPEED, progress * 150.0 - 1.0)

    private val PlaySession.breaking get() = camera.interactions.breaking

    private fun PlaySession.blockUpdate(position: BlockPosition, state: Int) {
        val buffer = PlayOutByteBuffer(this).apply { writeBlockPosition(position); writeVarInt(state) }
        BlockS2CP(PlayInByteBuffer(buffer.toArray(), this)).handle(this)
    }

    private fun PlaySession.ack(sequence: Int) {
        val buffer = PlayOutByteBuffer(this).apply { writeVarInt(sequence) }
        BlockBreakS2CP(PlayInByteBuffer(buffer.toArray(), this)).handle(this)
    }

    /** `minecraft:section_blocks_update` of the section at chunk [x], [z] and section [y] with (x, y, z in the section, state id) entries. */
    private fun PlaySession.sectionUpdate(x: Int, y: Int, z: Int, vararg entries: Pair<BlockPosition, Int>): BlocksS2CP {
        val buffer = PlayOutByteBuffer(this)
        buffer.writeLong(((x.toLong() and 0x3FFFFF) shl 42) or ((z.toLong() and 0x3FFFFF) shl 20) or (y.toLong() and 0xFFFFF))
        buffer.writeVarInt(entries.size)
        for ((position, id) in entries) buffer.writeVarLong((id.toLong() shl 12) or (position.x.toLong() shl 8) or (position.z.toLong() shl 4) or position.y.toLong())
        return BlocksS2CP(PlayInByteBuffer(buffer.toArray(), this))
    }

    private fun PlaySession.id(name: String) = registries.blockState.getId(state(this, name))

    private fun List<Any>.actions() = filterIsInstance<PlayerActionC2SP>().map { action(it) }

    fun `iron pickaxe on stone`() {
        val player = player()
        val progress = player.progress("stone", "iron_pickaxe")
        assertEquals(progress, 0.13333334f)
        var sum = 0.0f
        repeat(7) { sum += progress }
        assertEquals(sum, 0.93333334f)
        assertEquals(BlockBreakingProgress.stage(sum), 9)
        assertTrue(sum + progress >= 1.0f)
    }

    fun `bare hand on stone`() {
        assertEquals(player().progress("stone"), 0.006666667f)
    }

    fun `efficiency and haste`() {
        val player = player()
        player.modify(MinecraftAttributes.MINING_EFFICIENCY, 26.0)
        val progress = player.progress("stone", "diamond_pickaxe")
        assertEquals(progress, 0.7555555f)
        assertEquals(BlockBreakingProgress.stage(progress), 7)
        assertTrue(progress + progress >= 1.0f)
        assertEquals(player.progress("dirt", "diamond_pickaxe"), 0.06666667f)

        player.effect(MiningEffect.Haste, 1)
        assertEquals(player.progress("stone", "diamond_pickaxe"), 1.0577778f)
        player.session.world[target] = stone(player.session)
        player.press(Keys.ATTACK)
        val packets = player.clientTick()
        assertEquals(packets.actions(), listOf(action(Actions.START_DIGGING, target, Directions.NORTH, 1)))
        assertNull(player.session.world[target])
        assertEquals(player.session.breaking.delay, 0)
    }

    fun `haste and conduit power`() {
        val player = player()
        player.effect(MiningEffect.Haste, 0)
        player.effect(OtherEffect.ConduitPower, 1)
        val progress = player.progress("dirt", "iron_shovel")
        assertEquals(progress, 0.56f)
        assertEquals(BlockBreakingProgress.stage(progress), 5)
    }

    fun `mining fatigue`() {
        val expected = listOf(0.040000003f, 0.012f, 0.0036000002f, 0.0010800001f, 0.00032400002f)
        for ((amplifier, progress) in expected.withIndex()) {
            val player = player()
            player.effect(MiningEffect.MiningFatigue, amplifier)
            assertEquals(player.progress("stone", "iron_pickaxe"), progress, "amplifier $amplifier")
        }
    }

    fun submerged() {
        val player = player()
        player.water()
        assertEquals(player.progress("stone", "iron_pickaxe"), 0.026666667f)
        player.physics.onGround = false
        assertEquals(player.progress("stone", "iron_pickaxe"), 0.0053333337f)
        player.physics.onGround = true
        player.modify(MinecraftAttributes.SUBMERGED_MINING_SPEED, 0.8)
        assertEquals(player.progress("stone", "iron_pickaxe"), 0.13333334f)
    }

    fun `indestructible and zero destroy time`() {
        val player = player()
        assertEquals(player.progress("bedrock", "diamond_pickaxe"), 0.0f)
        assertEquals(player.progress("torch"), Float.POSITIVE_INFINITY)
        player.modify(MinecraftAttributes.BLOCK_BREAK_SPEED, -1.0)
        val nan = player.progress("torch")
        assertTrue(nan.isNaN())
        assertFalse(nan >= 1.0f)
    }

    fun stages() {
        assertEquals(listOf(0.0f, 0.05f, 0.1f, 0.99f).map { BlockBreakingProgress.stage(it) }, listOf(-1, 0, 1, 9))
    }

    fun `creative holding cadence`() {
        val player = create(floor = true)
        val session = player.session
        player.creative()
        session.world[target] = stone(session)
        session.world[target + Directions.SOUTH] = stone(session)
        player.press(Keys.ATTACK)
        val t0 = player.clientTick()
        assertEquals(action(t0[0]), action(Actions.START_DIGGING, target, Directions.NORTH, 1))
        assertTrue(t0[1] is PunchC2SP && t0.size == 2)
        assertEquals(session.breaking.delay, 5)
        for (tick in 1..5) {
            val packets = player.clientTick()
            assertTrue(packets.size == 1 && packets[0] is PunchC2SP, "tick $tick")
            assertEquals(session.breaking.delay, 5 - tick)
        }
        val t6 = player.clientTick()
        assertEquals(action(t6[0]), action(Actions.START_DIGGING, target + Directions.SOUTH, Directions.NORTH, 2))
        assertTrue(t6[1] is PunchC2SP && t6.size == 2)
        assertEquals(session.breaking.delay, 5)
    }

    fun `creative break of a waterlogged block continues on the same tick`() {
        val player = create(floor = true)
        val session = player.session
        player.creative()
        session.world[target] = state(session, "oak_slab").withProperties(BlockProperties.SLAB_TYPE to Halves.UPPER, BlockProperties.WATERLOGGED to true)
        player.press(Keys.ATTACK)
        val packets = player.clientTick()
        assertEquals(action(packets[0]), action(Actions.START_DIGGING, target, Directions.NORTH, 1))
        assertTrue(packets[1] is PunchC2SP && packets[2] is PunchC2SP && packets.size == 3)
        assertEquals(session.world[target], state(session, "water"))
        assertEquals(session.breaking.delay, 4)
    }

    fun `survival break over two ticks with crack stages`() {
        val player = create(floor = true)
        val session = player.session
        player.perTick(0.5)
        session.world[target] = stone(session)
        player.press(Keys.ATTACK)
        val t0 = player.clientTick()
        assertEquals(action(t0[0]), action(Actions.START_DIGGING, target, Directions.NORTH, 1))
        assertTrue(t0[1] is PunchC2SP && t0[2] is PunchC2SP && t0.size == 3)
        assertEquals(session.breaking.progress, 0.5f)
        assertEquals(session.world.breaking[target], 5)

        val t1 = player.clientTick()
        assertEquals(action(t1[0]), action(Actions.FINISHED_DIGGING, target, Directions.NORTH, 2))
        assertTrue(t1[1] is PunchC2SP && t1.size == 2)
        assertNull(session.world[target])
        assertEquals(session.breaking.progress, 0.0f)
        assertNull(session.world.breaking[target])
        assertEquals(session.breaking.delay, 5)
    }

    fun `debug stick completes without breaking`() {
        val player = create(floor = true)
        val session = player.session
        player.perTick(0.5)
        player.hold("debug_stick")
        session.world[target] = stone(session)
        player.press(Keys.ATTACK)
        assertEquals(player.clientTick().actions(), listOf(action(Actions.START_DIGGING, target, Directions.NORTH, 1)))
        assertEquals(player.clientTick().actions(), listOf(action(Actions.FINISHED_DIGGING, target, Directions.NORTH, 2)))
        assertEquals(session.world[target], stone(session))
        assertNull(session.predictions[target])
        assertEquals(session.breaking.progress, 0.0f)
        assertEquals(session.breaking.delay, 5)
    }

    fun `resume after abort sends no status 0`() {
        val player = create(floor = true)
        val session = player.session
        player.perTick(0.25)
        session.world[target] = stone(session)
        player.press(Keys.ATTACK)
        val t0 = player.clientTick()
        assertEquals(t0.actions(), listOf(action(Actions.START_DIGGING, target, Directions.NORTH, 1)))
        assertEquals(t0.count { it is PunchC2SP }, 2)
        assertEquals(session.breaking.progress, 0.25f)
        assertTrue(player.clientTick().single() is PunchC2SP)
        assertEquals(session.breaking.progress, 0.5f)

        player.physics.forceSetRotation(EntityRotation(0.0f, -90.0f))
        assertEquals(player.clientTick().actions(), listOf(action(Actions.CANCELLED_DIGGING, target, Directions.DOWN, 0)))
        assertFalse(session.breaking.destroying)
        assertEquals(session.breaking.progress, 0.0f)
        assertEquals(session.breaking.position, target)
        assertEquals(session.breaking.face, Directions.NORTH)

        player.physics.forceSetRotation(EntityRotation(0.0f, 0.0f))
        for (tick in 3..5) {
            assertTrue(player.clientTick().single() is PunchC2SP, "tick $tick")
            assertEquals(session.breaking.progress, (tick - 2) * 0.25f)
        }
        val t6 = player.clientTick()
        assertEquals(t6.actions(), listOf(action(Actions.FINISHED_DIGGING, target, Directions.NORTH, 2)))
        assertTrue(t6.last() is PunchC2SP)
        assertEquals(session.breaking.delay, 5)
    }

    fun `resume on another face sends status 1`() {
        val player = create(floor = true)
        val session = player.session
        player.perTick(0.25)
        session.world[target] = stone(session)
        player.press(Keys.ATTACK)
        player.clientTick()
        player.clientTick()
        player.physics.forceSetRotation(EntityRotation(0.0f, -90.0f))
        player.clientTick()

        player.forceTeleport(Vec3d(2.5, 64.0, 2.5))
        player.physics.forceSetRotation(EntityRotation(90.0f, 0.0f))
        val t3 = player.clientTick()
        assertEquals(t3.actions(), listOf(action(Actions.CHANGE_FACE, target, Directions.EAST, 0)))
        assertTrue(t3.last() is PunchC2SP)
        assertEquals(session.breaking.progress, 0.25f)
    }

    fun `rolled back completion resumes without status 0`() {
        val player = create(floor = true)
        val session = player.session
        player.perTick(0.5)
        session.world[target] = stone(session)
        player.press(Keys.ATTACK)
        player.clientTick()
        assertEquals(player.clientTick().actions(), listOf(action(Actions.FINISHED_DIGGING, target, Directions.NORTH, 2)))
        assertNull(session.breaking.face)

        session.blockUpdate(target, session.id("stone"))
        session.ack(2)
        assertEquals(session.world[target], stone(session))
        for (tick in 2..6) assertTrue(player.clientTick().single() is PunchC2SP, "tick $tick")
        val t7 = player.clientTick()
        assertEquals(t7.actions(), listOf(action(Actions.CHANGE_FACE, target, Directions.NORTH, 0)))
        assertEquals(session.breaking.progress, 0.5f)
        assertEquals(player.clientTick().actions(), listOf(action(Actions.FINISHED_DIGGING, target, Directions.NORTH, 3)))
    }

    fun `fresh login record matches the block at -1, -1, -1`() {
        val session = createSession(1, dimension = DimensionProperties(minY = -64, height = 384))
        val player = createPlayer(session)
        player.physics.onGround = true
        player.perTick(0.5)
        val position = BlockPosition(-1, -1, -1)
        session.world[position] = stone(session)
        session.breaking.reset()
        session.packets()
        assertTrue(session.breaking.continueBreaking(position, Directions.UP))
        assertEquals(session.packets().filterNot { it is HotbarSlotC2SP }.actions(), listOf(action(Actions.CHANGE_FACE, position, Directions.UP, 0)))
        assertEquals(session.breaking.progress, 0.5f)
        assertFalse(session.breaking.destroying)
    }

    fun `opening a screen aborts the break`() {
        val player = create(floor = true)
        val session = player.session
        session.world[target] = stone(session)
        player.press(Keys.ATTACK)
        player.clientTick()
        session.camera.interactions.screenOpened()
        assertEquals(session.packets().actions(), listOf(action(Actions.CANCELLED_DIGGING, target, Directions.DOWN, 0)))
        assertFalse(session.breaking.destroying)
    }

    fun `pick clicks run before attack continuation`() {
        val player = create(floor = true)
        val session = player.session
        session.world[target] = stone(session)
        player.press(Keys.ATTACK)
        player.press(Keys.PICK)
        val packets = player.clientTick()
        assertEquals(packets.map { it::class }, listOf(PlayerActionC2SP::class, PunchC2SP::class, ItemPickC2SP::class, PunchC2SP::class))
    }

    fun `rollback snaps the player back`() {
        val player = create()
        val session = player.session
        val predictions = session.predictions
        assertEquals(predictions.sequence, 0)
        assertEquals(predictions.lastTeleport, -1)
        val position = BlockPosition(0, 64, 1)
        session.world[position] = stone(session)
        predictions.predict { predictions.set(position, null) }
        player.forceTeleport(Vec3d(0.5, 64.0, 1.5))
        player.physics.storeOld()
        player.renderInfo.sync()
        session.blockUpdate(position, session.id("stone"))
        assertNull(session.world[position])
        assertEquals(predictions[position]!!.state, stone(session))
        session.ack(1)
        assertEquals(session.world[position], stone(session))
        assertEquals(player.physics.position, Vec3d(0.5, 64.0, 0.5))
        assertEquals(player.physics.oldPosition, Vec3d(0.5, 64.0, 0.5))
        assertEquals(player.physics.tickOldPosition, Vec3d(0.5, 64.0, 0.5))
        assertEquals(player.renderInfo.previousPosition, Vec3d(0.5, 64.0, 0.5))
        assertEquals(player.renderInfo.currentPosition, Vec3d(0.5, 64.0, 0.5))
    }

    fun `teleport at the acknowledged sequence suppresses the snap`() {
        val player = create()
        val session = player.session
        val predictions = session.predictions
        val position = BlockPosition(0, 64, 1)
        session.world[position] = stone(session)
        predictions.predict { predictions.set(position, null) }
        player.forceTeleport(Vec3d(0.5, 64.0, 1.5))
        session.blockUpdate(position, session.id("stone"))
        predictions.teleport()
        assertEquals(predictions.lastTeleport, 1)
        session.ack(1)
        assertEquals(session.world[position], stone(session))
        assertEquals(player.physics.position, Vec3d(0.5, 64.0, 1.5))
    }

    fun `second prediction keeps the first server state and position`() {
        val player = create()
        val session = player.session
        val predictions = session.predictions
        val position = BlockPosition(0, 64, 1)
        session.world[position] = stone(session)
        predictions.predict { predictions.set(position, null) }
        player.forceTeleport(Vec3d(0.5, 64.0, 1.5))
        predictions.predict { predictions.set(position, state(session, "dirt")) }
        val entry = predictions[position]!!
        assertEquals(entry.sequence, 2)
        assertEquals(entry.state, stone(session))
        assertEquals(entry.position, Vec3d(0.5, 64.0, 0.5))
        session.ack(1)
        assertNotNull(predictions[position])
        assertEquals(session.world[position], state(session, "dirt"))
        session.ack(2)
        assertEquals(session.world[position], stone(session))
        assertEquals(player.physics.position, Vec3d(0.5, 64.0, 0.5))
    }

    fun `teleport suppression compares with the acknowledgement`() {
        for ((ack, snapped) in listOf(4 to true, 3 to false)) {
            val player = create()
            val session = player.session
            val predictions = session.predictions
            val position = BlockPosition(0, 64, 1)
            session.world[position] = stone(session)
            predictions.predict { }
            predictions.predict { predictions.set(position, null) }
            predictions.predict { }
            predictions.teleport()
            player.forceTeleport(Vec3d(0.5, 64.0, 1.5))
            session.ack(ack)
            assertEquals(session.world[position], stone(session))
            assertEquals(player.physics.position, if (snapped) Vec3d(0.5, 64.0, 0.5) else Vec3d(0.5, 64.0, 1.5), "ack $ack")
        }
    }

    fun `a server without acknowledgements keeps the prediction until it sends the block`() {
        val session = create().session
        (session.connection as TestNetwork).serverProtocol = 47
        val predictions = session.predictions
        val position = BlockPosition(0, 64, 1)
        predictions.predict { predictions.set(position, stone(session)) }
        session.ack(1)
        assertEquals(session.world[position], stone(session))
        assertNull(predictions[position])
        session.blockUpdate(position, 0)
        assertNull(session.world[position])
    }

    fun `a block an old server already sent replaces the prediction`() {
        val session = create().session
        (session.connection as TestNetwork).serverProtocol = 47
        val predictions = session.predictions
        val position = BlockPosition(0, 64, 1)
        predictions.predict { predictions.set(position, stone(session)) }
        session.blockUpdate(position, session.id("dirt"))
        session.ack(1)
        assertEquals(session.world[position], state(session, "dirt"))
    }

    fun `acknowledgements below and above the pending sequences`() {
        val player = create()
        val session = player.session
        val predictions = session.predictions
        val a = BlockPosition(3, 64, 3)
        val b = BlockPosition(4, 64, 3)
        predictions.predict { predictions.set(a, stone(session)) }
        predictions.predict { predictions.set(b, stone(session)) }
        session.ack(-5)
        assertNotNull(predictions[a])
        assertNotNull(predictions[b])
        session.ack(100)
        assertNull(predictions[a])
        assertNull(predictions[b])
        assertNull(session.world[a])
        assertNull(session.world[b])
    }

    fun `new client level resets the sequence`() {
        val player = create()
        val session = player.session
        session.predictions.predict { }
        session.predictions.teleport()
        session.predictions.reset()
        assertEquals(session.predictions.sequence, 0)
        assertEquals(session.predictions.lastTeleport, -1)
    }

    fun `section update with an unknown state fails at that entry`() {
        val session = create().session
        val update = session.sectionUpdate(0, 4, 0, BlockPosition(1, 0, 1) to session.id("stone"), BlockPosition(2, 0, 1) to UNKNOWN, BlockPosition(3, 0, 1) to session.id("dirt"))
        expectThrows(NullPointerException::class.java) { update.handle(session) }
        assertEquals(session.world[BlockPosition(1, 64, 1)], stone(session))
        assertNull(session.world[BlockPosition(3, 64, 1)])
    }

    fun `section update with an unknown state outside the bounds is skipped`() {
        val session = create().session
        val maxSection = session.world.dimension.maxY shr 4
        session.sectionUpdate(0, maxSection + 1, 0, BlockPosition(2, 0, 1) to UNKNOWN).handle(session)
        val world = session.world
        assertTrue(world.isValidPosition(33552991, 64, 0) && world.isValidPosition(-33552976, 64, 0) && world.isValidPosition(0, 64, 33552991))
        assertFalse(world.isValidPosition(33552992, 64, 0) || world.isValidPosition(-33552977, 64, 0) || world.isValidPosition(0, 64, -33552977))
    }

    fun `unknown state at a pending position fails on the acknowledgement`() {
        val session = create().session
        val position = BlockPosition(1, 64, 1)
        session.world[position] = stone(session)
        session.predictions.predict { session.predictions.set(position, null) }
        session.sectionUpdate(0, 4, 0, BlockPosition(1, 0, 1) to UNKNOWN).handle(session)
        assertNull(session.world[position])
        expectThrows(NullPointerException::class.java) { session.ack(1) }
    }

    fun `known state before the acknowledgement cancels the failure`() {
        val session = create().session
        val position = BlockPosition(1, 64, 1)
        session.world[position] = stone(session)
        session.predictions.predict { session.predictions.set(position, null) }
        session.sectionUpdate(0, 4, 0, BlockPosition(1, 0, 1) to UNKNOWN).handle(session)
        session.blockUpdate(position, session.id("stone"))
        session.ack(1)
        assertEquals(session.world[position], stone(session))
    }

    fun `border clip on the maximum side`() {
        val session = create().session
        session.world.border.center = Vec2d(0.0, 0.0)
        session.world.border.setSize(20.0)
        val hit = session.camera.target.blockRay(Vec3d(9.5, 64.0, 0.5), Vec3d(12.5, 64.0, 0.5), true).target as BlockTarget
        assertEquals(hit.position, Vec3d(10.0 - 0.00000999999974737875, 64.0, 0.5))
        assertEquals(hit.direction, Directions.EAST)
        assertEquals(hit.blockPosition, BlockPosition(9, 64, 0))
        assertFalse(hit.inside)
        assertTrue(hit.worldBorder)
        assertTrue(session.world.border.isInside(hit.blockPosition))
    }

    fun `border clip on a fractional minimum is outside`() {
        val player = create()
        val session = player.session
        session.world.border.center = Vec2d(0.0, 0.0)
        session.world.border.setSize(21.0)
        val hit = session.camera.target.blockRay(Vec3d(-10.0, 64.0, 0.5), Vec3d(-13.0, 64.0, 0.5), true).target as BlockTarget
        assertEquals(hit.position, Vec3d(-10.5, 64.0, 0.5))
        assertEquals(hit.direction, Directions.WEST)
        assertEquals(hit.blockPosition, BlockPosition(-11, 64, 0))
        assertTrue(hit.worldBorder)
        assertFalse(session.world.border.isInside(hit.blockPosition))

        player.hold("stone", EquipmentSlots.OFF_HAND)
        session.camera.target::result.forceSet(hit)
        session.camera.interactions.use.start()
        assertTrue(session.packets().filterNot { it is HotbarSlotC2SP }.isEmpty())
        assertEquals(session.predictions.sequence, 0)

        session.camera.interactions.attack.start()
        assertEquals(session.packets().map { it::class }, listOf(PunchC2SP::class))
        assertEquals(session.camera.interactions.missTime, 10)
    }

    fun `border too narrow to clamp is a packet error`() {
        val narrow = create().session
        narrow::error.forceSet(DataObserver(null))
        narrow.world.border.center = Vec2d(0.0, 0.0)
        narrow.world.border.setSize(0.000005)
        narrow.camera.target.blockRay(Vec3d(0.0, 64.0, 0.0), Vec3d(3.0, 64.0, 0.0), false)
        narrow.camera.target.blockRay(Vec3d(1.0, 64.0, 0.0), Vec3d(3.0, 64.0, 0.0), true)
        assertNull(narrow.error)
        narrow.camera.target.blockRay(Vec3d(0.0, 64.0, 0.0), Vec3d(3.0, 64.0, 0.0), true)
        assertTrue(narrow.error is PacketHandleException)
    }

    fun `removed entity fails the use range test`() {
        val player = create()
        val session = player.session
        val entity = session.entity(AABB(0.0, 65.0, 2.5, 1.0, 66.0, 3.0), Vec3d(0.5, 65.0, 2.75))
        session.camera.target::result.forceSet(EntityTarget(Vec3d(0.5, 65.62, 2.5), 2.0, Directions.NORTH, entity))
        session.camera.interactions.use.start()
        assertTrue(session.packets().any { it is EntityInteractPositionC2SP })
        entity.removed = true
        session.camera.interactions.use.start()
        assertTrue(session.packets().none { it is EntityInteractPositionC2SP })
    }

    fun `spectator use sends one use_item_on`() {
        val player = create(floor = true)
        val session = player.session
        player.testGamemode(Gamemodes.SPECTATOR)
        player.hold("stone")
        player.hold("stone", EquipmentSlots.OFF_HAND)
        session.world[target] = stone(session)
        player.press(Keys.USE)
        val packets = player.clientTick()
        val packet = packets.single() as BlockInteractC2SP
        assertEquals(packet.sequence, 1)
        assertEquals(session.predictions.sequence, 1)
        assertNull(player.swing.active)
    }

    fun `spectator use on block keeps the hand height`() {
        for (infinite in listOf(false, true)) {
            val player = create(floor = true)
            val session = player.session
            player.testGamemode(Gamemodes.SPECTATOR)
            player.abilities = Abilities(invulnerable = true, flying = true, allowFly = true, infiniteMaterials = infinite, mayBuild = false)
            player.hold("stone")
            session.world[target] = stone(session)
            session.camera.target.update()
            session.packets()
            player.hands.height[0] = 1.0f
            session.camera.interactions.use.start()
            assertEquals(session.packets().filterIsInstance<BlockInteractC2SP>().size, 1)
            assertNull(player.swing.active)
            assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
            assertEquals(player.hands.height[0], 1.0f)
        }
    }

    private fun LocalPlayerEntity.place(stack: ItemStack): BlockPosition {
        session.world[target] = stone(session)
        items.inventory[EquipmentSlots.MAIN_HAND] = stack
        press(Keys.USE)
        clientTick()
        return target + Directions.NORTH
    }

    fun `block state component`() {
        val player = create(floor = true)
        val session = player.session
        val stack = ItemStack(item(session, "oak_log"), components = ItemComponents(mapOf(InteractionComponents.BLOCK_STATE to listOf(mapOf("name" to "axis", "value" to "x")))))
        val position = player.place(stack)
        assertEquals(session.world[position], state(session, "oak_log").withProperties(BlockProperties.AXIS to Axes.X))
    }

    private fun PlaySession.remainder(count: Int): ItemStack {
        val bowl = ItemStackTemplate(registries.item.getId(item(this, "bowl")), 1, ItemComponents.EMPTY)
        return ItemStack(item(this, "stone"), count, components = ItemComponents(mapOf(InteractionComponents.USE_REMAINDER to bowl)))
    }

    fun `use remainder replaces an emptied stack`() {
        val player = create(floor = true)
        val session = player.session
        player.place(session.remainder(1))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item, item(session, "bowl"))
    }

    fun `use remainder is not inserted while stack remains`() {
        val player = create(floor = true)
        val session = player.session
        player.place(session.remainder(2))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
        val hotbar = (PlayerInventory.HOTBAR_OFFSET until PlayerInventory.HOTBAR_OFFSET + PlayerInventory.HOTBAR_SLOTS).mapNotNull { player.items.inventory.items[it]?.item }
        assertFalse(item(session, "bowl") in hotbar)
    }

    private companion object {
        const val UNKNOWN = 999999
    }
}
