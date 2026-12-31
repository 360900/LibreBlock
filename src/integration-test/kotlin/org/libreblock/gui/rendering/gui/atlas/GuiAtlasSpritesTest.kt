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
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ObjectComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookSprites
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.ServerListSprites
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.draw
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.GUI
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.ref.Reference
import java.lang.ref.WeakReference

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
    }

    private val animation = """{"animation":{"frametime":1}}""".toByteArray()

    private fun sheets(vararg paths: String) = paths.flatMap { listOf(minecraft("textures/gui/sprites/$it.png") to png(8, 16, red, blue), minecraft("textures/gui/sprites/$it.png.mcmeta") to animation) }.toMap()

    private fun widgets(gui: GUIRenderer) = listOf(
        gui.atlas[ButtonElement.ATLAS]!!["normal"]!!,
        RecipeBookSprites[gui, "recipe_book/tab"]!!,
        ServerListSprites[gui, "server_list/join"]!!,
        DialogSprites[gui, "widget/checkbox"]!!,
        EditScreenSprites[gui, "page_forward"]!!,
    )

    private fun load(gui: GUIRenderer) {
        gui::atlas.forceSet(AtlasManager(gui.context))
        gui.atlas.load(ButtonElement.ATLAS, mapOf("normal" to mapOf("0" to mapOf("texture" to "minecraft:gui/sprites/widget/button", "resolution" to listOf(200, 20)))))
        RecipeBookSprites.register(gui.atlas)
        ServerListSprites.register(gui.atlas)
        DialogSprites.register(gui.atlas)
        EditScreenSprites.register(gui.atlas)
        gui.atlas.load()
        gui.context.upload()
    }

    fun `widget sprites show the current frame, also while only the menus are drawn`() {
        for (menu in listOf(false, true)) {
            val context = EntityRendererTestUtil.createContext()
            context.prepare(emptyMap(), sheets("widget/button", "recipe_book/tab", "server_list/join", "widget/checkbox", "widget/page_forward"))
            if (menu) context.textures.atlases = null
            val gui = GUIRenderer::class.java.allocate().apply { this::context.forceSet(context) }
            load(gui)
            for ((ticks, color) in listOf(0 to red, 1 to blue, 1 to red)) {
                context.textures.static.animator.tick(ticks)
                for (sprite in widgets(gui)) {
                    assertEquals(sprite.texture.size, Vec2i(8, 8))
                    assertEquals(sprite.texture.argb(0, 0), color)
                }
            }
            assertEquals(widgets(gui)[0].size, Vec2i(200, 20))
        }
    }

    fun `widget sprites follow the atlas definition`() {
        val context = EntityRendererTestUtil.createContext()
        val definition = """{"sources":[{"type":"single","resource":"misc/blue","sprite":"recipe_book/tab"},{"type":"filter","pattern":{"path":"^widget/button$"}}]}"""
        context.prepare(mapOf(minecraft("textures/misc/blue.png") to png(8, 8, blue)), sheets("widget/button") + (GUI.definitionPath to definition.toByteArray()))
        val gui = GUIRenderer::class.java.allocate().apply { this::context.forceSet(context) }
        load(gui)
        assertEquals(RecipeBookSprites[gui, "recipe_book/tab"]!!.texture.argb(0, 0), blue)
        assertSame(gui.atlas[ButtonElement.ATLAS]!!["normal"]!!.texture.sprite, context.textures.atlases!![GUI]!!.missingSprite)
        assertNull(ServerListSprites[gui, "server_list/join"])
    }

    /** The title and joins read the atlas on a worker, so the render thread must not read or decode anything any more. */
    fun `a prepared atlas is handed over without its assets`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(emptyMap(), sheets("widget/button"))
        val static = context.textures.static
        val animated = static.animator.size
        val atlas = AtlasManager(context)
        atlas.load(ButtonElement.ATLAS, mapOf("normal" to mapOf("0" to mapOf("texture" to "minecraft:gui/sprites/widget/button", "resolution" to listOf(200, 20)))))
        atlas.prepare()
        assertNull(atlas.getOrNull(ButtonElement.ATLAS))
        assertEquals(static.animator.size, animated)

        context.environment = context.environment.copy(assets = SessionAssetsManager(context.environment.assets.properties))
        atlas.load()
        context.upload()
        val button = atlas[ButtonElement.ATLAS]!!["normal"]!!.texture
        assertEquals(button.argb(0, 0), red)
        assertEquals(static.animator.size, animated + 1)
        static.animator.tick(1)
        assertEquals(button.argb(0, 0), blue)
    }

    fun `widgets keep their files when the menu atlas can not be built`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(emptyMap(), mapOf(
            minecraft("textures/gui/sprites/widget/button.png") to png(8, 8, blue),
            minecraft("textures/gui/sprites/widget/bad.png") to png(8, 24, red),
            minecraft("textures/gui/sprites/widget/bad.png.mcmeta") to """{"animation":{"frames":[0]}}""".toByteArray(),
        ), atlases = false)
        val gui = GUIRenderer::class.java.allocate().apply { this::context.forceSet(context) }
        load(gui)
        assertEquals(gui.atlas[ButtonElement.ATLAS]!!["normal"]!!.texture.argb(0, 0), blue)
    }

    /** The images of the sprites are what takes the memory, and a sprite refers to its own without the atlas. */
    private fun assertFreed(action: (RenderContext) -> Unit) {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(emptyMap(), sheets("hud/hotbar"))
        val gui = GUIRenderer::class.java.allocate().apply { this::context.forceSet(context) }
        val text = ObjectCodePointRenderer.Provider(context)
        val glyph = ObjectComponent.AtlasSprite(GUI.atlasId, minecraft("hud/hotbar"))
        fun kept(): List<WeakReference<out Any>> {
            val atlases = context.textures.atlases!!
            val texture = GuiAtlasSprites[gui, minecraft("hud/hotbar")]!!.texture
            context.queue.work() // uploads it
            val sprite = texture.sprite!!
            assertSame(text[glyph].draw().sprite, sprite)
            return listOf(atlases, sprite, sprite.mipChain[0]).map { WeakReference(it) }
        }
        val kept = kept()
        action(context)
        text.sync() // as every frame does

        for (attempt in 0 until 50) {
            if (kept.all { it.get() == null }) break
            System.gc()
            Thread.sleep(10)
        }
        assertEquals(kept.map { it.get() }, listOf(null, null, null))
        Reference.reachabilityFence(text)
        Reference.reachabilityFence(gui)
    }

    fun `the images of a left session are not kept for its sprites`() = assertFreed { context ->
        context.textures.static.unloadSession()
        context.textures.atlases = null
        assertNull(GuiAtlasSprites[GUIRenderer::class.java.allocate().apply { this::context.forceSet(context) }, minecraft("hud/hotbar")])
    }

    /** Its layer is given to the next texture, which it would show from then on. */
    fun `a sprite kept over the end of its session is not uploaded any more`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(emptyMap(), sheets("hud/hotbar", "hud/crosshair"))
        val gui = GUIRenderer::class.java.allocate().apply { this::context.forceSet(context) }
        val static = context.textures.static
        val atlases = context.textures.atlases
        val kept = GuiAtlasSprites[gui, minecraft("hud/hotbar")]!!.texture
        context.queue.work()
        assertTrue(kept.uploaded)

        static.unloadSession()
        context.textures.atlases = null
        assertFalse(kept.uploaded)
        context.textures.atlases = TextureAtlasRegistry(atlases!!.atlases, atlases.assets)
        val next = GuiAtlasSprites[gui, minecraft("hud/crosshair")]!!.texture
        context.queue.work()
        assertTrue(next.uploaded)
        assertEquals(next.shaderId, kept.shaderId) // the layer is in use again
        assertFalse(kept.uploaded)

        val again = GuiAtlasSprites[gui, minecraft("hud/hotbar")]!!.texture
        context.queue.work()
        assertNotSame(again, kept)
        assertTrue(again.uploaded)
        assertNotEquals(again.shaderId, next.shaderId)
    }

    fun `the images before a reload are not kept for its sprites`() = assertFreed { context -> context.reloadTextures() }

    /** A server can name as many as it likes. */
    fun `sprites that are missing share one glyph and one element`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(emptyMap(), sheets("hud/hotbar"))
        val gui = GUIRenderer::class.java.allocate().apply { this::context.forceSet(context) }
        val text = ObjectCodePointRenderer.Provider(context)
        fun glyph(path: String) = text[ObjectComponent.AtlasSprite(GUI.atlasId, minecraft(path))]
        val glyph = glyph("missing/0")
        val element = GuiAtlasSprites[gui, minecraft("missing/0")]
        for (index in 1..1000) {
            assertSame(glyph("missing/$index"), glyph)
            assertSame(GuiAtlasSprites[gui, minecraft("missing/$index")], element)
        }
        assertNotSame(glyph("hud/hotbar"), glyph)
        assertSame(glyph("hud/hotbar"), glyph("hud/hotbar"))
        val atlases = context.textures.atlases!!
        val kept = atlases.javaClass.getDeclaredField("kept").apply { isAccessible = true }.get(atlases) as Map<*, *>
        assertEquals(kept.values.map { (it as Map<*, *>).size }.sorted(), listOf(1, 2))
    }
}
