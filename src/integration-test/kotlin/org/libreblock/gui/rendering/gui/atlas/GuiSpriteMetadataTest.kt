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
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.ResourceFilter
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.atlas.textures.AtlasTextureManager
import org.libreblock.gui.rendering.gui.widgets.GuiSpriteScaling
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.test.ITUtil.allocate
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** rendering/textures rules 13, 14, 41, 54, 56 and data/resource-packs rules 31 and 32 through the GUI atlas loader. */
@Test(groups = ["atlas", "gui"])
class GuiSpriteMetadataTest {
    private val file = minecraft("textures/gui/sprites/widget/button.png")
    private val meta = minecraft("textures/gui/sprites/widget/button.png.mcmeta")
    private val slice = """{"gui":{"scaling":{"type":"nine_slice","width":8,"height":8,"border":1}}}"""
    private val nineSlice = GuiSpriteScaling.NineSlice(8, 8, 1, 1, 1, 1)

    private fun png(rgb: Int, height: Int = 8): ByteArray {
        val image = BufferedImage(8, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until 8) image.setRGB(x, y, rgb or 0xFF000000.toInt())
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun memory(vararg files: Pair<String, Any>) = MemoryAssetsManager().apply {
        for ((path, data) in files) if (data is String) push(minecraft(path), data) else push(minecraft(path), data as ByteArray)
    }

    private fun session(vararg managers: AssetsManager) = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { for (manager in managers) this += manager }

    private fun pack(assets: AssetsManager, filter: ResourceFilter? = null) = Pack("file/upper", "upper", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackMetadata("upper", PackSources.VANILLA_METADATA.range, filter = filter)) {
        AssetsManagerPackResources(assets)
    }

    private fun load(assets: SessionAssetsManager, texture: String = "minecraft:gui/sprites/widget/button", end: List<Int> = listOf(8, 8)): AtlasElement {
        val context = RenderContext::class.java.allocate()
        context.environment = RenderEnvironment(createProfiles(), assets, null)
        return AtlasLoader(context) { assets }.loadElement(mapOf("texture" to texture, "resolution" to listOf(8, 8), "end" to end))!!.load(AtlasTextureManager(context))
    }

    private val AtlasElement.buffer get() = texture.loader.unsafeCast<MemoryLoader>().loader()

    private fun AtlasElement.rgb(x: Int, y: Int) = buffer.getRGBA(x, y).rgb

    private fun AtlasElement.assertMissing() {
        assertEquals(scaling, GuiSpriteScaling.Stretch)
        assertEquals(buffer.size, Vec2i(16, 16))
        assertEquals(rgb(0, 0), 0x000000)
        assertEquals(rgb(8, 0), 0xF800F8)
    }

    fun `a texture that left with its pack before it is read has no element`() {
        val name = minecraft("test")
        val panorama = "textures/gui/title/background/panorama_0.png"
        val lower = memory("textures/gui/menu_background.png" to png(0x24538B))
        val stack = PackStackAssetsManager(lower, listOf(PackSources.vanilla { AssetsManagerPackResources(lower) }, pack(memory(panorama to png(0x24538B))))).also { it.load() }
        val assets = session(stack)
        val context = RenderContext::class.java.allocate()
        context.environment = RenderEnvironment(createProfiles(), assets, null)
        val loader = AtlasLoader(context) { assets }
        loader.load(name, listOf("menu_background", "title/background/panorama_0").associateWith { mapOf("0" to mapOf("texture" to "minecraft:gui/$it", "resolution" to listOf(1, 1))) })
        stack.reload(emptyList())
        val warnings = LogCapture.warnings("Missing GUI texture") {
            val atlas = loader.prepare().first.getValue(name)
            assertNotNull(atlas["menu_background"])
            assertNull(atlas["title/background/panorama_0"])
        }
        assertEquals(warnings, emptyList<String>())
    }

    fun `metadata in a higher layer applies to a lower PNG`() {
        val assets = session(PriorityAssetsManager(memory(meta.path to slice), memory(file.path to png(0x24538B))))
        assertEquals(load(assets).scaling, nineSlice)
    }

    fun `a standalone texture reads only the texture section of its metadata`() {
        val inventory = "textures/gui/container/inventory.png"
        val stray = listOf(
            """{"animation":{"frametime":"3"}}""",
            """{"gui":{"scaling":{"type":"nine_slice","height":8,"border":1}}}""",
            """{"animation":{"frametime":3},"gui":{"scaling":{"type":"tile","width":4,"height":4}},"texture":{"blur":true}}""",
        )
        for (json in stray) {
            load(session(memory(inventory to png(0x24538B, 16), "$inventory.mcmeta" to json)), "minecraft:gui/container/inventory").let {
                assertEquals(it.scaling, GuiSpriteScaling.Stretch)
                assertNull(it.frameTime)
                assertEquals(it.buffer.size, Vec2i(8, 16))
                assertEquals(it.rgb(0, 15), 0x24538B)
            }
        }
        for (invalid in listOf("{", """{"texture":{"blur":1}}""")) {
            load(session(memory(inventory to png(0x24538B), "$inventory.mcmeta" to invalid)), "minecraft:gui/container/inventory").assertMissing()
        }
    }

    fun `legacy atlas standalone textures use their metadata sampler`() {
        val inventory = "textures/gui/container/inventory.png"
        val assets = session(memory(
            inventory to png(0x24538B, 16),
            "$inventory.mcmeta" to """{"texture":{"blur":true,"clamp":true}}""",
        ))
        assertEquals(load(assets, "minecraft:gui/container/inventory").texture.sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.CLAMP))

        val spriteAssets = session(memory(
            file.path to png(0x24538B),
            meta.path to """{"texture":{"blur":true,"clamp":true}}""",
        ))
        assertEquals(load(spriteAssets).texture.sampler, TextureSampler.GUI)

        val missing = session(memory(
            inventory to png(0x24538B),
            "$inventory.mcmeta" to "{",
        ))
        assertEquals(load(missing, "minecraft:gui/container/inventory").texture.sampler, TextureSampler.STANDALONE)
    }

