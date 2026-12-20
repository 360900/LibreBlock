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

package org.libreblock.gui.rendering.font.types

import de.bixilon.kutil.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.manager.FontBuild
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory
import org.libreblock.gui.rendering.font.types.truetype.TrueTypeFontType
import java.io.FileNotFoundException
import java.io.InputStream

class TranslationsFontsProviderFilesTest {
    private fun bitmap(file: String) = mapOf("file" to file, "ascent" to 7, "chars" to listOf("A"))

    private fun assertFile(factory: FontTypeFactory<*>, data: JsonObject, expected: String) {
        val file = ResourceLocation.of(expected)
        val requested = mutableListOf<ResourceLocation>()
        val assets = object : AssetsManager by MemoryPack(emptyMap()) {
            override fun get(path: ResourceLocation): InputStream {
                requested += path
                throw FileNotFoundException(path.toString())
            }
        }
        FontBuild(assets, TestGlyphAtlas.array()).use { build ->
            assertThrows(FileNotFoundException::class.java) { factory.build(build, data) }
        }
        assertEquals(listOf(file), requested)
        assertEquals(listOf(file), factory.files(data))
    }

    @Test
    fun `bitmap always prepends textures`() {
        assertFile(BitmapFontType, bitmap("x:textures/a.png"), "x:textures/textures/a.png")
    }

    @Test
    fun `bitmap does not append a file extension`() {
        assertFile(BitmapFontType, bitmap("x:font/a"), "x:textures/font/a")
    }

    @Test
    fun `ttf always prepends font`() {
        assertFile(TrueTypeFontType, mapOf("file" to "x:font/a.ttf"), "x:font/font/a.ttf")
    }

    @Test
    fun `ordinary provider paths keep their namespace and extension`() {
        assertFile(BitmapFontType, bitmap("x:font/a.png"), "x:textures/font/a.png")
        assertFile(TrueTypeFontType, mapOf("file" to "x:a.ttf"), "x:font/a.ttf")
    }
}
