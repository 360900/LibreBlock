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


package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.OutlinedFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance.Companion.swirl
import org.libreblock.gui.rendering.skeletal.shader.LightmapSkeletalShader

/**
 * Draws code models registered as skeletal models; the renderer submits the frame's draws on its update. The draws are grouped into integer
 * order buckets, each drawn as its own drawable: the buckets of all entities run in ascending order within the layer, so a bucket above 0 draws
 * after every bucket 0 drawable of the layer (name tags included), and a translucent bucket below 0 draws before the bucket 0 shadows.
 */
class ModelDrawFeature(renderer: EntityRenderer<*>, val layer: EntityLayer = EntityLayer.Opaque) : EntityRenderFeature(renderer) {
    class Draw(
        val name: ResourceLocation, val definition: BlockEntityModel, val poses: PoseMap, val matrix: Mat4f, val tint: RGBColor, val light: LightLevel, val alpha: Float = 1.0f, val mode: Mode = Mode.DRAW, val overlay: Int = OverlayTexture.NO_OVERLAY,
        val glint: Int = 0, val texture: SkeletalInstance.TextureOverride? = null, val decal: Boolean = false, outline: Boolean = true, val dissolve: SkeletalInstance.TextureOverride? = null,
        val swirl: Vec2f? = null, val scroll: Vec2f? = null, val order: Int = 0, val eyes: Boolean = false, val emissive: Boolean = false, val culled: Boolean = false,
    ) {
        val separate = separate(mode, glint)
        val outline = outline && !separate
        val effectiveLight get() = SkeletalInstance.effectiveLight(light, eyes, emissive, swirl != null)
    }

    /** How a draw is used: drawn and outlined, only outlined (behavior 14, a glowing invisible body), or only written to depth (the boat water mask). */
    enum class Mode { DRAW, OUTLINE, DEPTH }

    private val context = renderer.renderer.context
    private var pending = ArrayList<Draw>()
    private val all = HashMap<Int, Bucket>()

    /** The draws of this frame, in ascending order bucket, submission order within a bucket. */
    @Volatile
    var draws: List<Draw> = emptyList()
        private set

    /** The buckets holding draws this frame, in ascending order. */
    @Volatile
    var buckets: List<Bucket> = emptyList()
        private set

    fun submit(draw: Draw) {
        pending += draw
    }

    fun commit() {
        val draws = pending.sortedBy { it.order }
        pending = ArrayList(draws.size)
        val buckets = ArrayList<Bucket>(1)
        var start = 0
        while (start < draws.size) {
            val order = draws[start].order
            var end = start + 1
            while (end < draws.size && draws[end].order == order) end++
            buckets += all.getOrPut(order) { Bucket(order) }.apply { this.draws = draws.subList(start, end) }
            start = end
        }
        for (bucket in this.buckets) if (bucket !in buckets) bucket.draws = emptyList()
        this.draws = draws
        this.buckets = buckets
    }

    /** The draws of order bucket [order] this frame. */
    fun draws(order: Int) = all[order]?.draws.orEmpty()

    override fun isVisible() = super.isVisible() && draws.isNotEmpty()

    override fun collect(drawer: EntityDrawer) {
        for (bucket in buckets) drawer += bucket
    }

    override fun unload() {
        super.unload()
        for (bucket in all.values) bucket.unload()
        all.clear()
        buckets = emptyList()
    }

