/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType.BLOCKS
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Sprite textures always fill every mip level of their texture array layer. */
@Test(groups = ["textures"])
class SpriteMipLevelTest {

    private val files = mapOf(
        minecraft("textures/block/a.png") to png(16, 16, 0xFF0000FF.toInt()),
        minecraft("textures/block/b.png") to png(24, 24, 0xFFFF0000.toInt()),
        minecraft("textures/block/small.png") to png(8, 8, 0xFF00FF00.toInt()),
        minecraft("textures/block/flicker.png") to png(8, 16, 0xFF00FF00.toInt(), 0xFFFF0000.toInt()),
        minecraft("textures/block/flicker.png.mcmeta") to """{"animation":{"frametime":2}}""".toByteArray(),
    )

    private fun prepared() = EntityRendererTestUtil.createContext().apply {
        prepare(files, mapOf<ResourceLocation, ByteArray>(BLOCKS.definitionPath to """{"sources":[{"type":"directory","source":"block","prefix":"block/"}]}""".toByteArray()))
    }

    fun `lowered atlas level fills the array levels`() {
        val context = prepared()
        assertEquals(context.textures.atlases!![BLOCKS]!!.mipLevel, 3)
        context.textures.static::mipmaps.forceSet(4)
        val texture = context.textures.static.sprite(BLOCKS, minecraft("block/a"))
        context.upload()
        val levels = texture.data.collect()
        assertEquals(levels.size, 5)
        assertEquals(levels[4].size.x, 1)
        assertEquals(levels[4].getB(0, 0), 255)
        assertEquals(levels[4].getA(0, 0), 255)
    }

    fun `sprite reaching 1x1 early repeats its last level`() {
        val context = prepared()
        context.textures.static::mipmaps.forceSet(4)
        val texture = context.textures.static.sprite(BLOCKS, minecraft("block/small"))
        context.upload()
        val levels = texture.data.collect()
        assertEquals(levels.map { it.size }, listOf(Vec2i(8, 8), Vec2i(4, 4), Vec2i(2, 2), Vec2i(1, 1), Vec2i(1, 1)))
        for (level in levels) assertEquals(level.getG(0, 0), 255)
    }

    fun `animated sprite reaching 1x1 early repeats its last level`() {
        val context = prepared()
        context.textures.static::mipmaps.forceSet(4)
        val texture = context.textures.static.sprite(BLOCKS, minecraft("block/flicker"))
        context.upload()
        val levels = texture.data.collect()
        assertEquals(levels.map { it.size }, listOf(Vec2i(8, 8), Vec2i(4, 4), Vec2i(2, 2), Vec2i(1, 1), Vec2i(1, 1)))
        for (level in levels) {
            assertEquals(level.getG(0, 0), 255)
            assertEquals(level.getA(0, 0), 255)
        }
    }
}
