/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.data.world.chunk.light

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.biomes.TestBiomes
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.DIMENSION
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.state
import org.libreblock.data.world.particle.ExplosionParticles
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.light.ChunkLightS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** protocol/light-delivery 13–15, two-column seam. P is in A, Q in B; light bit 5 covers both cells. */
@Test(groups = ["light", "chunk-format"])
class LightDeliveryTest {
    private val p = BlockPosition(15, 8, 8)
    private val q = BlockPosition(16, 8, 8)
    private val omitted = ByteArray(6)
    private val emptyBlock = bytes("00 00 00 01 20 00 00")

    private fun blockLayer(position: BlockPosition, level: Int): ByteArray {
        val index = position.inSectionPosition.index
        val data = ByteArray(LightData.ARRAY_SIZE)
        data[index / 2] = (level shl (4 * (index and 1))).toByte()
        return bytes("00 01 20 00 00 00 01 80 10") + data
    }

    private data class Published(val p: Int, val q: Int, val aLit: Boolean = true, val bLit: Boolean = true)

    /**
     * Sample at the same prepare stage as ChunkRenderer.prepareDrawAsync, then at draw, post-draw and return
     * (world/client-chunks 6.8, other/client-lifecycle-telemetry 12).
     */
    private inner class Seam : WorldRenderer, AsyncRenderer {
        val world = LightEngineTestUtil.world()
        private val session = world.session
        override val context = Rendering(RenderEnvironment.from(session)).context
        override val layers = LayerSettings()
        private val loop = RenderLoop(context, exitOnSessionEnd = false)
        private val samples = linkedMapOf<String, Published>()

        init {
            session.registries.biome.add(0, TestBiomes.TEST1)
            world.create()
            context.system.init()
            context.framebuffer.init()
            context.framebuffer.world.framebuffer = DummyFramebuffer()
            context.session = session
            context.camera = Camera(context)
            context.input.initPlay()
            context.renderer.register(this)
            val latch = SimpleLatch(1)
            context.renderer.init(latch)
            latch.dec()
            latch.await()
        }

        fun published() = Published(world.getLight(p).block, world.getLight(q).block, world.light.isLit(0, 0), world.light.isLit(1, 0))

        fun state(value: PlaySessionStates) {
            session.state = value
        }

        fun loaded(value: Boolean) {
            world.loaded = value
        }

        override fun prepareDrawAsync() {
            samples["prepare"] = published()
        }

        override fun registerLayers() {
            layers.register(OpaqueLayer, null, { samples["draw"] = published() })
        }

        override fun postDraw() {
            samples["postDraw"] = published()
            context.state = RenderingStates.QUITTING
        }

        fun frame(expected: Published, drawn: Boolean = true) {
            samples.clear()
            context.state = RenderingStates.RUNNING
            Rendering.runInContext(context) { loop.startLoop() }
            samples["end"] = published()
            val phases = if (drawn) listOf("prepare", "draw", "postDraw", "end") else listOf("prepare", "postDraw", "end")
            assertEquals(samples, phases.associateWith { expected }, "Expected $expected throughout frame: $samples")
        }

        private fun packet(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(session).apply(write).toArray(), session)

        /** One non-empty section: stone up to y=9, power at x=14, air at P and Q. Palette indices 0 air, 1 stone, 2 power. */
        fun darkChunk(x: Int, z: Int = 0) {
            val sections = PlayOutByteBuffer(session).apply {
                // Empty sections have two zero counts and two single-value palettes (air and test biome).
                repeat(-DIMENSION.minSection) { writeLong(0L) }
                writeShort(10 * 256 - 1)
                writeShort(0)
                writeByte(4)
                writeVarInt(3)
                writeVarInt(0)
                writeVarInt(session.registries.blockState.getId(state("stone")))
                writeVarInt(session.registries.blockState.getId(state("redstone_block")))
                // Each long is one row of 16 cells, starting at x=0 in the low nibble.
                for (y in 0..15) for (row in 0..15) {
                    writeLong(when {
                        y >= 10 -> 0L
                        y == 8 && row == 8 && x == 0 -> 0x0211111111111111L
                        y == 8 && row == 8 -> 0x1111111111111110L
                        else -> 0x1111111111111111L
                    })
                }
                writeShort(0) // single biome
                repeat(DIMENSION.maxSection) { writeLong(0L) }
            }
            ChunkS2CP(packet {
                writeInt(x)
                writeInt(z)
                writeVarInt(0)
                writeByteArray(sections.toArray())
                writeVarInt(0)
                // protocol/chunk-format 7: sections -1..1 dark, except sky above the roof.
                writeBareByteArray(bytes("01 60 00 01 10 01 70 02"))
                writeByteArray(ByteArray(LightData.ARRAY_SIZE) { if (it < 10 * 128) 0 else -1 })
                writeByteArray(ByteArray(LightData.ARRAY_SIZE) { -1 })
                writeVarInt(0)
            }).handle(session)
        }

        fun lamp() {
            val lamp = state("redstone_lamp").withProperties(BlockProperties.LIT to true)
            BlockS2CP(packet {
                writeBlockPosition(p)
                writeVarInt(session.registries.blockState.getId(lamp))
            }).handle(session)
            assertEquals(world[p], lamp)
        }

        fun update(x: Int, light: ByteArray = omitted) {
            ChunkLightS2CP(packet {
                writeVarInt(x)
                writeVarInt(0)
                writeBareByteArray(light)
            }).handle(session)
        }
    }

