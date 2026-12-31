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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.WallOverlay
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.shader.pack.PackBackendFake
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.PackBatch
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.math.tan

@Test(groups = ["rendering"])
class ScreenEffectProjectionTest {

    private fun context() = EntityRendererTestUtil.createContext().apply {
        this::window.forceSet(DummyWindow().apply { size = Vec2i(1920, 1080) })
        requireSession().player.startInit()
        this::tints.forceSet(TintManager(this))
        prepare(mapOf(), mapOf(minecraft("textures/block/fire_1.png") to png(16, 16, 0xFFFF0000.toInt())))
    }

    /** The drawn corners stay those of the 70 degree HUD projection whatever the world projection is. */
    private fun RenderContext.assertCorners(overlay: Overlay, points: List<FloatArray>) {
        val scale = 1.0f / tan(Math.toRadians(35.0)).toFloat()
        val expected = points.map { (x, y, z) -> Vec2f(x / -z * scale / (1920.0f / 1080.0f), y / -z * scale) }
        val matrix = camera.matrix
        try {
            for (fov in floatArrayOf(110.0f, 30.0f)) {
                matrix::projectionMatrix.forceSet(matrix.perspective(fov)._0)
                val drawn = mutableListOf<Vec2f>()
                (system as DummyRenderSystem).onDraw = { buffer ->
                    val data = (buffer as DummyVertexBuffer).data
                    val stride = SimpleTextureMeshBuilder.SimpleTextureMeshStruct.floats
                    for (vertex in points.indices) drawn += Vec2f(data[vertex * stride], data[vertex * stride + 1])
                }
                overlay.draw()
                assertEquals(drawn.size, expected.size)
                for ((index, corner) in drawn.withIndex()) {
                    assertEquals(corner.x, expected[index].x, 1.0e-4f)
                    assertEquals(corner.y, expected[index].y, 1.0e-4f)
                }
            }
        } finally {
            overlay.unload()
        }
    }

    fun `fire keeps its size under the hud projection`() {
        val context = context()
        val overlay = FireOverlay(context)
        context.upload()
        context.assertCorners(overlay, HudSpec.fireQuad(1.0f) + HudSpec.fireQuad(-1.0f))
    }

    fun `block overlay quad lies under the hud projection`() {
        val context = context()
        val overlay = WallOverlay(context)
        WallOverlay::class.java.getDeclaredField("texture").apply { isAccessible = true }.set(overlay, DummyTexture())
        context.assertCorners(overlay, listOf(floatArrayOf(-1.0f, -1.0f, -0.5f), floatArrayOf(-1.0f, 1.0f, -0.5f), floatArrayOf(1.0f, 1.0f, -0.5f), floatArrayOf(1.0f, -1.0f, -0.5f)))
    }

    fun `screen effects drawn by the client's own shader leave their vertices in the screen batch`() {
        val context = context()
        val fire = FireOverlay(context)
        val wall = WallOverlay(context).apply {
            WallOverlay::class.java.getDeclaredField("texture").apply { isAccessible = true }.set(this, DummyTexture())
        }
        context.upload()
        val backend = PackBackendFake().apply { batch = PackBatch.INTERFACE }
        context.packEffects = PackEffects(backend, context.packFrame(backend)) { null }
        try {
            fire.draw()
            wall.draw()
            val stride = PackShaderFamilies.TEXTURE_COLOR.stride
            assertEquals(backend.skipped, listOf(Triple(PackBatch.SCREEN, 8, stride), Triple(PackBatch.SCREEN, 4, stride)))
        } finally {
            fire.unload()
            wall.unload()
            context.packEffects = null
        }
    }
}
