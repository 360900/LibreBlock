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

package org.libreblock.gui.rendering.skeletal.instance

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4Operations
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates
import org.libreblock.gui.rendering.skeletal.shader.AbstractLightmapSkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.BaseSkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.LightmapSkeletalShader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class SkeletalInstance(
    val context: RenderContext,
    val model: BakedSkeletalModel,
    val transform: TransformInstance,
) {
    val animation = AnimationManager(this)
    var matrix = MMat4f()
    var state = SkeletalModelStates.PREPARING
        private set
    var binding: Binding? = null

    /** The array of the last [org.libreblock.gui.rendering.skeletal.SkeletalBatch.Material.pack], to be filled again. */
    var packed: FloatArray? = null

    /** The transform nodes of [definition]'s flattened parts, as the code model posing walks them, and every other node of the instance. */
    class Binding(val definition: BlockEntityModel, val nodes: Array<TransformInstance?>, val unbound: Array<TransformInstance>)

    fun load() {
        assert(state == SkeletalModelStates.PREPARING) { "Can not load: $state" }
        state = SkeletalModelStates.LOADED
    }

    fun unload() {
        assert(state == SkeletalModelStates.LOADED) { "Can not unload: $state" }
        state = SkeletalModelStates.UNLOADED
    }

    fun drop() {
        assert(state == SkeletalModelStates.PREPARING) { "Can not drop: $state" }
        state = SkeletalModelStates.UNLOADED
    }

    fun draw(light: LightLevel) {
        context.system.reset(faceCulling = false)
        if (context.packModels?.draw(this, light.raw.toInt() and 0xFF, WHITE, OverlayTexture.NO_OVERLAY, PLAIN) == true) return
        val shader = context.skeletal.lightmapShader
        shader.use()
        shader.light = light.raw.toInt()
        shader.alpha = 1.0f
        shader.overlay = OverlayTexture.color()
        shader.glint = 0
        shader.texture = LightmapSkeletalShader.NO_TEXTURE
        shader.dissolve = LightmapSkeletalShader.NO_TEXTURE
        shader.perFaceLight = true
        shader.swirl(null)
        draw(shader)
    }

    /** A texture drawn in place of the mesh's own; [scale] maps the mesh's layer uv into its layer. */
    class TextureOverride(val texture: ShaderTexture, val scale: Vec2f, val offset: Vec2f = Vec2f(0.0f, 0.0f))

    /**
     * Draws lit by [light], tinted by [tint] and mixed with the packed [overlay] texel (rendering/shaders-core rules 23 and 27). [glint] holds the
     * mode bits of [ItemGlint]: inline glint, or with [ItemGlint.OVERLAY] the separate glint pass of rule 30 (depth equal, no depth write, glint
     * blending). A [decal] writes no depth and passes at equal depth only. A [dissolve] mask discards where [alpha] is below its alpha and
     * draws the rest opaque (rendering/shaders-core rule 27, entity cutout dissolve). A [swirl] draws in the energy swirl render type: additive,
     * without cardinal lighting and with the texture translated by [swirl] in the coordinates of the mesh's layer. A [scroll] is the breeze wind
     * render type: lit and blended as given, without cardinal lighting and with the texture translated by [scroll]. [eyes] and [emissive] are the
     * emissive render types, which write no depth when blended: eyes additionally has no cardinal light and no overlay and culls back faces. [perFace] lights back faces by the
     * reversed normal; default-lit materials such as the banner pattern light them by the normal. A [solid] draw is entity solid:
     * culled, opaque, without alpha cutout and default lit.
     * [pattern] is the banner pattern render type: translucent and culled, without alpha cutout and depth write.
     */
    fun draw(light: LightLevel, tint: RGBColor, blending: Boolean = false, alpha: Float = 1.0f, overlay: Int = OverlayTexture.NO_OVERLAY, glint: Int = 0, texture: TextureOverride? = null, decal: Boolean = false, dissolve: TextureOverride? = null, swirl: Vec2f? = null, scroll: Vec2f? = null, eyes: Boolean = false, emissive: Boolean = false, culled: Boolean = false, perFace: Boolean = !culled, pattern: Boolean = false, solid: Boolean = false) {
        context.system.model(blending, glint, decal, eyes, emissive, culled, swirl != null, pattern, solid)
        context.packModels?.let {
            val style = PackModels.Style(blending, glint, texture, decal, dissolve, swirl, scroll, eyes, emissive, culled, pattern, solid)
            if (it.draw(this, effectiveLight(light, eyes, emissive, swirl != null) and 0xFF, PackModels.tint(tint, alpha), if (eyes || swirl != null) OverlayTexture.NO_OVERLAY else overlay, style)) return
        }
        val shader = if (swirl != null) context.skeletal.swirlShader else context.skeletal.lightmapShader
        shader.use()
        shader.light = effectiveLight(light, eyes, emissive, swirl != null)
        shader.tint = tint
        shader.alpha = alpha
        shader.overlay = OverlayTexture.color(if (eyes || swirl != null) OverlayTexture.NO_OVERLAY else overlay)
        shader.glint = glint
        shader.override(texture)
        shader.dissolve = dissolve?.texture?.shaderId ?: LightmapSkeletalShader.NO_TEXTURE
        if (dissolve != null) shader.dissolveScale = dissolve.scale
        shader.perFaceLight = if (solid) false else perFace
        shader.swirl(swirl ?: scroll, eyes)
        shader.cutout = if (solid || pattern) 0.0f else LightmapSkeletalShader.CUTOUT
        draw(shader)
        shader.cutout = LightmapSkeletalShader.CUTOUT
    }

    fun draw(tint: RGBColor, overlay: RGBAColor = OverlayTexture.color()) {
        context.system.reset(faceCulling = false)
        val shader = context.skeletal.shader
        shader.use()
        shader.tint = tint
        shader.overlay = overlay
        draw(shader)
    }

    fun draw(shader: Shader) {
        assert(state == SkeletalModelStates.LOADED) { "Model not loaded: $state" }
        shader.use()
        if (shader is BaseSkeletalShader) context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }

        context.skeletal.upload(this)
        model.mesh.draw()
    }

    fun update(time: ValueTimeMark = now()) {
        transform.reset()
        animation.draw(time)
        transform.transform(matrix.unsafe)
    }

    inline fun update(time: ValueTimeMark = now(), configure: (TransformInstance) -> Unit) {
        transform.reset()
        animation.draw(time)
        configure(transform)
        transform.transform(matrix.unsafe)
    }

    fun update(position: Vec3f, rotation: Vec3f, pivot: Vec3f = Vec3f.EMPTY, matrix: Mat4f? = null) {
        this.matrix.apply {
            clearAssign()

            translateAssign(position)
            translateAssign(pivot)
            rotateRadAssign(rotation)
            translateAssign(-pivot)
        }

        if (matrix != null) {
            Mat4Operations.times(matrix, this.matrix.unsafe, this.matrix)
        }
    }

    fun update(rotation: Vec3f, matrix: Mat4f? = null) {
        update(Vec3f.EMPTY, rotation, matrix = matrix)
    }

    fun update(position: BlockPosition, rotation: Vec3f) {
        val position = MVec3f(position - context.camera.offset.offset)
        position.x += 0.5f; position.z += 0.5f // models origin is the center of block origin
        update(position.unsafe, rotation, BLOCK_PIVOT)
    }

    companion object {
        private val WHITE = RGBAColor(0xFF, 0xFF, 0xFF, 0xFF)
        private val PLAIN = PackModels.Style()
        private val BLOCK_PIVOT = Vec3f(0.0f, 0.5f, 0.0f)
        private val OPAQUE = RenderSettings(faceCulling = false)
        private val CULLED = RenderSettings(faceCulling = true)

        /** rendering/shaders-core, Blend functions: the entity translucent pipelines blend translucent with culling off. */
        val TRANSLUCENT = DefaultSettings.TRANSLUCENT.copy(faceCulling = false)

        /** The eyes render type: translucent blend, back faces culled, no depth write. */
        val EYES = DefaultSettings.TRANSLUCENT.copy(faceCulling = true, depthMask = false)

        /** The entity translucent emissive render type: translucent blend, both faces, no depth write. */
        private val EMISSIVE = TRANSLUCENT.copy(depthMask = false)

        /** Translucent blend with back faces culled: ghost bodies and other culled translucent draws. */
        val TRANSLUCENT_CULLED = DefaultSettings.TRANSLUCENT.copy(faceCulling = true)

        val PATTERN = TRANSLUCENT_CULLED.copy(depthMask = false)

        /** The energy swirl's additive blend adds both color and alpha. */
        val ADDITIVE = RenderSettings(blending = true, sourceRGB = BlendingFunctions.ONE, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE, faceCulling = false)

        fun settings(blending: Boolean, culled: Boolean = false, emissive: Boolean = false) = when {
            emissive && blending && !culled -> EMISSIVE
            !culled -> if (blending) TRANSLUCENT else OPAQUE
            blending -> TRANSLUCENT_CULLED
            else -> CULLED
        }

        /** The texture matrix translating the texture coordinate by [offset], identity without one. */
        fun swirlMatrix(offset: Vec2f?): Mat4f {
            if (offset == null) return Mat4f()
            val matrix = MMat4f()
            matrix[0, 3] = offset.x
            matrix[1, 3] = offset.y
            return matrix.unsafe
        }

        /** The effective shader light of a draw: full-bright for eyes, emissive layers and energy swirls, otherwise [light]. */
        fun effectiveLight(light: LightLevel, eyes: Boolean = false, emissive: Boolean = false, swirl: Boolean = false) =
            if (eyes || emissive || swirl) 0xFF else light.raw.toInt()

        /** The render state of a model draw. */
        fun RenderSystem.model(blending: Boolean, glint: Int, decal: Boolean, eyes: Boolean, emissive: Boolean, culled: Boolean, swirl: Boolean = false, pattern: Boolean = false, solid: Boolean = false) = when {
            eyes -> set(EYES)
            swirl -> set(ADDITIVE)
            glint and ItemGlint.OVERLAY != 0 -> reset(faceCulling = false, blending = true, sourceRGB = BlendingFunctions.SOURCE_COLOR, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.ZERO, destinationAlpha = BlendingFunctions.ONE, depth = DepthFunctions.EQUAL, depthMask = false)
            decal -> reset(faceCulling = false, blending = blending, depth = DepthFunctions.EQUAL, depthMask = false)
            pattern -> set(PATTERN)
            solid -> set(CULLED)
            else -> set(settings(blending, culled, emissive))
        }

        /** Draws with [texture] in place of the mesh's own, or with that one. */
        fun AbstractLightmapSkeletalShader.override(texture: TextureOverride?) {
            this.texture = texture?.texture?.shaderId ?: AbstractLightmapSkeletalShader.NO_TEXTURE
            if (texture == null) return
            textureScale = texture.scale
            textureOffset = texture.offset
        }

        /** Sets the texture matrix and cardinal lighting of an energy swirl or wind scroll translated by [offset], or of [eyes] without cardinal lighting. */
        fun AbstractLightmapSkeletalShader.swirl(offset: Vec2f?, eyes: Boolean = false) {
            textureMatrix = swirlMatrix(offset)
            cardinalLight = !eyes && offset == null
        }
    }
}
