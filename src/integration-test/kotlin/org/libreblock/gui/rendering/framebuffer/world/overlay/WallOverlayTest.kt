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

package org.libreblock.gui.rendering.framebuffer.world.overlay

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.WallOverlay
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

@Test(groups = ["rendering"])
class WallOverlayTest {
    private class Model(val texture: Texture?) : BlockRender {
        override fun getParticleTexture(random: Random?, position: BlockPosition) = texture
        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?) = false
        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Unit
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
    }

    private fun context(session: PlaySession): RenderContext {
        val context = Rendering(RenderEnvironment.from(session)).context
        context.session = session
        context.camera = Camera(context)
        (context.camera.view.view as FirstPersonView).eyePosition = EYE
        return context
    }

    /** Barrier west and stone east of the eye, both in the near plane box and both suffocating; the dirt passed on has no particle sprite. */
    private fun run(barrier: Texture?, stone: Texture?, test: (PlaySession, BlockState, WallOverlay) -> Unit) {
        val session = createSession(1)
        val blocks = listOf("barrier", "stone", "dirt").map { session.registries.block[minecraft(it)]!! }
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("causes_suffocation") to Tag(blocks.toSet())))))
        val states = blocks.map { it.states.default }
        val models = states.map { it.model }
        try {
            states[0].model = Model(barrier)
            states[1].model = Model(stone)
            states[2].model = Model(null)
            session.world[BlockPosition(0, 10, 0)] = states[0]
            session.world[BlockPosition(1, 10, 0)] = states[1]
            test(session, states[2], WallOverlay(context(session)))
        } finally {
            states.forEachIndexed { index, state -> state.model = models[index] }
        }
    }

    private val WallOverlay.sprite get() = WallOverlay::class.java.getDeclaredField("texture").apply { isAccessible = true }.get(this)

    fun `an invisible block does not hide the next view-blocking block`() {
        val stone = DummyTexture()
        run(DummyTexture(), stone) { _, _, overlay ->
            overlay.update()
            assertTrue(overlay.render)
            assertSame(overlay.sprite, stone)
        }
    }

    fun `a block without particle sprite does not keep the previous one`() = run(null, DummyTexture()) { session, dirt, overlay ->
        session.world[BlockPosition(0, 10, 0)] = null
        overlay.update()
        assertTrue(overlay.render)
        session.world[BlockPosition(1, 10, 0)] = dirt
        overlay.update()
        assertFalse(overlay.render)
    }

    private companion object {
        val EYE = Vec3d(1.0, 10.5, 0.5)
    }
}
