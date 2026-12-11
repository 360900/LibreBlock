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

package org.libreblock.gui.rendering.textures.atlas

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

class AtlasStitcherTest {
    private data class DummySprite(
        override val id: ResourceLocation,
        override val width: Int,
        override val height: Int,
        val tag: String = id.toString(),
    ) : Stitchable

    @Test
    fun `mipmap level test vectors rules 21-22`() {
        val missing = DummySprite(MissingTexture.ID, 16, 16)
        val s16 = DummySprite(minecraft("a"), 16, 16)
        val s32 = DummySprite(minecraft("b"), 32, 32)
        val s24x16 = DummySprite(minecraft("c"), 24, 16)
        val s15x16 = DummySprite(minecraft("d"), 15, 16)

        assertEquals(4, AtlasStitcher.computeMipLevel(true, 4, listOf(missing, s16, s32)))
        assertEquals(3, AtlasStitcher.computeMipLevel(true, 4, listOf(missing, s16, s32, s24x16)))
        assertEquals(0, AtlasStitcher.computeMipLevel(true, 4, listOf(missing, s16, s32, s15x16)))
        assertEquals(2, AtlasStitcher.computeMipLevel(true, 2, listOf(missing, s16)))
        assertEquals(0, AtlasStitcher.computeMipLevel(false, 4, listOf(missing, s16, s32)))
    }

    @Test
    fun `padding and slot size test vectors rules 23-24`() {
        val p1 = AtlasStitcher.computePadding(4, TextureFiltering.NONE, 2)
        assertEquals(16, p1)
        assertEquals(48, AtlasStitcher.roundUp(16 + 2 * p1, 4))

        assertEquals(64, AtlasStitcher.computePadding(4, TextureFiltering.ANISOTROPIC, 3))
        assertEquals(2, AtlasStitcher.computePadding(0, TextureFiltering.ANISOTROPIC, 2))
        assertEquals(1, AtlasStitcher.computePadding(0, TextureFiltering.NONE, 2))
        assertEquals(1, AtlasStitcher.computePadding(0, TextureFiltering.RGSS, 3))
    }

    @Test
    fun `max atlas side rule 25`() {
        assertEquals(16384, AtlasStitcher.computeMaxAtlasSide(16384, 4L * 16384 * 16384))
        assertEquals(8192, AtlasStitcher.computeMaxAtlasSide(16384, 4L * 10000 * 10000))
        assertEquals(4096, AtlasStitcher.computeMaxAtlasSide(5000, Long.MAX_VALUE))
    }

    @Test
    fun `stitch order, placement and coordinates test vector`() {
        val sprites = listOf(
            DummySprite(minecraft("missingno"), 16, 16),
            DummySprite(minecraft("a"), 16, 16),
            DummySprite(minecraft("b"), 8, 8),
        )
        val res = AtlasStitcher.stitch(sprites, mipLevel = 0, padding = 1, maxSide = 4096)
        assertEquals(64, res.width)
        assertEquals(32, res.height)

        val a = res.sprites[minecraft("a")]!!
        val missing = res.sprites[minecraft("missingno")]!!
        val b = res.sprites[minecraft("b")]!!

        assertEquals(0, a.x)
        assertEquals(0, a.y)
        assertEquals(32, missing.x)
        assertEquals(0, missing.y)
        assertEquals(0, b.x)
        assertEquals(18, b.y)

        assertEquals(0.015625f, b.u0)
        assertEquals(0.140625f, b.u1)
        assertEquals(0.59375f, b.v0)
        assertEquals(0.84375f, b.v1)

        assertEquals(0.015625f, a.u0)
        assertEquals(0.265625f, a.u1)
        assertEquals(0.03125f, a.v0)
        assertEquals(0.53125f, a.v1)

        assertEquals(0.515625f, missing.u0)
        assertEquals(0.765625f, missing.u1)
    }

    @Test
    fun `coordinate interpolation U(t) test vector`() {
        val placed = StitchedSprite(DummySprite(minecraft("x"), 16, 16), x = 15, y = 0, padding = 1, atlasWidth = 64, atlasHeight = 64)
        assertEquals(0.25f, placed.u0)
        assertEquals(0.5f, placed.u1)
        assertEquals(0.375f, placed.u(0.5f))
    }

    @Test
    fun `stitching failure when neither axis can grow test vector`() {
        val sprites = listOf(
            DummySprite(minecraft("a"), 16, 16),
            DummySprite(minecraft("b"), 16, 16),
        )
        assertThrows(StitchingException::class.java) {
            AtlasStitcher.stitch(sprites, mipLevel = 0, padding = 1, maxSide = 32)
        }
    }

    @Test
    fun `silently dropped wide sprite when y grows test vector`() {
        val sprites = listOf(
            DummySprite(minecraft("first"), 30, 30),
            DummySprite(minecraft("wide"), 62, 14),
        )
        val res = AtlasStitcher.stitch(sprites, mipLevel = 0, padding = 1, maxSide = 64)
        assertEquals(32, res.width)
        assertEquals(64, res.height)
        assertTrue(minecraft("first") in res.sprites)
        assertFalse(minecraft("wide") in res.sprites)
    }

    @Test
    fun `duplicate missingno keeps later depth-first visit rule 32`() {
        val builtin = DummySprite(MissingTexture.ID, 16, 16, tag = "builtin")
        val packOverride = DummySprite(MissingTexture.ID, 16, 16, tag = "pack")
        val res = AtlasStitcher.stitch(listOf(builtin, packOverride), mipLevel = 0, padding = 1, maxSide = 4096)
        assertEquals(2, res.placements.size)
        assertEquals("pack", res.sprites[MissingTexture.ID]!!.sprite.tag)
    }
}