    fun `a replacement PNG ignores metadata below it and filters hide metadata`() {
        val base = memory(file.path to png(0x24538B), meta.path to slice)
        val vanilla = PackSources.vanilla { AssetsManagerPackResources(base) }
        val stack = PackStackAssetsManager(base, listOf(vanilla, pack(memory(file.path to png(0x007871)))))
        val assets = session(stack).apply { packs = stack; load() }
        load(assets).let {
            assertEquals(it.scaling, GuiSpriteScaling.Stretch)
            assertEquals(it.rgb(0, 0), 0x007871)
        }

        stack.reload(listOf(vanilla, pack(memory(meta.path to slice.replace("\"border\":1", "\"border\":2")))))
        assertEquals(load(assets).scaling, GuiSpriteScaling.NineSlice(8, 8, 2, 2, 2, 2))

        stack.reload(listOf(vanilla, pack(memory(), ResourceFilter(listOf(null to Regex("\\.mcmeta$"))))))
        load(assets).let {
            assertEquals(it.scaling, GuiSpriteScaling.Stretch)
            assertEquals(it.rgb(0, 0), 0x24538B)
        }
    }

    fun `invalid metadata yields the missing sprite`() {
        for (invalid in listOf("{", """{"gui":{"scaling":{"type":"nine_slice","height":8,"border":1}}}""", """{"animation":{"frametime":"3"}}""")) {
            val assets = session(memory(file.path to png(0x24538B), meta.path to invalid))
            load(assets).assertMissing()
            load(assets, end = listOf(4, 8)).assertMissing()
        }
        val assets = session(memory(file.path to png(0x24538B), meta.path to slice))
        load(assets, end = listOf(4, 8)).let {
            assertEquals(it.scaling, GuiSpriteScaling.Stretch)
            assertEquals(it.buffer.size, Vec2i(4, 8))
            assertEquals(it.rgb(0, 0), 0x24538B)
        }
    }

    fun `animation frame time comes from metadata at or above the PNG`() {
        val lower = memory(file.path to png(0x24538B, 16), meta.path to """{"animation":{"frametime":3}}""")
        val upper = MemoryAssetsManager()
        val assets = session(PriorityAssetsManager(upper, lower))
        assertEquals(load(assets).frameTime, 3)
        upper.push(file, png(0x007871, 16))
        assertNull(load(assets).frameTime)
        upper.push(meta, """{"animation":{}}""")
        assertEquals(load(assets).frameTime, 1)
    }
}
