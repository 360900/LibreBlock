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

package org.libreblock.gui.rendering.chunk.transparency

import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.CameraDefinition
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.renderer.renderer.pipeline.world.PipelineElement
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.buffer.frame.WaterMaskTarget
import org.libreblock.gui.rendering.system.base.layer.RenderLayer.OitPhase
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

/**
 * Improved transparency (rendering/terrain rules 86, 87 and 94 to 101, rendering/shaders-core 8 to 16): the pipeline elements of translucent layers (translucent terrain, entity shadows and translucent
 * entity features, translucent particles, weather, the world border, translucent outlines and breaking overlays, and the cloud target) are drawn in each of the depth bounds, transmittance and
 * accumulate stages with their shaders' variants of the stage (OIT_STAGE 1 to 3 of transparency.glsl), then composited over the scene.
 */
class ImprovedTransparency(private val context: RenderContext) {
    val waterMask = WaterMask(context)
    private var targets: TransparencyTargets? = null
    private var unavailable = false
    private var failed = false
    @Volatile
    private var ready = false

    /** The option is on and wireframe terrain is off; off without an environment */
    val enabled: Boolean get() = (context.environmentOrNull ?: context.session?.let { context.environment })?.profiles?.gui?.hud?.oit == true && active(true, context.framebuffer.world.polygonMode)

    /** [enabled], the render system has the targets and the shaders have their variants, which it compiles without stopping the frames that ask */
    val active: Boolean
        get() {
            if (!enabled) {
                unavailable = false // Retry a failed allocation on the next enable, not every frame.
                ready = false
                if (Thread.currentThread() === context.thread) stop()
                return false
            }
            val targets = targets() ?: return false
            if (!ready && Thread.currentThread() === context.thread) ready = context.system.shader.prepareStages(targets)
            if (context.system.shader.stagesFailed) {
                ready = false
                if (Thread.currentThread() === context.thread) fail()
            }
            return ready
        }

    /** Off: the memory is free, and shaders that did not compile are tried again once it is on */
    private fun stop() {
        failed = false
        if (context.system.shader.stagesFailed) context.system.shader.cancelStages()
        free()
    }

    /** The packs broke a shader of the pass: the option stays on, so the player is told, once */
    private fun fail() {
        free()
        if (failed) return
        failed = true
        context.queue += {
            val language = IntegratedLanguage.LANGUAGE
            context.renderer[GUIRenderer]?.systemToast(language.forceTranslate(FAILED_TITLE), language.forceTranslate(FAILED_MESSAGE), long = true)
        }
    }

    private fun free() {
        targets?.takeIf { it.stage == 0 }?.free()
    }

    /** The targets if the pass is on, to start its shaders ahead of [prepare] */
    fun allocate() = if (enabled) targets() else null

    /** Readies the pass while a world loads; true when there is nothing left to wait for */
    fun prepare() = active || !enabled || unavailable || context.system.shader.stagesFailed

    /** The shaders were reloaded: the changed ones have no variants */
    fun reload() {
        ready = false
        failed = false
        targets?.reload()
    }

    private fun targets(): TransparencyTargets? {
        targets?.let { return it }
        if (unavailable) return null
        return try {
            context.system.createTransparencyTargets().also { targets = it } ?: null.also { unavailable = true }
        } catch (error: Exception) {
            unavailable = true
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Improved transparency is not available: $error" }
            null
        }
    }

    /** Clears the cloud target and draws the clouds into it with [draw] (rendering/sky rule 39b) */
    fun clouds(draw: () -> Unit) {
        val targets = targets() ?: return
        if (!targets.ready()) {
            ready = false
            return draw() // the rest of the frame is drawn without the pass
        }
        val framebuffer = context.framebuffer.world.framebuffer
        targets.clouds(framebuffer)
        draw()
        targets.finishClouds(framebuffer)
    }

    /** The targets while clouds are drawn into one of them, which improved terrain fog reads */
    val clouds: TransparencyTargets? get() = targets?.takeIf { enabled && ready }

