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

package org.libreblock.gui.rendering.textures.atlas

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.libreblock.data.world.World
import org.libreblock.data.world.time.TickRateManager
import org.libreblock.gui.rendering.system.base.texture.animator.SpriteAnimator
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.protocol.ServerConnection
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.load.ClientLoad
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TeleportAnswers
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP

class AtlasContentsAndAnimationTest {

    @Test
    fun `edge padding repeats border texels across mip levels rule 33`() {
        val level0 = RGBA8Buffer(Vec2i(4, 4)).apply {
            for (y in 0 until 4) for (x in 0 until 4) setRGBA(x, y, x * 50, y * 50, 100, 255)
        }
        val level1 = RGBA8Buffer(Vec2i(2, 2)).apply {
            setRGBA(0, 0, 10, 20, 30, 255)
            setRGBA(1, 0, 40, 50, 60, 255)
            setRGBA(0, 1, 70, 80, 90, 255)
            setRGBA(1, 1, 100, 110, 120, 255)
        }
        val atlas = AtlasBlitter.createAtlasLevels(16, 16, mipLevel = 1)
        AtlasBlitter.blitCell(atlas, arrayOf(level0, level1), destX = 4, destY = 4, frameW = 4, frameH = 4, padding = 2)

        // Level 0: slot at (4,4) size 8x8, padding 2 -> (4,4) and (5,5) repeat sprite (0,0) = (0,0,100,255)
        assertEquals(0, atlas[0].getR(4, 4))
        assertEquals(100, atlas[0].getB(4, 4))
        // Right/bottom padded corner (11,11) repeats sprite (3,3) = (150,150,100,255)
        assertEquals(150, atlas[0].getR(11, 11))
        assertEquals(150, atlas[0].getG(11, 11))

        // Level 1: slot at (2,2) size 4x4, padding 1 -> (2,2) repeats level1 (0,0)=(10,20,30); (5,5) repeats level1 (1,1)=(100,110,120)
        assertEquals(10, atlas[1].getR(2, 2))
        assertEquals(100, atlas[1].getR(5, 5))
    }

    @Test
    fun `non-interpolating sequence redraws only on cell change test vector`() {
        val spec = SpriteAnimationSpec(
            entries = listOf(AnimationFrameEntry(2, 2), AnimationFrameEntry(0, 5), AnimationFrameEntry(1, 2)),
            columns = 1,
            rows = 3,
            interpolate = false,
        )
        val state = SpriteAnimationState(spec)
        assertEquals(2, state.currentCell)
        val redrawSteps = mutableListOf<Int>()
        for (step in 1..9) {
            if (state.step()) redrawSteps += step
        }
        assertEquals(listOf(2, 7, 9), redrawSteps)
        assertEquals(2, state.currentCell)
        assertEquals(0, state.subTick)
    }

    @Test
    fun `interpolating q values test vectors`() {
        val spec3 = SpriteAnimationSpec(
            entries = listOf(AnimationFrameEntry(0, 3), AnimationFrameEntry(1, 3)),
            columns = 1,
            rows = 2,
            interpolate = true,
        )
        val s3 = SpriteAnimationState(spec3)
        assertEquals(0.0f, s3.interpolationFactor)
        assertTrue(s3.step())
        assertEquals(0, s3.entryIndex)
        assertEquals(0.333f, s3.interpolationFactor)
        assertTrue(s3.step())
        assertEquals(0, s3.entryIndex)
        assertEquals(0.666f, s3.interpolationFactor)
        assertTrue(s3.step())
        assertEquals(1, s3.entryIndex)
        assertEquals(0.0f, s3.interpolationFactor)

        val spec4 = SpriteAnimationSpec(
            entries = listOf(AnimationFrameEntry(0, 4), AnimationFrameEntry(1, 4)),
            columns = 1,
            rows = 2,
            interpolate = true,
        )
        val s4 = SpriteAnimationState(spec4)
        assertTrue(s4.step())
        assertEquals(0.25f, s4.interpolationFactor)
    }

