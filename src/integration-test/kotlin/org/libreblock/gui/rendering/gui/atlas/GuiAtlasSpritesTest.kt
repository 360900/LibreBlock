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

package org.libreblock.gui.rendering.gui.atlas

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.GUI
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.libreblock.test.ITUtil.allocate
import org.testng.annotations.Test

/** HUD, screen and container sprites come from the GUI atlas the packs define, and ids it lacks draw its missing sprite. */
@Test(groups = ["textures"])
class GuiAtlasSpritesTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    fun `built-in sprites resolve through the GUI atlas`() {
        val context = EntityRendererTestUtil.createContext()
        val definition = """{"sources":[{"type":"directory","source":"gui/sprites","prefix":""},{"type":"single","resource":"misc/blue","sprite":"hud/hotbar"},{"type":"filter","pattern":{"path":"^hud/crosshair$"}}]}"""
        context.prepare(mapOf(
            minecraft("textures/misc/blue.png") to png(8, 8, blue),
            minecraft("textures/gui/sprites/hud/hotbar.png") to png(8, 8, red),
            minecraft("textures/gui/sprites/hud/crosshair.png") to png(8, 8, red),
        ), mapOf(GUI.definitionPath to definition.toByteArray()))
        val gui = GUIRenderer::class.java.allocate().apply { this::context.forceSet(context); this::atlas.forceSet(AtlasManager(context)) }
        val atlas = context.textures.atlases!![GUI]!!
        for (path in listOf("hud/hotbar", "hud/crosshair")) HudSprites[gui, path]
        ScreenSprites[gui, "widget/absent"]
        ContainerSprites[gui, "container/slot"]
        context.queue.work()

        val hotbar = HudSprites[gui, "hud/hotbar"]!!
        assertEquals(hotbar.texture.argb(0, 0), blue)
        assertEquals(hotbar.size, Vec2i(182, 22))
        assertSame(HudSprites[gui, "hud/crosshair"]!!.texture.sprite, atlas.missingSprite)
        assertSame(ScreenSprites[gui, "widget/absent"]!!.texture.sprite, atlas.missingSprite)
        assertSame(ContainerSprites[gui, "container/slot"]!!.texture.sprite, atlas.missingSprite)
        assertFalse(ContainerSprites.contains(gui, "hud/crosshair"))
    }
}
