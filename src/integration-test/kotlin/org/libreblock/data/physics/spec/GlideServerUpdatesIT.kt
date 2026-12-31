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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.potion.LevitationIT.Companion.applyLevitation
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.armor.extra.ElytraItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.ElytraSound
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP.EntityActions
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.s2c.play.entity.EntityDataS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The flag byte of the server against the glide, swimming and sneaking of the local player, and the keys that start a glide. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class GlideServerUpdatesIT {
    private val jump = PlayerMovementInput(jump = true)
    private val none = PlayerMovementInput()

    private class Wind : AbstractAudioPlayer {
        var started = 0
        override fun play(sound: SoundInstance) {
            if (sound is ElytraSound) started++
        }

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun LocalPlayerEntity.flags(flags: Int) {
        val body = PlayOutByteBuffer(session).apply { writeVarInt(id); writeByte(0); writeVarInt(0); writeByte(flags); writeByte(0xFF) }.toArray()
        EntityDataS2CP(PlayInByteBuffer(body, session)).handle(session)
    }

    private fun LocalPlayerEntity.setup(): LocalPlayerEntity {
        session.registries.entityDataTypes.initialize(listOf("BYTE"))
        id = 0
        equipment[EquipmentSlots.CHEST] = ItemStack(session.registries.item[ElytraItem]!!)
        return this
    }

    private fun falling(input: PlayerMovementInput = none) = world().spawn(y = 200.0, input = input).setup()

    /** Wears an elytra in the air, the glide has started in the last tick. */
    private fun gliding(): Pair<LocalPlayerEntity, Wind> {
        val player = falling()
        val wind = Wind().also { player.session.world.audio = it }
        player.step()
        assertEquals(player.step(jump).starts(), 1)
        assertTrue(player.isFlyingWithElytra)
        assertEquals(wind.started, 1)
        return player to wind
    }

    private fun LocalPlayerEntity.step(input: PlayerMovementInput = this.input): List<C2SPacket> {
        this.input = input
        tick(1)
        return session.packets()
    }

    private fun List<C2SPacket>.actions() = filterIsInstance<EntityActionC2SP>().map { it.action }
    private fun List<C2SPacket>.starts() = actions().count { it == EntityActions.START_ELYTRA_FLYING }

    /** One tick; whether it moved by the normal rules of the air. */
    private fun LocalPlayerEntity.falls(input: PlayerMovementInput = this.input): Boolean {
        val expected = (physics.velocity.y - 0.08) * 0.98
        step(input)
        return Math.abs(physics.velocity.y - expected) < 1.0E-6
    }

    fun `a byte without the glide ends it until one with it arrives`() {
        val (player, wind) = gliding()
        assertFalse(player.falls(none))
        val velocity = player.physics.velocity.unsafe
        player.flags(0x00)
        assertFalse(player.isFlyingWithElytra)
        assertEquals(player.physics.velocity.unsafe, velocity)
        assertEquals(player.pose, Poses.ELYTRA_FLYING)
        assertTrue(player.falls())
        assertEquals(player.pose, Poses.STANDING)
        assertEquals(player.fallFlyTicks, 0)
        repeat(2) { assertTrue(player.falls()) }
        assertFalse(player.isFlyingWithElytra)
        assertEquals(wind.started, 1)
        player.flags(0x80)
        assertEquals(wind.started, 2)
        assertFalse(player.falls())
        assertTrue(player.isFlyingWithElytra)
        assertEquals(player.fallFlyTicks, 1)
        assertEquals(player.pose, Poses.ELYTRA_FLYING)
    }

    fun `both bytes between two ticks change nothing`() {
        val (player, wind) = gliding()
        player.step(none)
        val ticks = player.fallFlyTicks
        player.flags(0x00)
        player.flags(0x80)
        assertFalse(player.falls())
        assertTrue(player.isFlyingWithElytra)
        assertEquals(player.pose, Poses.ELYTRA_FLYING)
        assertEquals(player.fallFlyTicks, ticks + 1)
        assertEquals(wind.started, 1)
    }

    fun `both bytes immediately after starting the glide keep the first wind sound`() {
        val (player, wind) = gliding()
        player.flags(0x00)
        player.flags(0x80)

        assertTrue(player.isFlyingWithElytra)
        assertEquals(wind.started, 1)
    }

    fun `each byte with the glide bit before the next tick starts a wind sound`() {
        val player = falling()
        val wind = Wind().also { player.session.world.audio = it }
        player.step()
        repeat(2) { player.flags(0x80) }
        assertEquals(wind.started, 2)
        player.step()
        player.flags(0x80)
        assertEquals(wind.started, 2)
    }

    fun `one tick without the glide bit starts a second wind sound`() {
        val player = falling()
        val wind = Wind().also { player.session.world.audio = it }
        player.flags(0x80)
        player.step()
        player.flags(0x00)
        player.step()
        player.flags(0x80)
        assertEquals(wind.started, 2)
    }

    fun `a held jump key never glides again`() {
        val (player, _) = gliding()
        player.step()
        player.flags(0x00)
        repeat(20) {
            assertEquals(player.step().starts(), 0)
            assertFalse(player.isFlyingWithElytra)
        }
    }

    fun `a new press glides again with a new command`() {
        val (player, _) = gliding()
        player.step()
        player.flags(0x00)
        assertTrue(player.falls())
        assertEquals(player.step(none).starts(), 0)
        assertEquals(player.step(jump).starts(), 1)
        assertTrue(player.isFlyingWithElytra)
    }

    fun `the first tick without the bit still moves slowly unless the glide restarts in it`() {
        val forward = PlayerMovementInput(forward = true)
        val (player, _) = gliding()
        player.step(none)
        player.flags(0x00)
        player.step(forward)
        assertEquals(player.physics().input.forwards, 0.98f * 0.3f, 1.0E-5f)
        player.step(forward)
        assertEquals(player.physics().input.forwards, 0.98f, 1.0E-5f)

        val (again, _) = gliding()
        again.step(none)
        again.flags(0x00)
        assertEquals(again.step(PlayerMovementInput(forward = true, jump = true)).starts(), 1)
        assertEquals(again.physics().input.forwards, 0.98f, 1.0E-5f)
    }

    fun `a byte that ends only the sprint keeps it off for the rest of the glide`() {
        val held = PlayerMovementInput(forward = true, sprint = true)
        val player = falling(held)
        player.step()
        assertTrue(player.isSprinting)
        player.step(PlayerMovementInput(forward = true, sprint = true, jump = true))
        assertTrue(player.isFlyingWithElytra)
        assertTrue(player.isSprinting)
        player.step(held)
        player.flags(0x80)
        assertEquals(player.step().actions(), listOf(EntityActions.STOP_SPRINTING))
        repeat(20) {
            assertTrue(player.step().actions().isEmpty())
            assertTrue(player.isFlyingWithElytra)
            assertFalse(player.isSprinting)
        }
    }

    fun `a byte that ends sprint and glide lets the sprint restart in the second tick`() {
        val held = PlayerMovementInput(forward = true, sprint = true)
        val player = falling(held)
        player.step()
        player.step(PlayerMovementInput(forward = true, sprint = true, jump = true))
        player.step(held)
        player.flags(0x00)
        assertEquals(player.step().actions(), listOf(EntityActions.STOP_SPRINTING))
        assertFalse(player.isSprinting)
        assertEquals(player.step().actions(), listOf(EntityActions.START_SPRINTING))
        assertTrue(player.isSprinting)
    }

    fun `the sneak bit of the server changes nothing`() {
        val forward = PlayerMovementInput(forward = true)
        val (plain, sneaking) = List(2) { world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = forward).setup() }
        repeat(5) {
            sneaking.flags(0x02)
            plain.step()
            sneaking.step()
            assertEquals(sneaking.physics.position, plain.physics.position)
            assertEquals(sneaking.pose, Poses.STANDING)
            assertFalse(sneaking.isSneaking)
        }
    }

    private fun swimming(input: PlayerMovementInput): LocalPlayerEntity {
        val session = world()
        session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(8, 72, 8), session.state("water"))
        val player = session.spawn(y = 66.0, input = PlayerMovementInput(forward = true, sprint = true)).setup()
        player.tick(4)
        assertTrue(player.isSprinting)
        assertTrue(player.isSwimming)
        player.step(input)
        assertTrue(player.isSwimming)
        return player
    }

    fun `swimming is worked out anew after a byte without it`() {
        val player = swimming(PlayerMovementInput(forward = true))
        player.flags(0x08)
        assertFalse(player.isSwimming)
        player.step()
        assertTrue(player.isSwimming)
    }

    fun `a byte without sprint and swimming stops swimming for one tick`() {
        val player = swimming(PlayerMovementInput(forward = true, sprint = true))
        player.flags(0x00)
        player.step()
        assertFalse(player.isSwimming)
        assertTrue(player.isSprinting)
        player.step()
        assertTrue(player.isSwimming)
    }

    fun `swimming set by the server on land ends in the next tick`() {
        val player = world().spawn(onGround = true).setup()
        player.flags(0x10)
        assertTrue(player.isSwimming)
        player.step()
        assertFalse(player.isSwimming)
    }

    private fun standing(): LocalPlayerEntity {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true).setup()
        player.step()
        return player
    }

    fun `the jump key held since the jump starts no glide`() {
        val player = standing()
        repeat(40) {
            assertEquals(player.step(jump).starts(), 0)
            assertFalse(player.isFlyingWithElytra)
        }
    }

    fun `the earliest glide is two ticks after the jump and its command comes before the position`() {
        val player = standing()
        assertEquals(player.step(jump).starts(), 0)
        assertFalse(player.physics.onGround)
        assertEquals(player.step(none).starts(), 0)
        assertTrue(player.physics.velocity.y > 0.0)
        val packets = player.step(jump)
        assertTrue(player.isFlyingWithElytra)
        val start = packets.indexOfFirst { it is EntityActionC2SP && it.action == EntityActions.START_ELYTRA_FLYING }
        val position = packets.indexOfFirst { it is PositionC2SP || it is PositionRotationC2SP }
        assertTrue(start in 0 until position, "$packets")
    }

    fun `a press on the ground at an edge jumps and one in the next tick glides`() {
        for (late in listOf(false, true)) {
            val session = world(floor = null)
            session[0, 63, 0] = session.state("stone")
            val player = session.spawn(z = 1.25, velocity = Vec3d(0.0, -0.0784, 0.2), onGround = true).setup()
            player.step()
            assertTrue(player.physics.onGround)
            assertTrue(player.physics.position.z > 1.3)
            if (late) {
                player.step()
                assertFalse(player.physics.onGround)
            }
            assertEquals(player.step(jump).starts(), if (late) 1 else 0)
            assertEquals(player.isFlyingWithElytra, late)
            assertEquals(player.physics.velocity.y > 0.0, !late)
        }
    }

    fun `a press in water or without a glider is used up`() {
        val session = world()
        session.world.fill(BlockPosition(-3, 64, -3), BlockPosition(3, 70, 3), session.state("water"))
        val swimmer = session.spawn(y = 66.0).setup()
        swimmer.step()
        assertEquals(swimmer.step(jump).starts(), 0)
        swimmer.forceTeleport(Vec3d(0.5, 200.0, 0.5))
        repeat(5) { assertEquals(swimmer.step().starts(), 0) }
        swimmer.step(none)
        assertEquals(swimmer.step(jump).starts(), 1)

        val bare = falling()
        val glider = bare.equipment[EquipmentSlots.CHEST]!!
        bare.equipment.remove(EquipmentSlots.CHEST)
        bare.step()
        assertEquals(bare.step(jump).starts(), 0)
        bare.equipment[EquipmentSlots.CHEST] = glider
        repeat(5) { assertEquals(bare.step().starts(), 0) }
        bare.step(none)
        assertEquals(bare.step(jump).starts(), 1)
    }

    fun `landing, water, levitation and a lost glider keep the bit`() {
        val landed = standing()
        landed.flags(0x80)
        repeat(5) { landed.step() }
        assertTrue(landed.isFlyingWithElytra)
        assertTrue(landed.physics.onGround)

        val session = world()
        session.world.fill(BlockPosition(-3, 64, -3), BlockPosition(3, 70, 3), session.state("water"))
        val wet = session.spawn(y = 66.0).setup()
        wet.flags(0x80)
        repeat(5) { wet.step() }
        assertTrue(wet.isFlyingWithElytra)

        val (levitating, _) = gliding()
        levitating.applyLevitation(1)
        levitating.step(none)
        assertTrue(levitating.isFlyingWithElytra)

        val (bare, _) = gliding()
        bare.equipment.remove(EquipmentSlots.CHEST)
        bare.step(none)
        assertTrue(bare.isFlyingWithElytra)
    }

    fun `the second press of the flight toggle starts no glide`() {
        val player = falling()
        player.abilities = player.abilities.copy(allowFly = true)
        player.step()
        assertEquals(player.step(jump).starts(), 1)
        assertFalse(player.abilities.flying)
        player.flags(0x00)
        player.step(none)
        assertEquals(player.step(jump).starts(), 0)
        assertTrue(player.abilities.flying)
        assertFalse(player.isFlyingWithElytra)
    }

    fun `an automatic jump counts as a held key in the next tick`() {
        val player = standing()
        player.physics().autoJumpRequest = true
        assertEquals(player.step(none).starts(), 0)
        assertFalse(player.physics.onGround)
        assertEquals(player.step(jump).starts(), 0)
        player.step(none)
        assertEquals(player.step(jump).starts(), 1)
    }

    /** Keys, then packets, then the ticks of the same frame: a packet that holds up a due tick must not cost it its keys. */
    fun `a press is read by the tick a packet held up`() {
        val player = falling()
        player.step()
        val session = player.session
        session.world.loaded = true
        val ticker = SessionTicker(session)
        val read = ArrayList<Boolean>()
        ticker += Runnable { player.tick(1); read += player.isFlyingWithElytra }
        TickTimer.GAME.restart(1000L)
        player.pressed = none
        assertEquals(ticker.frame(1050L), 1)

        heldByPacket(ticker) {
            player.pressed = jump
            assertNull(ticker.frame(1110L))
            player.pressed = none
            assertNull(ticker.frame(1120L))
        }
        session.packets()
        assertEquals(ticker.frame(1130L), 1)
        assertTrue(read.last())
        assertEquals(session.packets().starts(), 1)

        assertEquals(ticker.frame(1180L), 1)
        assertFalse(player.physics().keys.jump)
    }

    private fun heldByPacket(ticker: SessionTicker, block: () -> Unit) {
        val holding = CountDownLatch(1)
        val release = CountDownLatch(1)
        val packet = Thread { ticker.exclusive { holding.countDown(); release.await(10, TimeUnit.SECONDS) } }.apply { start() }
        try {
            assertTrue(holding.await(10, TimeUnit.SECONDS))
            block()
        } finally {
            release.countDown()
            packet.join(10_000L)
        }
    }

    private fun frameInput(moves: () -> Boolean = { true }, test: (LocalPlayerEntity, SessionTicker, List<Boolean>) -> Unit) {
        val player = falling()
        player.step()
        val session = player.session
        session.world.loaded = true
        val readings = mutableListOf<Boolean>()
        val ticker = SessionTicker(session)
        ticker += Runnable {
            if (!moves()) return@Runnable
            player.tick(1)
            readings += player.physics().keys.jump
        }
        val previous = ticker.timer.paused
        try {
            ticker.timer.paused = false
            ticker.timer.restart(1000L)
            test(player, ticker, readings)
        } finally {
            ticker.timer.paused = previous
        }
    }

    fun `a frame blocked while paused cannot supply input after resuming`() = frameInput { player, ticker, readings ->
        ticker.timer.paused = true
        heldByPacket(ticker) {
            player.pressed = jump
            assertNull(ticker.frame(1050L))
        }
        assertTrue(readings.isEmpty())
        player.pressed = none
        ticker.timer.paused = false
        assertEquals(ticker.frame(1050L), 1)
        assertEquals(readings, listOf(false))
        assertEquals(player.session.packets().starts(), 0)
    }

    fun `a slower tick rate can leave a recovered frame with no tick for the held jump`() = frameInput { player, ticker, readings ->
        heldByPacket(ticker) {
            player.pressed = jump
            assertNull(ticker.frame(1050L))
            player.session.world.ticks.state(10.0f, false)
        }
        player.pressed = none
        assertEquals(ticker.frame(1050L), 0)
        assertTrue(readings.isEmpty())
        assertEquals(ticker.frame(1100L), 1)
        assertEquals(ticker.frame(1200L), 1)
        assertEquals(readings, listOf(true, false))
        assertEquals(player.session.packets().starts(), 1)
    }

    fun `a tick without movement uses up its reading`() {
        var moves = false
        frameInput({ moves }) { player, ticker, readings ->
            heldByPacket(ticker) {
                player.pressed = jump
                assertNull(ticker.frame(1050L))
            }
            player.pressed = none
            assertEquals(ticker.frame(1050L), 1)
            moves = true
            assertEquals(ticker.frame(1100L), 1)
            assertEquals(readings, listOf(false))
        }
    }

    fun `a slower tick rate reads held input in order across catch up frames`() = frameInput { player, ticker, readings ->
        heldByPacket(ticker) {
            for ((time, input) in listOf(1050L to none, 1100L to none, 1150L to jump, 1200L to none)) {
                player.pressed = input
                assertNull(ticker.frame(time))
            }
            player.session.world.ticks.state(10.0f, false)
        }
        assertEquals(ticker.frame(1200L), 2)
        assertEquals(readings, listOf(false, false))
        assertEquals(ticker.frame(1300L), 1)
        assertEquals(ticker.frame(1400L), 1)
        assertEquals(readings, listOf(false, false, true, false))
        assertEquals(player.session.packets().starts(), 1)
    }

    fun `a press between two due ticks is not kept`() {
        val player = falling()
        player.pressed = jump
        player.holdKeys(0)
        player.pressed = none
        assertEquals(player.readKeys(), none)
        player.pressed = jump
        player.holdKeys(1)
        player.dropKeys()
        player.pressed = none
        assertEquals(player.readKeys(), none)
    }
}