    fun fog(shader: NativeShader) {
        val clouds = clouds
        val color = clouds?.cloudUnit ?: -1
        val depth = clouds?.cloudDepthUnit ?: -1
        shader.setUInt("uFogClouds", color)
        shader.setUInt("uFogCloudDepth", depth)
        if (clouds == null) return
        val single = "SINGLE_TEXTURE" in shader.defines
        shader.setTexture(if (single) "uFogCloudImage" else "uTextures[$color]", color)
        shader.setTexture(if (single) "uFogCloudDepthImage" else "uTextures[$depth]", depth)
    }

    /** Draws the cloud target as a layer of the current stage (rule 101) */
    fun drawClouds() {
        targets?.takeIf { it.stage != 0 }?.drawClouds()
    }

    private fun inPass(element: PipelineElement) = element.layer.transparency.inPass(true) && element.layer.oitPhase < OitPhase.SEE_THROUGH

    /** Runs the pass elements' preparation before the solid pass, which fogs terrain towards the cloud target. */
    fun prepare(elements: Array<PipelineElement>) {
        for (element in elements) if (inPass(element)) element.prepare?.invoke()
    }

    /** Draws the pass elements in every geometry stage, then composites */
    fun draw(elements: Array<PipelineElement>) {
        val targets = targets() ?: return
        val drawn = elements.filter { inPass(it) && !it.skipped() }
        if (drawn.isEmpty()) return
        if (!targets.ready()) {
            ready = false
            return stage(drawn)
        }
        val framebuffer = context.framebuffer.world.framebuffer
        targets.bounds(framebuffer, depthTerms(CameraDefinition.NEAR_PLANE, context.camera.matrix.far, context.system.zeroToOneDepth))
        stage(drawn)
        targets.cull()
        targets.transmittance()
        stage(drawn)
        targets.accumulate()
        stage(drawn)
        targets.composite(framebuffer)
    }

    private fun stage(elements: List<PipelineElement>) {
        context.system.shader.shader = null
        for (element in elements) element.draw(context)
    }

    fun unload() {
        waterMask.unload()
        targets?.unload()
        targets = null
        unavailable = false
        failed = false
        ready = false
    }

