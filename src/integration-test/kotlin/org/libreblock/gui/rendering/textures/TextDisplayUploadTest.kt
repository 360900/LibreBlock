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
package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ObjectComponent
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.textures.TextureTestUtil.draw
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.BLOCKS
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration

@Test(groups = ["textures"])
class TextDisplayUploadTest {
    /** rendering/text rule 47: a cached display draws an object glyph once its texture is uploaded, without rebuilding every frame while it waits. */
    fun `a text display draws a glyph once its texture is uploaded`() = display(missing = false)

    /** rendering/textures rules 2 and 43: the missing sprite is drawn until a reload supplies the id, then the new sprite once uploaded. */
    fun `a text display draws a sprite a reload supplies`() = display(missing = true)

    private fun display(missing: Boolean) {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        context::thread.forceSet(Thread.currentThread())
        val source = """{"sources":[{"type":"single","resource":"item/icon","sprite":"block/alias"}]}""".toByteArray()
        val upper = if (missing) mutableMapOf() else mutableMapOf(BLOCKS.definitionPath to source)
        context.prepare(mapOf(minecraft("textures/item/icon.png") to png(8, 8, 0xFF0000FF.toInt())), upper)
        context.font = FontManager().apply { objects = ObjectCodePointRenderer.Provider(context)::get }
        val id = ObjectComponent.AtlasSprite(BLOCKS.atlasId, minecraft("block/alias"))
        val text = ObjectComponent(id, id.fallback)
        val display = (entities.create(TextDisplayEntity) as TextDisplayRenderer).text
        display.updateVisibility(EntityVisibilityLevels.VISIBLE)
        display.transform = MMat4f()
        display.set(text, 100, 0, 0x66000000, 255)
        val system = context.system as DummyRenderSystem
        val drawn = mutableListOf<DummyVertexBuffer>()
        system.onDraw = { drawn += it as DummyVertexBuffer }
        fun frame(): DummyVertexBuffer {
            drawn.clear()
            display.update(Duration.ZERO)
            display.prepare()
            display.draw()
            return drawn.single()
        }
        try {
            if (missing) {
                val first = frame()
                assertEquals(first.data.size, 2 * 4 * first.struct.floats)
                assertSame(context.font.getObject(id).draw(), context.textures.debugTexture)
                upper[BLOCKS.definitionPath] = source
                context.reloadTextures()
            }
            val background = frame()
            val quad = 4 * background.struct.floats
            assertTrue(TextLayout.pending(text, context.font))
            assertEquals(background.data.size, quad)
            assertSame(frame(), background)

            context.queue.work()
            val complete = frame()
            assertEquals(complete.data.size, 2 * quad)
            assertSame(context.font.getObject(id).draw().sprite, context.textures.atlases!![BLOCKS]!![id.sprite])
            assertSame(frame(), complete)
        } finally {
            system.onDraw = null
            display.unload()
            entities.queue.work()
        }
    }
}
