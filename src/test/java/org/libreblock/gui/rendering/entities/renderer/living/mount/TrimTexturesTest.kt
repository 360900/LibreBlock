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

package org.libreblock.gui.rendering.entities.renderer.living.mount

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.PalettedSheets
import org.libreblock.gui.rendering.textures.atlas.encodePng
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

class TrimTexturesTest {

    @Test
    fun `a missing base image cannot be read`() {
        assertNull(TrimTextures.image(PriorityAssetsManager(), minecraft("textures/trims/entity/humanoid/absent.png"), minecraft("trims/color_palettes/absent")))
    }

    private class Files(private val files: Map<ResourceLocation, () -> InputStream>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path]?.invoke()
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in files) this else null
    }

    private fun bytes(data: ByteArray): () -> InputStream = { ByteArrayInputStream(data) }

    private val unreadable: () -> InputStream = {
        object : InputStream() {
            override fun read(): Int = throw IOException("read failed")
        }
    }

    private val base = minecraft("textures/trims/entity/humanoid/base.png")
    private val meta = minecraft("textures/trims/entity/humanoid/base.png.mcmeta")
    private val trim = minecraft("trims/color_palettes/gold")
    private val png = bytes(encodePng(2, 1) { x, _ -> if (x == 0) 0xFF102030.toInt() else 0xFF405060.toInt() })
    private val paletteMeta = bytes("""{"palette":{"base_palette":"trims/color_palettes/trim_palette"}}""".toByteArray())

    private fun image(vararg files: Pair<ResourceLocation, () -> InputStream>) = TrimTextures.image(Files(mapOf(*files)), base, trim)

    @Test
    fun `an undecodable base image cannot be read`() {
        assertNull(image(base to bytes(byteArrayOf(1, 2, 3))))
    }

    @Test
    fun `a base image whose stream fails cannot be read`() {
        assertNull(image(base to unreadable))
    }

    @Test
    fun `a base image whose metadata stream fails cannot be read`() {
        assertNull(image(base to png, meta to unreadable))
    }

    @Test
    fun `malformed palette metadata cannot be read`() {
        assertNull(image(base to png, meta to bytes("{".toByteArray())))
        assertNull(image(base to png, meta to bytes("""{"palette":{"base_palette":5}}""".toByteArray())))
    }

    @Test
    fun `a malformed palette cannot be read`() {
        assertNull(image(base to png, meta to paletteMeta, TrimTextures.palette(minecraft("trims/color_palettes/trim_palette")) to bytes(byteArrayOf(1, 2, 3)), TrimTextures.palette(trim) to png))
        assertNull(image(base to png, meta to paletteMeta, TrimTextures.palette(minecraft("trims/color_palettes/trim_palette")) to png, TrimTextures.palette(trim) to bytes(byteArrayOf(1, 2, 3))))
    }

    @Test
    fun `a palette whose stream fails cannot be read`() {
        assertNull(image(base to png, meta to paletteMeta, TrimTextures.palette(minecraft("trims/color_palettes/trim_palette")) to unreadable, TrimTextures.palette(trim) to png))
    }

    @Test
    fun `a readable base image without palette metadata stays as it is`() {
        val image = assertNotNull(image(base to png))
        assertEquals(Vec2i(2, 1), image.size)
    }

    @Test
    fun `trim uv maps into the sheet slot`() {
        val texture = Texture(MemoryLoader { RGBA8Buffer(Vec2i(1, 1)) }, 0)
        val sheets = PalettedSheets()
        sheets.place(64, 32)
        val slot = sheets.place(64, 32)
        val override = TrimTextures.override(texture, slot, Vec2f(1.0f, 1.0f), Vec2f(0.5f, 0.25f))
        assertEquals(Vec2f(0.25f, 0.25f), override.scale)
        assertEquals(Vec2f(0.125f, 0.0f), override.offset)
        val missing = TrimTextures.override(texture, null, Vec2f(1.0f, 1.0f), Vec2f(0.5f, 0.25f))
        assertEquals(Vec2f(2.0f, 4.0f), missing.scale)
        assertEquals(Vec2f(0.0f, 0.0f), missing.offset)
    }
}
