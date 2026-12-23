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

package org.libreblock.gui.rendering.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.advancements.Advancement
import org.libreblock.advancements.AdvancementDisplay
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.DirectoryPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/** The tiled tab background is a standalone texture (rendering/textures 39, 52 to 54; ui/advancements-stats 11). */
@Test(groups = ["gui"])
class AdvancementBackgroundTest {

    private class Fixture {
        init {
            LibreBlockSIT.setup()
        }

        private val gui = GuiRenderTestUtil.create(Vec2f(960, 540))
        val context = gui.context
        val packs = PackStackAssetsManager(PriorityAssetsManager(), emptyList())
        lateinit var screen: AdvancementsScreen

        init {
            val session = SessionTestUtil.createSession()
            session.assets += packs
            session.assets.packs = packs
            context.session = session
            context.environment = RenderEnvironment.from(session)
            context.profile = session.profiles.rendering
            context::window.forceSet(DummyWindow(context))
            val display = AdvancementDisplay(ChatComponent.of("T"), ChatComponent.of("D"), ItemStackTemplate(Int.MAX_VALUE, 1, ItemComponents.EMPTY), AdvancementFrames.TASK, ResourceLocation("mod", "bg/sky"), Vec2f.EMPTY, hidden = true)
            session.advancements.update(true, listOf(ResourceLocation("mod", "root") to Advancement(null, display, emptySet(), emptyList())), emptySet(), emptyMap(), false)
        }

        fun open() {
            screen = AdvancementsScreen(gui)
            screen.onOpen()
        }

        fun reload(vararg paths: Path) {
            packs.reload(paths.map { path ->
                val name = path.fileName.toString()
                Pack(name, name, PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { DirectoryPackResources(path) }
            })
            context.reloadTextures()
        }

        fun draw(): List<Tile> {
            val tiles = mutableListOf<Tile>()
            screen.render(Vec2f.EMPTY, object : GuiVertexConsumer by DummyComponentConsumer() {
                override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
                    if (texture is DynamicTexture) tiles += Tile(texture, texture.shaderId)
                }
            }, null)
            return tiles
        }

        /** The loaded background, after its first draw started the load. */
        fun texture(): DynamicTexture {
            draw()
            val texture = draw().firstOrNull()?.texture ?: loading() ?: throw AssertionError("No background requested")
            val loaded = CountDownLatch(1)
            texture.addListener { loaded.countDown(); true }
            if (texture.state == DynamicTextureState.LOADING) assertTrue(loaded.await(10, TimeUnit.SECONDS))
            return texture
        }

        private fun loading() = context.textures.dynamic[KEY to context.environment.assets]

        fun rgb(x: Int = 0, y: Int = 0): Int {
            val texture = texture()
            val tiles = draw()
            assertEquals(tiles.size, 128)
            assertEquals(tiles.map { it.texture }.toSet(), setOf(texture))
            return texture.data!!.buffer.getRGBA(x, y).rgb
        }
    }

    private class Tile(val texture: DynamicTexture, val id: Int)

