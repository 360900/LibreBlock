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

package org.libreblock.gui.rendering.gui.hud.elements.effects

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["gui", "hud"])
class EffectsElementTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val file = minecraft("textures/mob_effect/speed.png")

    private fun gui(files: Map<ResourceLocation, ByteArray>): GUIRenderer {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(emptyMap(), files)
        return GuiRenderTestUtil.create(Vec2f(960, 540)).apply { this::context.forceSet(context) }
    }

    /** The one 18 by 18 icon [draw] draws once its sprite is uploaded; it shows its whole texture. */
    private fun icon(gui: GUIRenderer, draw: (RecordingGuiConsumer) -> Unit): Texture {
        draw(RecordingGuiConsumer())
        gui.context.queue.work()
        val quad = RecordingGuiConsumer().also(draw).quads.single { it.end - it.start == Vec2f(18, 18) }
        assertEquals(quad.uvStart, Vec2f.EMPTY)
        assertEquals(quad.uvEnd, Vec2f.ONE)
        return quad.texture as Texture
    }

    fun `an icon of a high resolution pack is drawn whole and follows a reload`() {
        val files = mutableMapOf(file to png(36, 36, red))
        val gui = gui(files)
        gui.context.requireSession().player.effects += StatusEffectInstance(MovementEffect.Speed, 0, 1000.ticks)
        val element = EffectsElement(gui)
        val draw = { consumer: RecordingGuiConsumer -> element.forceRender(Vec2f.EMPTY, consumer, null) }
        val first = icon(gui, draw)
        assertEquals(first.size, Vec2i(36, 36))
        assertEquals(first.argb(35, 35), red)

        files[file] = png(18, 18, blue)
        gui.context.reloadTextures()
        assertEquals(icon(gui, draw).argb(0, 0), blue)
    }

    fun `an animated icon shows its current frame`() {
        val gui = gui(mapOf(file to png(18, 36, red, blue), minecraft("textures/mob_effect/speed.png.mcmeta") to """{"animation":{"frametime":1}}""".toByteArray()))
        val draw = { consumer: RecordingGuiConsumer -> HudCanvas(gui, Vec2f.EMPTY, consumer, null).effectIcon(minecraft("speed"), 7, 7) }
        assertEquals(icon(gui, draw).size, Vec2i(18, 18))
        for ((ticks, color) in listOf(0 to red, 1 to blue, 1 to red)) {
            gui.context.textures.static.animator.tick(ticks)
            assertEquals(icon(gui, draw).argb(0, 0), color)
        }
    }
}
