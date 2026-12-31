/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.gui.atlas.Atlas
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.AttackIndicator
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The crosshair attack indicator keeps drawing while the 3D debug crosshair replaces the 2D crosshair. */
@Test(groups = ["gui", "hud"])
class CrosshairAttackIndicatorTest {
    private class Hud {
        val gui = GuiRenderTestUtil.create(createSession(), Vec2f(960.0f, 540.0f))

        init {
            gui.context.textures.atlases = null
            gui.context::models.forceSet(ModelLoader(gui.context))
            gui.context::tints.forceSet(TintManager(gui.context))
            gui.context.camera = Camera(gui.context)
            HudSprites.register(gui.atlas)
            gui.atlas.load()
            separate()
        }

        /** The tests have no HUD sprites, so each name gets its own column of one dummy texture. */
        private fun separate() {
            val names = HudSprites::class.java.getDeclaredField("SPRITES").apply { isAccessible = true }.get(HudSprites) as Map<*, *>
            val texture = DummyTexture()
            val elements = names.keys.withIndex().associate { (index, name) -> name to AtlasElement(texture, Vec2f(index, 0), Vec2f(index + 1, 1), Vec2i(9, 9), null, null) }
            Atlas::class.java.getDeclaredField("elements").apply { isAccessible = true }.set(gui.atlas[HudSprites.ATLAS]!!, elements)
        }

        fun element() = CrosshairHUDElement(gui)
    }

    private fun apply(element: CrosshairHUDElement, indicator: AttackIndicator, progress: Int, crosshair3d: Boolean) {
        val type = Class.forName("org.libreblock.gui.rendering.gui.hud.elements.other.CrosshairHUDElement\$State")
        val state = type.declaredConstructors.single { it.parameterCount == 3 }.apply { isAccessible = true }.newInstance(indicator, progress, crosshair3d)
        CrosshairHUDElement::class.java.getDeclaredField("state").apply { isAccessible = true }.set(element, state)
        CrosshairHUDElement::class.java.getDeclaredField("reapply").apply { isAccessible = true }.setBoolean(element, false)
        CrosshairHUDElement::class.java.getDeclaredMethod("apply").apply { isAccessible = true }.invoke(element)
    }

    private fun quads(element: CrosshairHUDElement): Int {
        val mesh = CrosshairHUDElement::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(element) as Mesh? ?: return 0
        val buffer = mesh.buffer as DummyVertexBuffer
        return buffer.data.size / (4 * buffer.struct.floats)
    }

    fun `the full indicator still draws with the 3d crosshair`() {
        val element = Hud().element()
        apply(element, AttackIndicator.FULL, 0, crosshair3d = true)
        assertEquals(quads(element), 1)
    }

    fun `the progress indicator still draws with the 3d crosshair without the 2d crosshair`() {
        val element = Hud().element()
        apply(element, AttackIndicator.PROGRESS, 8, crosshair3d = true)
        assertEquals(quads(element), 2)
    }

    fun `the 3d crosshair alone builds no 2d mesh`() {
        val element = Hud().element()
        apply(element, AttackIndicator.NONE, 0, crosshair3d = true)
        assertEquals(quads(element), 0)
    }

    fun `the 2d crosshair and its full indicator draw together`() {
        val element = Hud().element()
        apply(element, AttackIndicator.FULL, 0, crosshair3d = false)
        assertEquals(quads(element), 2)
    }
}
