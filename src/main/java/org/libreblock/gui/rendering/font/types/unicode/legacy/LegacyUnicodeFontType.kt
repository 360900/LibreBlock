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

package org.libreblock.gui.rendering.font.types.unicode.legacy

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.primitive.IntUtil.toHex
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.properties.FontProperties
import org.libreblock.gui.rendering.font.types.PostInitFontType
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory
import org.libreblock.gui.rendering.font.types.unicode.UnicodeCodeRenderer
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.loader.file.PNGTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.util.KUtil.toResourceLocation
import it.unimi.dsi.fastutil.ints.IntArrayList
import java.io.IOException
import java.io.InputStream

class LegacyUnicodeFontType(
    val chars: Array<UnicodeCodeRenderer?>,
) : PostInitFontType {
    private var postInit = false

    override fun postInit(latch: AbstractLatch) {
        if (postInit) return
        for (char in chars) {
            char?.updateArray()
        }
        postInit = true
    }

    override val codePoints get() = IntArrayList(chars.indices.filter { chars[it] != null })

    override fun get(codePoint: Int): UnicodeCodeRenderer? {
        return chars.getOrNull(codePoint)
    }

    companion object : FontTypeFactory<LegacyUnicodeFontType> {
        override val identifier = minecraft("legacy_unicode")
        private const val UNICODE_PAGES = 0xFF
        private const val PAGE_SIZE = 256
        private const val CHAR_ROW = 16
        private const val CHAR_SIZE = 16
        private const val PIXEL = 1.0f / (CHAR_SIZE * CHAR_ROW)
        private const val WIDTH_SCALE = FontProperties.CHAR_BASE_HEIGHT / CHAR_SIZE.toFloat()

        override fun build(context: RenderContext, manager: FontManager, data: Map<String, Any>): LegacyUnicodeFontType? {
            val assets = context.environment.assets
            val template = data["template"]?.toString() ?: throw IllegalArgumentException("template missing!")
            val sizes = data.loadSizes(assets) ?: return null

            return load(template, sizes, assets, context.textures.font)
        }

        private fun String.formatTemplate(page: Int): ResourceLocation {
            return this.replace("%s", page.toHex(2)).toResourceLocation().texture()
        }

        fun load(template: String, sizes: InputStream, assets: AssetsManager, textures: FontTextureArray): LegacyUnicodeFontType {
            val chars: Array<UnicodeCodeRenderer?> = arrayOfNulls(1 shl Char.SIZE_BITS)
            for (pageId in 0 until UNICODE_PAGES) {
                val textureFile = template.formatTemplate(pageId)
                tryLoadPage(pageId, textureFile, chars, sizes, assets, textures)
            }

            return LegacyUnicodeFontType(chars)
        }

        private fun tryLoadPage(pageId: Int, textureFile: ResourceLocation, chars: Array<UnicodeCodeRenderer?>, sizes: InputStream, assets: AssetsManager, textures: FontTextureArray) {
            if (textureFile !in assets) { // TODO: cache assets manger
                // file not present, skip entire page
                sizes.skip(PAGE_SIZE.toLong())
                return
            }

            val texture = Texture(PNGTextureLoader(textureFile), 0)
            textures += texture

            loadPage(pageId, texture, chars, sizes)
        }

        private fun loadPage(pageId: Int, texture: Texture, chars: Array<UnicodeCodeRenderer?>, sizes: InputStream) {
            for (y in 0 until CHAR_ROW) {
                val yStart = (y * CHAR_SIZE) * PIXEL
                val yEnd = ((y + 1) * CHAR_SIZE) * PIXEL

                for (x in 0 until CHAR_ROW) {
                    val widthByte = sizes.read()
                    if (widthByte < 0) throw IOException("Unexpected end of sizes stream (pageId=$pageId, x=$x, y=$y)!")

                    val xStart = maxOf(0, ((widthByte shr 4) and 0x0F))
                    val width = (widthByte and 0x0F) + 1 - xStart


                    val xOffset = ((CHAR_SIZE * x) + xStart) * PIXEL

                    val uvStart = Vec2f(
                        x = xOffset,
                        y = yStart,
                    )

                    val uvEnd = Vec2f(
                        x = xOffset + (width * PIXEL),
                        y = yEnd,
                    )

                    val scaledWidth = width * WIDTH_SCALE

                    chars[(pageId shl 8) or (y shl 4) or x] = UnicodeCodeRenderer(texture, uvStart, uvEnd, scaledWidth)
                }
            }
        }

        private fun JsonObject.loadSizes(assets: AssetsManager): InputStream? {
            val file = this["sizes"]?.toString() ?: throw IllegalArgumentException("sizes missing!")
            val stream = assets.getOrNull(file.toResourceLocation()) ?: return null

            if (stream.available() <= 0) return null
            return stream
        }
    }
}