    @Test
    fun `interpolated blit blends channels per rule 37`() {
        val sheet = RGBA8Buffer(Vec2i(2, 4)).apply {
            for (y in 0 until 2) for (x in 0 until 2) setRGBA(x, y, 0, 100, 200, 255)
            for (y in 2 until 4) for (x in 0 until 2) setRGBA(x, y, 200, 100, 0, 255)
        }
        val atlas = AtlasBlitter.createAtlasLevels(8, 8, mipLevel = 0)
        AtlasBlitter.blitInterpolated(atlas, arrayOf(sheet), 0, 0, 2, 2, padding = 1, curCol = 0, curRow = 0, nextCol = 0, nextRow = 1, q = 0.25f)
        assertEquals(50, atlas[0].getR(1, 1))
        assertEquals(100, atlas[0].getG(1, 1))
        assertEquals(150, atlas[0].getB(1, 1))
        assertEquals(50, atlas[0].getR(0, 0)) // padded border blended too
    }

    @Test
    fun `atlases step on frames with due ticks while no level or a running level`() {
        assertFalse(SpriteAnimator.steps(0, loaded = false, running = true))
        assertTrue(SpriteAnimator.steps(1, loaded = false, running = false))
        assertTrue(SpriteAnimator.steps(3, loaded = true, running = true))
        assertFalse(SpriteAnimator.steps(3, loaded = true, running = false))
    }

    @Test
    fun `one simulated second steps atlases once per frame with due ticks at 60 and 10 fps`() {
        assertEquals(Second(steps = 20, ticks = 20), second(fps = 60, rate = 20.0f))
        assertEquals(Second(steps = 10, ticks = 20), second(fps = 10, rate = 20.0f))
        assertEquals(Second(steps = 10, ticks = 10), second(fps = 60, rate = 10.0f))
        assertEquals(Second(steps = 10, ticks = 10), second(fps = 10, rate = 10.0f))
        assertEquals(Second(steps = 0, ticks = 20), second(fps = 60, rate = 20.0f, frozen = true))
    }

    private data class Second(val steps: Int, val ticks: Int)

    /** Drives [SessionTicker.frame] over one second of frames at [fps] in a loaded level ticking at [rate], counting the frames that step atlases and the client ticks run. */
    private fun second(fps: Int, rate: Float, frozen: Boolean = false): Second {
        val session = UnsafeUtil.UNSAFE.allocateInstance(PlaySession::class.java) as PlaySession
        val world = UnsafeUtil.UNSAFE.allocateInstance(World::class.java) as World
        val sent = mutableListOf<C2SPacket>()
        PlaySession::world.field.set(session, world)
        PlaySession::connection.field.set(session, PacketSink(sent))
        PlaySession::load.field.set(session, ClientLoad(session))
        World::session.field.set(world, session)
        World::ticks.field.set(world, TickRateManager().apply { state(rate, frozen); tick() })
        world.loaded = true

        val timer = TickTimer.GAME
        val lastField = TickTimer::class.java.getDeclaredField("last").apply { isAccessible = true }
        val residualField = TickTimer::class.java.getDeclaredField("residual").apply { isAccessible = true }
        val previousLast = lastField.getLong(timer)
        val previousResidual = residualField.getFloat(timer)
        val previousFrozen = timer.frozen
        val ticker = SessionTicker(session)
        var steps = 0
        try {
            lastField.setLong(timer, 0L)
            residualField.setFloat(timer, 0.0f)
            for (frame in 1..fps) {
                val now = frame * 1000L / fps
                val ticks = ticker.frame(now) { if (SpriteAnimator.steps(it, world.loaded, world.runsNormally)) steps++ }
                assertNotNull(ticks)
            }
        } finally {
            lastField.setLong(timer, previousLast)
            residualField.setFloat(timer, previousResidual)
            timer.frozen = previousFrozen
        }
        return Second(steps, sent.count { it is ClientTickEndC2SP })
    }

    private class PacketSink(private val sent: MutableList<C2SPacket>) : ServerConnection {
        override val identifier get() = "test"
        override val active get() = true
        override fun connect(session: Session) = Unit
        override fun disconnect() = Unit
        override fun detach() = Unit
        override val teleports = TeleportAnswers(::write)
        override fun write(packet: C2SPacket) {
            sent += packet
        }
    }
}
