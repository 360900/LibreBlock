/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.title

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.framebuffer.IntegratedFramebuffer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.GenericColorMeshBuilder
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil

/** Draws the end portal layers and the scrolling credits background with its vignette behind the screen on top (spec ui/title-loading, statements 23 and 29). */
class TitleBackgroundRenderer(
    override val context: RenderContext,
) : Renderer {
    override val framebuffer: IntegratedFramebuffer get() = context.framebuffer.gui
    override val skip: Boolean get() = screen.let { it == null || (!it.endPortal && !it.vignette) }

    private val gui get() = context.renderer[GUIRenderer]
    private val data = FloatListUtil.direct()
    private val index = IntListUtil.direct()
    private var portal: Mesh? = null
    private var tiles: Mesh? = null
    private var vignette: Mesh? = null

    private val screen get() = (gui?.gui?.elementOrder?.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? BackgroundScreen

    /** Draws the top screen's background: by the GUI renderer after the HUD block and before the screens (ui/hud statement 2). */
    fun draw() {
        val gui = gui ?: return
        val screen = screen ?: return
        if (screen.endPortal) drawEndPortal()
        if (screen.vignette) drawCredits(gui, screen.tileScroll)
    }

    private fun drawEndPortal() {
        if (context.session == null) return
        val system = BlockEntityRenderSystem.of(context).apply { load() }
        val mesh = portal ?: GenericColorMeshBuilder(context, 1).run {
            addVertex(SCREEN, 0, ChatColors.WHITE); addVertex(SCREEN, 3, ChatColors.WHITE); addVertex(SCREEN, 6, ChatColors.WHITE); addVertex(SCREEN, 9, ChatColors.WHITE)
            addIndexQuad()
            bake().apply { load() }
        }.also { portal = it }
        val shader = system.portal
        val view = shader.viewProjectionMatrix
        shader.use()
        shader.viewProjectionMatrix = Mat4f()
        shader.native.setUInt("uFogFlags", 0)
        context.system.clear(IntegratedBufferTypes.DEPTH_BUFFER)
        EndCubeRenderer.draw(system, mesh, Mat4f(), false)
        shader.viewProjectionMatrix = view
        context.camera.fog.use(shader)
    }

    /** Tiles the menu background scrolled by [scroll] over the panorama if not null, then darkens with the credits vignette. */
    private fun drawCredits(gui: GUIRenderer, scroll: Float?) {
        val size = gui.halfSize * 2.0f
        unloadCredits()
        gui.setup()
        if (scroll != null) {
            val builder = GuiMeshBuilder(context, gui.halfSize, data, index)
            val canvas = HudCanvas(gui, Vec2f.EMPTY, builder, null)
            if (context.session == null) ScreenBackground.panorama(canvas)
            tile(canvas, size.x.toInt() + 1, size.y.toInt() + 1, scroll)
            builder.fixIndex()
            tiles = builder.bake().apply { load(); draw() }
        }
        val texture = ScreenSprites[gui, ScreenSprites.CREDITS_VIGNETTE] ?: return
        val builder = GuiMeshBuilder(context, gui.halfSize, data, index)
        builder.addQuad(Vec2f.EMPTY, size, texture, ChatColors.WHITE, null)
        builder.fixIndex()
        context.system.reset(
            blending = true,
            depthTest = false,
            faceCulling = false,
            sourceRGB = BlendingFunctions.ZERO,
            destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_COLOR,
            sourceAlpha = BlendingFunctions.ZERO,
            destinationAlpha = BlendingFunctions.ONE,
        )
        vignette = builder.bake().apply { load(); draw() }
    }

    /** Tiles the menu background at 32 by 32 over [width] by [height], shifted up by [shift] pixels. */
    private fun tile(canvas: HudCanvas, width: Int, height: Int, shift: Float) {
        val sprite = ScreenSprites[canvas.gui, ScreenSprites.MENU_BACKGROUND] ?: return
        val tile = TILE.toFloat()
        var y = -(((shift % tile) + tile) % tile)
        while (y < height) {
            val y0 = maxOf(y, 0.0f)
            val y1 = minOf(y + tile, height.toFloat())
            var x = 0
            while (x < width) {
                val x1 = minOf(x + TILE, width)
                canvas.sprite(sprite, x.toFloat(), y0, (x1 - x).toFloat(), y1 - y0, HudCanvas.WHITE, 0.0f, (y0 - y) / tile, (x1 - x) / tile, (y1 - y) / tile)
                x = x1
            }
            y += tile
        }
    }

    private fun unloadCredits() {
        tiles?.unload()
        tiles = null
        vignette?.unload()
        vignette = null
    }

    override fun unload() {
        portal?.unload()
        portal = null
        unloadCredits()
        data.free()
        index.free()
    }

    /** A screen that asks for a background drawn below the GUI. */
    interface BackgroundScreen {
        val endPortal: Boolean get() = false

        /** If the credits vignette darkens the background. */
        val vignette: Boolean get() = false

        /** Vertical offset of the 32 by 32 menu background tiles drawn below the vignette, null without tiles. */
        val tileScroll: Float? get() = null
    }

    companion object : RendererBuilder<TitleBackgroundRenderer> {
        private const val TILE = 32
        /** The full-screen quad in clip space, listed so the front-face quad indices (0, 3, 2, 1) wind counter-clockwise and survive back-face culling. */
        val SCREEN = floatArrayOf(-1.0f, -1.0f, 0.0f, -1.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, -1.0f, 0.0f)

        override fun build(context: RenderContext): TitleBackgroundRenderer {
            return TitleBackgroundRenderer(context)
        }
    }
}
