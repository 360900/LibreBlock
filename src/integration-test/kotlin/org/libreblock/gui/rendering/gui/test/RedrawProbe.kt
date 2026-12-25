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

package org.libreblock.gui.rendering.gui.test

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue

/** Draws frames of [element] and tells whether a frame drew it again or showed the kept drawing. */
class RedrawProbe(val element: Element) {
    private val gui = element.guiRenderer

    fun frame(): Boolean {
        (element as? AsyncDrawable)?.drawAsync()
        val before = element.cache.revision
        element.render(Vec2f.EMPTY, GuiMeshCache(gui.context, gui.halfSize), null)
        return element.cache.revision != before
    }

    /** Draws until nothing is new, and then keeps it. */
    fun settle(name: String = "the start") {
        frame()
        assertFalse(frame(), "drawn again without a reason after $name")
    }

    /** The next frame after [change] draws the element again, and what it then keeps is what a new drawing shows. */
    fun redraws(name: String, change: () -> Unit) {
        change()
        assertTrue(frame(), "$name shows")
        val fresh = GuiMeshCache(gui.context, gui.halfSize)
        element.forceRender(Vec2f.EMPTY, fresh, null)
        assertEquals(GuiCacheCheck.difference(element.cache.data.toArray(), fresh.data.toArray()), -1, name)
        assertFalse(frame(), "drawn again without a reason after $name")
    }

    /** What every element depends on: the size and scale of the GUI, the language and fonts, the textures of the packs. */
    fun redrawsForEnvironment() {
        redraws("the GUI scale") { gui.resize(gui.scaledSize / 2.0f) }
        redraws("the language or font") { gui.context.fontRevision++ }
        redraws("the packs") { REFRESH.invoke(gui.context.textures.static) }
    }

    companion object {
        private val REFRESH = StaticTextureArray::class.java.getDeclaredMethod("refreshShaders").apply { isAccessible = true }

        fun GUIRenderer.resize(size: Vec2f) {
            this::scaledSize.forceSet(DataObserver(size))
            this::halfSize.forceSet((size / 2.0f)._0)
        }
    }
}
