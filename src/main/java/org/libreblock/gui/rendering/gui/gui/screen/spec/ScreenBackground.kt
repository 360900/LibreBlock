/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen.Backgrounds
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.title.Panorama
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.roundToInt

/** Screen backgrounds (spec ui/screens statement 4); the panorama itself is drawn behind the GUI when no world is loaded. */
object ScreenBackground {

    fun draw(canvas: HudCanvas, type: Backgrounds, blurred: Boolean = false, panorama: Boolean = !canvas.gui.context.inWorld) {
        when (type) {
            Backgrounds.MENU -> {
                if (panorama && !blurred) panorama(canvas)
                menu(canvas, inWorld = !panorama)
            }
            Backgrounds.IN_GAME -> gradient(canvas, ScreenSpec.IN_GAME_TOP, ScreenSpec.IN_GAME_BOTTOM)
            Backgrounds.DEATH -> gradient(canvas, ScreenSpec.DEATH_TOP, ScreenSpec.DEATH_BOTTOM)
            Backgrounds.NONE -> Unit
        }
    }

    const val PANORAMA_FALLBACK = 0xFF1A1E24.toInt()
    private val FACES = List(6) { ScreenSprites.PANORAMA + Panorama.suffix(it) }
    private const val OVERLAY = ScreenSprites.PANORAMA + "overlay"

    /** The title panorama (statement 17): six cube faces from the active pack when all six exist with one size, else a plain dark background, then the overlay. */
    fun panorama(canvas: HudCanvas) {
        if (canvas.consumer is GuiMeshCache) GuiAnimation.mark()
        Panorama.update(System.nanoTime(), canvas.gui.context.environmentOrNull?.profiles?.gui?.accessibility?.panoramaSpeed ?: 1.0f)
        val width = canvas.width
        val height = canvas.height
        val faces = Array(6) { ScreenSprites[canvas.gui, FACES[it]] }
        if (faces.all { it != null } && faces.all { pixels(it!!) == pixels(faces[0]!!) }) {
            val aspect = if (canvas.gui.context.environmentOrNull != null) {
                canvas.gui.windowSize.let { it.x / it.y }
            } else width.toFloat() / height
            for (face in 0 until 6) {
                val sprite = faces[face]!!
                val texture = sprite.texture
                val start = sprite.uvStart
                val size = sprite.uvEnd - start
                for (quad in Panorama.face(face, aspect)) {
                    val positions = FloatArray(8)
                    val uv = PackedUVArray()
                    for (corner in 0 until 4) {
                        positions[corner * 2] = canvas.offset.x + (quad[corner * 4] + 1.0f) / 2.0f * width
                        positions[corner * 2 + 1] = canvas.offset.y + (1.0f - quad[corner * 4 + 1]) / 2.0f * height
                        uv[corner] = PackedUV(texture.transformU(start.x + size.x * quad[corner * 4 + 2]), texture.transformV(start.y + size.y * quad[corner * 4 + 3]))
                    }
                    canvas.consumer.addQuad(positions, uv, texture, ChatColors.WHITE, canvas.options)
                }
            }
        } else {
            canvas.fill(0, 0, width, height, PANORAMA_FALLBACK)
        }
        canvas.sprite(ScreenSprites[canvas.gui, OVERLAY], 0.0f, 0.0f, width.toFloat(), height.toFloat())
    }

    /** Identifies the [panorama] while it is the same picture in every frame, null while its faces turn. */
    fun still(gui: GUIRenderer): Any? {
        if ((0 until 6).all { ScreenSprites[gui, FACES[it]] != null }) return null
        val overlay = ScreenSprites[gui, OVERLAY] ?: return PANORAMA_FALLBACK
        return overlay.takeIf { it.texture.uploaded && it.texture.animation == null }
    }

    /** Pixel size of the image behind [sprite]; the six panorama faces must match (spec ui/title-loading statement 2). */
    private fun pixels(sprite: AtlasElement): Pair<Int, Int> {
        val size = sprite.texture.size
        return Pair(((sprite.uvEnd.x - sprite.uvStart.x) * size.x).roundToInt(), ((sprite.uvEnd.y - sprite.uvStart.y) * size.y).roundToInt())
    }

    /** Draws LibreBlock's cube icon in the loading screen logo slot. */
    fun loadingIcon(canvas: HudCanvas, alpha: Float = 1.0f) {
        val rect = ScreenSpec.Overlay.icon(canvas.width, canvas.height)
        canvas.sprite(ScreenSprites[canvas.gui, ScreenSprites.LIBREBLOCK_ICON], rect.x.toFloat(), rect.y.toFloat(), rect.width.toFloat(), rect.height.toFloat(), HudCanvas.alpha((alpha * 255.0f).toInt()))
    }

    fun menu(canvas: HudCanvas, inWorld: Boolean = canvas.gui.context.inWorld) {
        tile(canvas, if (inWorld) ScreenSprites.IN_WORLD_MENU_BACKGROUND else ScreenSprites.MENU_BACKGROUND, 0, 0, canvas.width, canvas.height, ScreenSpec.MENU_TILE)
    }

    fun separator(canvas: HudCanvas, path: String, x: Int, y: Int, width: Int) =
        tile(canvas, path, x, y, width, 2, ScreenSpec.MENU_TILE, tileHeight = 2)

    /** Tiles a whole texture at [tile] by [tileHeight] over the rectangle, cutting the last row and column. */
    fun tile(canvas: HudCanvas, path: String, x: Int, y: Int, width: Int, height: Int, tile: Int, offsetX: Int = 0, offsetY: Int = 0, tileHeight: Int = tile) {
        val sprite = ScreenSprites[canvas.gui, path] ?: return
        var top = y + offsetY
        while (top < y + height) {
            var left = x + offsetX
            while (left < x + width) {
                val x0 = maxOf(left, x)
                val y0 = maxOf(top, y)
                val x1 = minOf(left + tile, x + width)
                val y1 = minOf(top + tileHeight, y + height)
                if (x1 > x0 && y1 > y0) {
                    canvas.sprite(sprite, x0.toFloat(), y0.toFloat(), (x1 - x0).toFloat(), (y1 - y0).toFloat(), HudCanvas.WHITE, (x0 - left).toFloat() / tile, (y0 - top).toFloat() / tileHeight, (x1 - left).toFloat() / tile, (y1 - top).toFloat() / tileHeight)
                }
                left += tile
            }
            top += tileHeight
        }
    }

    /** A vertical gradient over the whole screen, one strip per GUI row. */
    fun gradient(canvas: HudCanvas, top: Int, bottom: Int, x0: Int = 0, y0: Int = 0, x1: Int = canvas.width, y1: Int = canvas.height) {
        val height = y1 - y0
        if (height <= 0) return
        for (row in 0 until height) {
            canvas.fill(x0, y0 + row, x1, y0 + row + 1, ScreenSpec.mix(top, bottom, (row + 0.5f) / height))
        }
    }
}
