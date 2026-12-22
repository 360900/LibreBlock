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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

class StandaloneTexturesTest {

    @Test
    fun `texture section sets blur and clamp`() {
        val texture = TextureMetadataParser.parseTextureOnly("""{"texture":{"blur":true,"clamp":false}}""".toByteArray())
        assertEquals(true, texture.blur)
        assertEquals(false, texture.clamp)
        assertEquals(TextureSectionMeta.DEFAULT, TextureMetadataParser.parseTextureOnly(null))
    }

    @Test
    fun `standalone texture ignores mipmap keys`() {
        val texture = TextureMetadataParser.parseTextureOnly("""{"texture":{"blur":true,"clamp":true,"mipmap_strategy":"invalid","alpha_cutoff_bias":"invalid"}}""".toByteArray())
        assertEquals(TextureSectionMeta(blur = true, clamp = true), texture)
    }

    @Test
    fun `invalid texture section fails`() {
        assertThrows(IllegalArgumentException::class.java) { TextureMetadataParser.parseTextureOnly("""{"texture":{"blur":"yes"}}""".toByteArray()) }
    }

    @Test
    fun `absent file has no resource`() {
        assertEquals(null, TextureAssetAccess.getTopWithMeta(InMemoryPack(), minecraft("textures/entity/none.png")))
    }

    @Test
    fun `advancement background asset ids`() {
        assertEquals(minecraft("textures/gui/advancements/backgrounds/stone.png"), TextureAtlasRegistry.file(minecraft("gui/advancements/backgrounds/stone")))
        assertEquals(ResourceLocation("mod", "textures/bg/sky.png"), TextureAtlasRegistry.file(ResourceLocation("mod", "bg/sky")))
    }
}
