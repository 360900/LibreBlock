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


package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.arm.HeldItemShader
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.gui.hud.TotemActivation
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.models.item.BakedItemModel
import org.libreblock.gui.rendering.models.item.ItemDefinition
import org.libreblock.gui.rendering.models.item.ItemModelNode
import org.libreblock.gui.rendering.models.item.ItemModels
import org.libreblock.gui.rendering.models.item.ItemQuad
import org.libreblock.gui.rendering.models.item.ItemTransform
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.post.PostEffectManager
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class TotemOverlayDrawTest {
    private val item = object : Item(minecraft("test")) {}

    private fun context() = EntityRendererTestUtil.createContext().apply {
        this::thread.forceSet(Thread.currentThread())
        this::window.forceSet(DummyWindow(this).apply { size = Vec2i(1920, 1080) })
        val post = PostEffectManager(this)
        val world = WorldFramebuffer::class.java.allocate().apply { framebuffer = DummyFramebuffer() }
        this::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply { this::world.forceSet(world); this::post.forceSet(post) })

        val texture = DummyTexture()
        val east = ItemQuad(floatArrayOf(1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.0f), FloatArray(8), Directions.EAST, texture = texture)
        val node = ItemModelNode.Model(item.identifier, emptyList(), ItemTransform.IDENTITY).apply { baked = BakedItemModel(listOf(east), null, GUILights.FRONT, texture) }
        @Suppress("UNCHECKED_CAST")
        val definitions = ItemModels::class.java.getDeclaredField("definitions").apply { isAccessible = true }.get(models.item.models) as MutableMap<ResourceLocation, ItemDefinition>
        definitions[item.identifier] = ItemDefinition(node)
        session!!.player.totemActivation.activate(ItemStack(item), 0.0f, 0.0f, remainingTicks = 20)
    }

    private fun RenderContext.draw(overlay: TotemOverlay, drawn: (HeldItemShader, DummyVertexBuffer) -> Unit) {
        val system = system as DummyRenderSystem
        var draws = 0
        system.onDraw = { draws++; drawn(system.shader.shader as HeldItemShader, it as DummyVertexBuffer) }
        overlay.draw()
        assertEquals(draws, 1)
    }

    private fun matrix(partial: Float): Mat4f = TotemActivation.matrix(TotemActivation.computeTransform(20, partial, 0.0f, 0.0f, 1920.0f, 1080.0f))

    fun `animation holds only once the level stops running`() {
        val context = context()
        val world = context.session!!.world
        val overlay = TotemOverlay(context)
        fun assertPartial(expected: Float) {
            TickTimer.GAME.frozen = !world.runsNormally
            context.draw(overlay) { shader, _ -> assertEquals(shader.matrix, matrix(expected)) }
        }
        TickTimer.GAME.withResidual(0.25f) {
            val live = TickTimer.GAME.residual
            assertPartial(live)
            world.ticks.state(20.0f, true)
            assertPartial(live)
            world.ticks.tick()
            assertPartial(1.0f)
            world.ticks.step(1)
            assertPartial(1.0f)
            world.ticks.tick()
            assertEquals(world.ticks.steps, 0)
            assertPartial(live)
            world.ticks.tick()
            assertPartial(1.0f)
        }
    }

    fun `faces are shaded by their normal with the 3d item lights`() {
        val context = context()
        context.draw(TotemOverlay(context)) { shader, buffer ->
            val stride = BlockMeshBuilder.BlockMeshStruct.floats
            assertEquals(List(4) { buffer.data[it * stride + 5].toRawBits() and 0xFFFFFF }, List(4) { 0xFFFFFF })
            assertTrue(shader.diffuse)
            assertEquals(shader.lights, CardinalLights.ITEMS)
            assertEquals(context.system.settings, ItemFeature.settings(translucent = true, culled = false))
            assertTrue("ITEM_DIFFUSE" in shader.native.defines)
            assertEquals(shader.native.defines["ALPHA_CUTOUT"], "0.1f")
        }
        fun assertLight(actual: Vec3f, expected: Vec3f) {
            assertEquals(actual.x, expected.x, 1.0e-5f)
            assertEquals(actual.y, expected.y, 1.0e-5f)
            assertEquals(actual.z, expected.z, 1.0e-5f)
        }
        assertLight(CardinalLights.ITEMS.light0, Vec3f(-0.93344f, -0.26270f, -0.24430f))
        assertLight(CardinalLights.ITEMS.light1, Vec3f(-0.10357f, -0.97661f, 0.18845f))
    }
}
