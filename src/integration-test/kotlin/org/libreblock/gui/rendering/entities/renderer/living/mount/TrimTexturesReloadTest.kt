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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["textures"])
class TrimTexturesReloadTest {
    private val red = 0xFFFF0000.toInt()
    private val absent = minecraft("textures/trims/entity/humanoid/absent.png")
    private val present = minecraft("textures/trims/entity/humanoid/present.png")
    private val blue = 0xFF0000FF.toInt()
    private val other = minecraft("textures/trims/entity/humanoid/other.png")
    private val palette = minecraft("trims/color_palettes/absent")

    private fun context(upper: MutableMap<ResourceLocation, ByteArray> = mutableMapOf()) = EntityRendererTestUtil.createContext().apply { prepare(mapOf(), upper) }

    private val RenderContext.static get() = textures.static as DummyStaticTextureArray

    fun `a missing base image gives the missing texture without a slot`() {
        val context = context()
        val trims = TrimTextures(context)
        val trim = trims[absent, palette]
        context.queue.work()
        assertNull(trim.slot)
        assertTrue(trim.texture.uploaded)
        val missing = MissingTexture.createImage()
        assertEquals(trim.texture.size, missing.size)
        assertEquals(trim.texture.argb(0, 0), missing.let { (it.getA(0, 0) shl 24) or (it.getR(0, 0) shl 16) or (it.getG(0, 0) shl 8) or it.getB(0, 0) })
        assertSame(trims[absent, palette], trim)
    }

    fun `a reload frees the missing texture and the sheets`() {
        val context = context(mutableMapOf(present to png(64, 32, red)))
        val trims = TrimTextures(context)
        val missing = trims[absent, palette].texture
        val placed = trims[present, null]
        assertNotNull(placed.slot)
        context.queue.work()
        assertTrue(missing.uploaded)
        assertTrue(placed.texture.uploaded)
        assertNotNull(context.static.slot(missing))
        assertNotNull(context.static.slot(placed.texture))

        trims.reload()
        context.queue.work()
        assertNull(context.static.slot(missing))
        assertNull(context.static.slot(placed.texture))

        val again = trims[absent, palette].texture
        val placedAgain = trims[present, null].texture
        context.queue.work()
        assertNotSame(again, missing)
        assertNotSame(placedAgain, placed.texture)
        assertNotNull(context.static.slot(again))
        assertNotNull(context.static.slot(placedAgain))
    }

    fun `images placed before and after the sheet's upload both end up in it`() {
        val context = context(mutableMapOf(present to png(64, 32, red), other to png(64, 32, blue), absent to png(64, 32, red)))
        val trims = TrimTextures(context)
        val first = trims[present, null]
        val second = trims[other, null]
        assertSame(second.texture, first.texture)
        context.queue.work()
        assertTrue(first.texture.uploaded)
        assertEquals(first.texture.argb(first.slot!!.x, first.slot!!.y), red)
        assertEquals(first.texture.argb(second.slot!!.x, second.slot!!.y), blue)

        val third = trims[absent, null]
        assertSame(third.texture, first.texture)
        context.queue.work()
        assertEquals(first.texture.argb(third.slot!!.x, third.slot!!.y), red)
    }

    fun `the texture dump gets the shared sheets without overflow textures`() {
        val wide = minecraft("textures/trims/entity/humanoid/wide.png")
        val context = context(mutableMapOf(present to png(64, 32, red), wide to png(600, 32, blue)))
        val trims = TrimTextures(context)
        val placed = trims[present, null]
        assertEquals(trims[wide, null].slot!!.texture, minecraft("paletted/overflow_0"))
        context.queue.work()
        val sheets = trims.sheets()
        assertEquals(sheets.keys, setOf(minecraft("paletted/atlas_0")))
        val sheet = sheets.getValue(minecraft("paletted/atlas_0"))
        assertEquals(sheet.getR(placed.slot!!.x, placed.slot!!.y), 0xFF)
        assertEquals(sheet.getA(511, 511), 0)
    }

    fun `a session unload drops the freed sheets and new trims get new ones`() {
        val context = context(mutableMapOf(present to png(64, 32, red), other to png(64, 32, blue)))
        val trims = TrimTextures(context)
        val missing = trims[absent, palette].texture
        val placed = trims[present, null]
        context.queue.work()
        assertNotNull(context.static.slot(placed.texture))

        // queued before the unload: must not write into the freed sheet afterwards
        val late = trims[other, null]
        assertSame(late.texture, placed.texture)
        context.static.unloadSession()
        context.queue.work()
        assertNull(context.static.slot(placed.texture))
        assertNull(context.static.slot(missing))
        assertEquals(placed.texture.argb(late.slot!!.x, late.slot!!.y), 0)

        val again = trims[other, null]
        val missingAgain = trims[absent, palette].texture
        assertNotSame(again.texture, placed.texture)
        assertNotSame(missingAgain, missing)
        assertEquals(again.slot!!.x, 0)
        assertEquals(again.slot!!.y, 0)
        context.queue.work()
        assertTrue(again.texture.uploaded)
        assertNotNull(context.static.slot(again.texture))
        assertNotNull(context.static.slot(missingAgain))
        assertEquals(again.texture.argb(0, 0), blue)
    }
}