    private fun image(pack: Path, width: Int = 16, height: Int = 16, color: (Int, Int) -> Int) {
        val file = pack.resolve(FILE)
        Files.createDirectories(file.parent)
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, color(x, y))
        ImageIO.write(image, "png", file.toFile())
    }

    private fun temp(test: (Path) -> Unit) {
        val root = Files.createTempDirectory("libreblock-advancements")
        try {
            test(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    fun `an open and a reopened screen follow the winning pack`() = temp { root ->
        val a = root.resolve("a")
        val b = root.resolve("b")
        image(a) { _, _ -> RED }
        image(b) { _, _ -> BLUE }
        val live = Fixture()
        live.reload(a)
        live.open()
        assertEquals(live.rgb(), RED)
        val retained = live.texture()

        live.reload(a, b)
        assertEquals(live.rgb(), BLUE)

        val cold = Fixture()
        cold.reload(a, b)
        cold.open()
        assertEquals(cold.rgb(), BLUE)

        live.screen.onClose()
        live.open()
        assertEquals(live.rgb(), BLUE)

        image(b) { _, _ -> GREEN }
        live.context.reloadTextures()
        assertEquals(live.rgb(), GREEN)

        Files.delete(b.resolve(FILE))
        live.reload(b)
        assertEquals(live.rgb(8, 0), MAGENTA)
        assertEquals(live.texture().shaderId and ShaderTextureIds.HANDLE_MASK, ShaderTextureIds.SINGLE_LEVEL)

        image(b) { _, _ -> BLUE }
        repeat(20) {
            live.reload(a, b)
            assertEquals(live.rgb(), BLUE)
        }
        assertSame(live.texture(), retained)
        assertEquals(live.context.textures.dynamic.size, 1)
        assertEquals(live.context.textures.dynamic.capacity, 1)
    }

    fun `a missing file draws the missing image`() = temp { root ->
        val live = Fixture()
        live.reload(Files.createDirectories(root.resolve("empty")))
        live.open()
        assertEquals(live.rgb(0, 0), BLACK)
        assertEquals(live.rgb(8, 0), MAGENTA)
        assertEquals(live.texture().data!!.collect().size, 1)
        assertEquals(live.draw().map { it.id and ShaderTextureIds.HANDLE_MASK }.toSet(), setOf(ShaderTextureIds.SINGLE_LEVEL))
    }

    fun `metadata sets the sampler without changing the tiles`() = temp { root ->
        val pixels = root.resolve("pixels")
        val meta = pixels.resolve("$FILE.mcmeta")
        image(pixels, 6, 10) { x, y -> if ((x + y) % 2 == 0) RED else BLUE }
        val live = Fixture()
        live.reload(pixels)
        live.open()
        live.rgb()
        val repeat = live.draw()
        Files.writeString(meta, """{"texture":{"blur":true,"clamp":true}}""")
        live.context.reloadTextures()
        live.rgb()
        val clamp = live.draw()
        Files.writeString(meta, """{"texture":{"blur":true}}""")
        live.context.reloadTextures()
        live.rgb()
        val blur = live.draw()

        assertEquals(listOf(repeat, clamp, blur).map { tiles -> tiles.map { it.id and ShaderTextureIds.HANDLE_MASK }.toSet() }, listOf(ShaderTextureIds.WRAP, ShaderTextureIds.LINEAR or ShaderTextureIds.CLAMP, ShaderTextureIds.LINEAR or ShaderTextureIds.WRAP).map { setOf(it or ShaderTextureIds.SINGLE_LEVEL) })
        assertEquals(listOf(repeat, clamp, blur).map { tiles -> tiles.map { ShaderTextureIds.layer(it.id) }.toSet() }, List(3) { setOf(0) })
    }

    fun `invalid metadata fails a reload and keeps the previous image`() = temp { root ->
        val pixels = root.resolve("pixels")
        image(pixels) { _, _ -> RED }
        val live = Fixture()
        live.reload(pixels)
        live.open()
        assertEquals(live.rgb(), RED)
        val meta = pixels.resolve("$FILE.mcmeta")
        Files.writeString(meta, """{"texture":{"blur":"yes"}}""")
        image(pixels) { _, _ -> BLUE }
        expectThrows(Exception::class.java) { live.context.reloadTextures() }
        assertEquals(live.rgb(), RED)
        Files.delete(meta)
        live.context.reloadTextures()
        assertEquals(live.rgb(), BLUE)
    }

    private companion object {
        const val FILE = "assets/mod/textures/bg/sky.png"
        const val KEY = "advancement_background:mod:textures/bg/sky.png"
        const val RED = 0xFF0000
        const val GREEN = 0x00FF00
        const val BLUE = 0x0000FF
        const val BLACK = 0x000000
        const val MAGENTA = 0xF800F8
    }
}