    /** The draws of one order bucket, with their own skeletal instances. */
    inner class Bucket(override val order: Int) : FeatureDrawable, OutlinedFeature {
        override val layer get() = if (order < 0 && this@ModelDrawFeature.layer == EntityLayer.Translucent) EntityLayer.TranslucentBelow else this@ModelDrawFeature.layer
        override val sort get() = SORT
        override val distance2 get() = renderer.distance2
        override val renderer get() = this@ModelDrawFeature.renderer

        @Volatile
        var draws: List<Draw> = emptyList()
            internal set
        private val instances = HashMap<ResourceLocation, ArrayList<SkeletalInstance>>()
        override var outlineInstances: List<OutlinedFeature.Outline> = emptyList()
            private set

        private fun instance(draw: Draw, used: MutableMap<ResourceLocation, Int>): SkeletalInstance? {
            val index = used.merge(draw.name, 1, Int::plus)!! - 1
            val list = instances.getOrPut(draw.name) { ArrayList() }
            while (list.size <= index) list += context.models.skeletal[draw.name]?.createInstance(context)?.apply { load() } ?: break
            val instance = list.getOrNull(index) ?: return null
            instance.matrix.set(draw.matrix)
            instance.updateModel(draw.definition, draw.poses, renderer.renderer.time)
            return instance
        }

        override fun prepare() {
            if (draws.any { it.mode == Mode.DEPTH }) context.transparency.waterMask.submit(::drawWaterMask)
        }

        private fun drawWaterMask() {
            val used = HashMap<ResourceLocation, Int>()
            for (draw in draws) {
                val instance = instance(draw, used) ?: continue
                if (draw.mode != Mode.DEPTH) continue
                context.system.reset(faceCulling = true, blending = true, depthTest = false, depthMask = false, sourceRGB = BlendingFunctions.ONE, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE)
                val shader = context.skeletal.waterMaskShader
                shader.use()
                instance.draw(shader)
            }
        }

        private fun drawDepth(instance: SkeletalInstance, draw: Draw) {
            context.system.reset(faceCulling = false, blending = true, sourceRGB = BlendingFunctions.ZERO, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.ZERO, destinationAlpha = BlendingFunctions.ONE)
            val shader = context.skeletal.lightmapShader
            shader.use()
            shader.light = draw.light.raw.toInt()
            shader.alpha = 1.0f
            shader.glint = 0
            shader.texture = LightmapSkeletalShader.NO_TEXTURE
            shader.dissolve = LightmapSkeletalShader.NO_TEXTURE
            shader.swirl(null)
            instance.draw(shader)
        }

        override fun draw() {
            val used = HashMap<ResourceLocation, Int>()
            val drawn = ArrayList<OutlinedFeature.Outline>(draws.size)
            val masked = context.transparency.waterMask.used
            val translucent = this@ModelDrawFeature.layer == EntityLayer.Translucent
            for (draw in draws) {
                val instance = instance(draw, used) ?: continue
                when (draw.mode) {
                    Mode.DRAW -> instance.draw(draw.light, draw.tint, translucent, draw.alpha, draw.overlay, draw.glint, draw.texture, draw.decal, draw.dissolve, draw.swirl, draw.scroll, draw.eyes, draw.emissive, draw.culled)
                    Mode.OUTLINE -> Unit
                    Mode.DEPTH -> {
                        if (!masked) drawDepth(instance, draw)
                        continue
                    }
                }
                if (draw.outline) drawn += OutlinedFeature.Outline(instance, draw.texture, draw.eyes)
            }
            outlineInstances = drawn
        }

        fun unload() {
            for (instance in instances.values.flatten()) {
                if (instance.state == SkeletalModelStates.LOADED) instance.unload()
            }
            instances.clear()
            outlineInstances = emptyList()
            draws = emptyList()
        }
    }

    companion object {
        private val SORT = Bucket::class.java.hashCode()

        /** The texture translation by ([u], [v]) in the coordinates of [model]'s layer, which the texture may fill only partly. */
        fun offset(context: RenderContext, model: EntityModels.Textured, u: Float, v: Float): Vec2f {
            val end = context.textures.static[model.resource.texture()]?.takeIf { it.uploaded }?.transformUV(Vec2f(1.0f, 1.0f)) ?: Vec2f(1.0f, 1.0f)
            return Vec2f(u * end.x, v * end.y)
        }

        /** Standalone glint always draws with the solid models. */
        fun separate(mode: Mode, glint: Int) = mode == Mode.DRAW && glint and ItemGlint.OVERLAY != 0
    }
}