    /** light/engine 2–4: only the first column uses its own pending layer to create storage. */
    fun `fresh columns keep the wave only in the first full layer`() {
        for (first in 0..1) with(Seam()) {
            // With a frame already rendered, an intervening world tick must leave both tasks for the next frame.
            frame(Published(0, 0, aLit = false, bLit = false))
            darkChunk(first)
            darkChunk(1 - first)
            lamp()
            world::explosions.forceSet(ExplosionParticles())
            world.tick()
            assertEquals(published(), Published(0, 0, aLit = false, bLit = false))
            frame(if (first == 0) Published(15, 0) else Published(0, 14))
        }
    }

    /** protocol/light-delivery 13–15, both interior: an ordinary lamp write crosses the seam without a light packet. */
    fun `a settled seam lights both sides on the frame of the block change`() {
        with(Seam()) {
            darkChunk(0)
            darkChunk(1)
            frame(Published(0, 0))
            lamp()
            assertEquals(published(), Published(0, 0))
            frame(Published(15, 14))
        }
    }

    /** protocol/light-delivery 15: a later standalone layer does not relight its neighbour. */
    fun `already stored sections lose both writes then only B gets a later update`() {
        with(Seam()) {
            darkChunk(0, 1)
            frame(Published(0, 0, aLit = false, bLit = false))
            darkChunk(0)
            darkChunk(1)
            lamp()
            assertEquals(published(), Published(0, 0, aLit = false, bLit = false))
            frame(Published(0, 0))

            update(1, blockLayer(q, 14))
            assertEquals(published(), Published(0, 0))
            frame(Published(0, 14))
            frame(Published(0, 14))
        }
    }

    /** protocol/light-delivery 14 and light/engine 5: enablement at check time, with no replay. */
    fun `the tenth task can enable the lamp for this check but the eleventh is too late`() {
        for (ahead in listOf(0, 9, 10)) with(Seam()) {
            darkChunk(1)
            frame(Published(0, 0, aLit = false))
            repeat(ahead) { update(2 + it) }
            darkChunk(0)
            lamp()
            if (ahead < 10) {
                frame(Published(0, 14))
            } else {
                frame(Published(0, 0, aLit = false))
                frame(Published(0, 0))
                update(0, blockLayer(p, 15))
                frame(Published(15, 0))
            }
        }
    }

    /** protocol/chunk-format 8.8: exactly 99 tasks at 999, all at 1000, once per frame. */
    fun `the backlog cutoff determines which layers reach this draw`() {
        with(Seam()) {
            darkChunk(0)
            darkChunk(1)
            frame(Published(0, 0))
            repeat(98) { update(2) }
            update(0, blockLayer(p, 9))
            update(0, blockLayer(p, 3))
            repeat(899) { update(2) }
            frame(Published(9, 0))

            repeat(99) { update(2) } // 900 still queued
            update(1, blockLayer(q, 14))
            frame(Published(3, 14))
        }
    }

    /** The lighting step waits for a loaded level, not for the player to finish spawning. */
    fun `lighting step waits for level load but not for spawning`() {
        with(Seam()) {
            darkChunk(0)
            darkChunk(1)
            frame(Published(0, 0))
            update(0, blockLayer(p, 9))
            state(PlaySessionStates.SPAWNING)
            frame(Published(9, 0))
            state(PlaySessionStates.PLAYING)
            frame(Published(9, 0))

            update(1, blockLayer(q, 14))
            loaded(false)
            frame(Published(9, 0), drawn = false)
            loaded(true)
            frame(Published(9, 14))
        }
    }

    /** protocol/light-delivery, pending 9 vector; protocol/chunk-format 7 steps 2–5. */
    fun `omission keeps a pending layer while explicit zero replaces it`() {
        with(Seam()) {
            darkChunk(0)
            darkChunk(1)
            frame(Published(0, 0))
            update(0, blockLayer(p, 9))
            update(0, omitted)
            update(1, blockLayer(q, 9))
            update(1, emptyBlock)
            assertEquals(published(), Published(0, 0))
            frame(Published(9, 0))

            update(0, blockLayer(p, 0))
            assertEquals(published(), Published(9, 0))
            frame(Published(0, 0))
        }
    }
}
