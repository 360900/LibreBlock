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

package org.libreblock.gui.rendering.entities.visibility

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.MatrixHandler
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayRenderer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.time.Duration

@Test(groups = ["entities", "rendering"])
class ContentCullingTest {

    /** Looks along positive z. */
    private fun context(fov: Float = 70.0f, context: RenderContext = EntityRendererTestUtil.createContext()): RenderContext {
        val matrix = MatrixHandler.cullingProjection(fov, Vec2f(1920.0f, 1080.0f), 768.0f) * CameraUtil.lookAt(Vec3f.EMPTY, Vec3f(0.0f, 0.0f, 1.0f), Vec3f(0.0f, 1.0f, 0.0f))
        MatrixHandler::class.java.getFieldOrNull("cullingMatrix")!![context.camera.matrix] = matrix._0
        MatrixHandler::class.java.getFieldOrNull("eyePosition")!![context.camera.matrix] = Vec3d.EMPTY._0
        context.camera.frustum.recalculate()
        return context
    }

    private fun at(x: Float, y: Float, z: Float) = MMat4f().apply { translateAssign(Vec3f(x, y, z)) }

    fun `only what is behind or beside the picture is left out`() {
        val context = context()
        assertTrue(ContentCulling.visible(context, at(0.0f, 0.0f, 10.0f).unsafe, 1.0f))
        assertFalse(ContentCulling.visible(context, at(0.0f, 0.0f, -10.0f).unsafe, 1.0f))
        assertFalse(ContentCulling.visible(context, at(60.0f, 0.0f, 10.0f).unsafe, 1.0f))
        assertTrue(ContentCulling.visible(context, at(60.0f, 0.0f, 10.0f).unsafe, 60.0f), "reaches into the picture")
        assertTrue(ContentCulling.visible(context, at(0.0f, 0.0f, -10.0f).apply { scaleAssign(20.0f) }.unsafe, 1.0f), "scaled into the picture")
    }

    /** The outline is some pixels wide, which is more of a block the further away and the wider the view. */
    fun `a glowing display beside the picture keeps its outline`() {
        for (fov in listOf(30.0f, 110.0f)) for (glowing in listOf(false, true)) {
            val entities = EntityRendererTestUtil.create()
            context(fov, entities.context)
            entities.context.font = FontManager(DummyFontType)
            entities.context.font.missingGlyph.unsafeCast<TextureGlyph>().texture.renderData = DummyTextureRenderData
            val renderer = entities.create(TextDisplayEntity).unsafeCast<TextDisplayRenderer>()
            if (glowing) renderer.entity.data[Entity.FLAGS_DATA] = 0x40.toByte()
            val edge = tan(Math.toRadians(fov / 2.0)).toFloat() * 1920.0f / 1080.0f
            val text = renderer.text
            text.updateVisibility(EntityVisibilityLevels.VISIBLE)
            text.set(TextComponent("i"), 200, 0, 0, 0xFF)
            fun drawn(x: Float): Boolean {
                text.transform = at(x, 0.0f, 10.0f).apply { scaleAssign(0.025f) }
                text.update(Duration.ZERO)
                text.compute()
                val drawer = EntityDrawer(entities).also(text::collect)
                drawer.prepare()
                return drawer.size == 1
            }
            assertTrue(drawn(10.0f * edge), "fov $fov")
            assertEquals(drawn(10.0f * edge + 1.5f * (1.0f + edge)), glowing, "fov $fov")
        }
    }

    fun `an unknown size or a broken transform is drawn`() {
        val context = context()
        assertTrue(ContentCulling.visible(context, at(0.0f, 0.0f, -10.0f).unsafe, Float.MAX_VALUE))
        assertTrue(ContentCulling.visible(context, at(0.0f, 0.0f, -10.0f).unsafe, Float.NaN))
        assertTrue(ContentCulling.visible(context, at(Float.NaN, 0.0f, -10.0f).unsafe, 1.0f))
    }

    fun `never leaves out a transform with a point in the picture`() {
        val context = context()
        val random = Random(3)
        fun value(size: Float) = (random.nextFloat() - 0.5f) * 2.0f * size
        var hidden = 0
        repeat(3000) {
            val matrix = at(value(30.0f), value(30.0f), value(30.0f)).apply {
                rotateXAssign(value(3.0f)); rotateYAssign(value(3.0f))
                scaleAssign(Vec3f(value(4.0f), value(4.0f), value(4.0f)))
                rotateZAssign(value(3.0f)) // sheared by the scale before
            }.unsafe
            val points = List(40) { Vec3f(value(1.0f), value(1.0f), value(1.0f)) }
            val radius = points.maxOf { sqrt(it.x * it.x + it.y * it.y + it.z * it.z) }
            if (ContentCulling.visible(context, matrix, radius)) return@repeat
            hidden++
            for (point in points) {
                val drawn = matrix * point
                assertFalse(context.camera.frustum.containsPoint(drawn.x.toDouble(), drawn.y.toDouble(), drawn.z.toDouble()), "$matrix $point")
            }
        }
        assertTrue(hidden > 500, "$hidden")
    }
}