    companion object {
        private val FAILED_TITLE = libreblock("improved_transparency.failed.title")
        private val FAILED_MESSAGE = libreblock("improved_transparency.failed.message")
        const val STAGES = 3
        const val BINS_COUNT = 8

        /** Rule 87 */
        fun active(option: Boolean, polygonMode: PolygonModes) = option && polygonMode == PolygonModes.FILL

        /** The defines of a shader's variant of [stage] (0 to 2) reading the culled depth bounds and the bins from the units [bounds] and [bins] of uTextures */
        fun defines(stage: Int, bounds: Int, bins: Int) = mapOf("OIT_STAGE" to "${stage + 1}", "OIT_BOUNDS" to "$bounds", "OIT_BINS" to "$bins")

        /** (P[3][2], P[2][2], 1 for depth range −1..1 else 0) of the world projection, for linear depth P[3][2] ÷ (d + P[2][2]) (rule 95) */
        fun depthTerms(near: Float, far: Float, zeroToOne: Boolean): FloatArray {
            val projection = CameraUtil.perspective(1.0f, 1.0f, near, far, zeroToOne)
            return floatArrayOf(projection[2, 3], projection[2, 2], if (zeroToOne) 0.0f else 1.0f)
        }

        /** Rule 95: linear depth of device depth [p] */
        fun linear(p: Float, depth: FloatArray): Float = depth[0] / ((if (depth[2] > 0.5f) (p - 0.5f) * 2.0f else p) + depth[1])

        /** Rule 97: linear depth [z] within the bounds [nearest] to [farthest], 10 blocks taking three quarters of a long range */
        fun normalized(z: Float, nearest: Float, farthest: Float): Float {
            val range = maxOf(farthest - nearest, 0.0001f)
            val w = (z - nearest).coerceIn(0.0f, range)
            if (0.75f * range <= 10.0f) return w / range
            if (w <= 10.0f) return w / 10.0f * 0.75f
            return 0.75f + (w - 10.0f) / (range - 10.0f) * 0.25f
        }

        /** Rule 98 */
        fun absorbance(alpha: Float) = (-ln(maxOf(1.0f - alpha, 0.0001f))).coerceIn(0.0f, 4.0f)

        /** Rule 98: the bins one fragment adds at normalized depth [n] */
        fun bins(alpha: Float, n: Float): FloatArray {
            val own = absorbance(alpha)
            val b = n * 7.0f
            val index = floor(b).toInt()
            return FloatArray(BINS_COUNT) { if (it > index) own else if (it == index) own * (1.0f - (b - index)) else 0.0f }
        }

        /** Rule 99: front transmittance of a fragment of absorbance [own] at normalized depth [n] over the summed [bins] */
        fun transmittance(bins: FloatArray, own: Float, n: Float): Float {
            if (bins[7] == 0.0f) return 1.0f
            val b = n * 7.0f
            val index = floor(b).toInt().coerceIn(0, 7)
            val fraction = b - floor(b)
            val current = bins[index] - own * (1.0f - fraction)
            val previous = if (index >= 1) bins[index - 1] else 0.0f
            val front = previous + (if (b >= 8.0f) 1.0f else fraction) * (current - previous)
            return exp(-front).coerceIn(0.0001f, 1.0f)
        }

        /** Rule 99: what a fragment of [color] at normalized depth [n] adds to the accumulation over the summed [bins]; an [additive] surface adds its light without coverage and without dimming itself */
        fun accumulate(color: Vec4f, bins: FloatArray, n: Float, additive: Boolean = false): Vec4f {
            val transmittance = transmittance(bins, if (additive) 0.0f else absorbance(color.w), n)
            return Vec4f(color.x * color.w * transmittance, color.y * color.w * transmittance, color.z * color.w * transmittance, if (additive) 0.0f else color.w * transmittance)
        }

        /** Rule 100: the composited colour of a pixel from its last bin and accumulation, null when it is discarded */
        fun composite(last: Float, accumulated: Vec4f): Vec4f? {
            val total = if (last == 0.0f) 1.0f else exp(-last).coerceIn(0.0001f, 1.0f)
            val coverage = 1.0f - if (total < 0.02f) 0.0f else total
            if (coverage < 0.00001f && accumulated.x + accumulated.y + accumulated.z < 0.00001f) return null
            val scale = if (accumulated.w > 0.00001f) coverage / accumulated.w else 1.0f
            return Vec4f(accumulated.x * scale, accumulated.y * scale, accumulated.z * scale, coverage)
        }
    }
}

class WaterMask(private val context: RenderContext) {
    private var target: WaterMaskTarget? = null; private var unavailable = false; private var drawn = false
    private val draws = ArrayList<() -> Unit>()
    private val models = ArrayList<SkeletalInstance>()

    /** True when this frame's submitted geometry was drawn into the water mask target. */
    val used: Boolean get() = drawn

    fun submit(draw: () -> Unit) { draws += draw }

    fun submit(model: SkeletalInstance) { models += model }

    private fun clear() { draws.clear(); models.clear() }

    fun pass(framebuffer: Framebuffer) {
        drawn = false
        if (draws.isEmpty() && models.isEmpty()) return
        val target = targets() ?: return clear()
        drawn = true; target.begin(framebuffer); for (draw in draws) draw(); if (models.isNotEmpty()) context.skeletal.batch.drawWaterMask(models); clear(); target.finish(framebuffer)
    }

    /** The texture unit of the target if something was drawn into it in this frame, else -1 */
    val unit get() = if (drawn) target?.unit ?: -1 else -1

    fun apply(shader: NativeShader) {
        val unit = unit
        shader.setUInt("uWaterMask", unit)
        if (unit >= 0) shader.setTexture("uTextures[$unit]", unit)
    }

    private fun targets(): WaterMaskTarget? {
        target?.let { return it }
        if (unavailable) return null
        return try {
            context.system.createWaterMaskTarget().also { target = it } ?: null.also { unavailable = true }
        } catch (error: Exception) {
            unavailable = true; Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Water mask is not available: $error" }; null
        }
    }

    fun unload() { target?.unload(); target = null; unavailable = false; drawn = false; clear() }
}
