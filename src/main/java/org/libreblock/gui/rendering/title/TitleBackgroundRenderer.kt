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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.ints.IntList
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.IntegratedFramebuffer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil
import kotlin.math.min
import kotlin.math.sin

class TitleBackgroundRenderer(
    override val context: RenderContext,
) : Renderer, Drawable {
    override val framebuffer: IntegratedFramebuffer? = null
    override val skip: Boolean get() = context.session != null

    private val shader = context.system.shader.create(libreblock("title")) { TitleShader(it) }
    private val logo = context.textures.static.create(libreblock("gui/title/logo").texture(), mipmaps = false)
    private val clouds = context.textures.static.create(libreblock("gui/title/clouds").texture(), mipmaps = false)

    private val gradientData = FloatListUtil.direct()
    private val gradientIndex = IntListUtil.direct()
    private val cloudData = FloatListUtil.direct()
    private val cloudIndex = IntListUtil.direct()
    private val logoData = FloatListUtil.direct()
    private val logoIndex = IntListUtil.direct()

    private var windowSize = Vec2i(0, 0)
    private var gradient: Mesh? = null
    private var cloudLayer: Mesh? = null
    private var logoLayer: Mesh? = null
    private val start = System.nanoTime()

    private val showLogo: Boolean
        get() = (context.renderer[GUIRenderer]?.gui?.elementOrder?.firstOrNull() as? LayoutedGUIElement<*>)?.layout is TitleScreen

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    override fun prePrepareDraw() {
        if (!skip || windowSize.x == 0) return
        unloadMeshes()
        windowSize = Vec2i(0, 0)
    }

    override fun draw() {
        val size = context.window.size
        if (size.x <= 0 || size.y <= 0) return
        if (size != windowSize) {
            windowSize = Vec2i(size.x, size.y)
            build(Vec2f(size.x, size.y))
        }

        val gradient = gradient ?: return
        val cloudLayer = cloudLayer ?: return
        val logoLayer = logoLayer ?: return
        val seconds = (System.nanoTime() - start) / 1_000_000_000.0
        val half = Vec2f(size.x, size.y) / 2.0f

        context.system.reset(
            blending = true,
            depthTest = false,
            sourceRGB = BlendingFunctions.SOURCE_ALPHA,
            destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            sourceAlpha = BlendingFunctions.ONE,
            destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            faceCulling = false,
        )
        shader.use()

        shader.offset = Vec2f.EMPTY
        gradient.draw()

        shader.offset = Vec2f(-((seconds * CLOUD_SPEED % size.x) / half.x).toFloat(), 0.0f)
        cloudLayer.draw()

        if (!showLogo) return
        shader.offset = Vec2f(0.0f, (sin(seconds * LOGO_BOB_SPEED) * LOGO_BOB / half.y).toFloat())
        logoLayer.draw()
    }

    private fun build(size: Vec2f) {
        unloadMeshes()
        val half = size / 2.0f
        val white = context.textures.whiteTexture

        gradient = mesh(half, gradientData, gradientIndex) {
            for (step in 0 until GRADIENT_STEPS) {
                val start = step.toFloat() / GRADIENT_STEPS
                val end = (step + 1).toFloat() / GRADIENT_STEPS
                it.addQuad(Vec2f(0.0f, size.y * start), Vec2f(size.x, size.y * end + 1.0f), white.texture, white.uvStart, white.uvEnd, skyColor((start + end) / 2.0f), null)
            }
        }

        val cloudTop = size.y * 0.54f
        val cloudBottom = size.y * 0.82f
        cloudLayer = mesh(half, cloudData, cloudIndex) {
            it.addQuad(Vec2f(0.0f, cloudTop), Vec2f(size.x, cloudBottom), clouds, Vec2f.EMPTY, Vec2f.ONE, ChatColors.WHITE, null)
            it.addQuad(Vec2f(size.x, cloudTop), Vec2f(size.x * 2.0f, cloudBottom), clouds, Vec2f.EMPTY, Vec2f.ONE, ChatColors.WHITE, null)
        }

        val logoWidth = min(size.x * 0.6f, size.y * 1.6f)
        val logoHeight = logoWidth / 4.0f
        val logoLeft = (size.x - logoWidth) / 2.0f
        val logoTop = size.y * 0.22f - logoHeight / 2.0f
        logoLayer = mesh(half, logoData, logoIndex) {
            it.addQuad(Vec2f(logoLeft, logoTop), Vec2f(logoLeft + logoWidth, logoTop + logoHeight), logo, Vec2f.EMPTY, Vec2f.ONE, ChatColors.WHITE, null)
        }
    }

    private fun skyColor(progress: Float): RGBAColor {
        val horizon = 0.68f
        return if (progress < horizon) {
            "#151E33".rgba().mix("#35547D".rgba(), progress / horizon)
        } else {
            "#35547D".rgba().mix("#93B4D3".rgba(), (progress - horizon) / (1.0f - horizon))
        }
    }

    private fun mesh(half: Vec2f, data: FloatList, index: IntList, block: (GuiMeshBuilder) -> Unit): Mesh {
        val builder = GuiMeshBuilder(context, half, data, index)
        block(builder)
        builder.fixIndex()
        return builder.bake().apply { load() }
    }

    private fun unloadMeshes() {
        gradient?.dispose()
        cloudLayer?.dispose()
        logoLayer?.dispose()
        gradient = null
        cloudLayer = null
        logoLayer = null
    }

    override fun unload() {
        unloadMeshes()
        windowSize = Vec2i(0, 0)
        shader.unload()
        gradientData.free()
        gradientIndex.free()
        cloudData.free()
        cloudIndex.free()
        logoData.free()
        logoIndex.free()
    }

    companion object : RendererBuilder<TitleBackgroundRenderer> {
        private const val GRADIENT_STEPS = 32
        private const val CLOUD_SPEED = 9.0
        private const val LOGO_BOB = 3.0f
        private const val LOGO_BOB_SPEED = 0.8

        override fun build(context: RenderContext): TitleBackgroundRenderer {
            return TitleBackgroundRenderer(context)
        }
    }
}
