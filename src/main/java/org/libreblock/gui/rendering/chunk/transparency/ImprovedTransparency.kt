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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.CameraDefinition
import org.libreblock.gui.rendering.chunk.shader.TerrainShader
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

/**
 * Improved transparency (rendering/terrain rules 87 and 94 to 101): translucent terrain goes through the depth bounds, transmittance and accumulate stages
 * (one terrain shader each, OIT_STAGE 1 to 3 of transparency.glsl), then is composited over the scene. Other translucent geometry keeps classic blending.
 */
class ImprovedTransparency(private val context: RenderContext, private val shaders: List<TerrainShader>) {
    private var targets: TransparencyTargets? = null
    private var unavailable = false

    /** The option is on and wireframe terrain is off */
    val enabled: Boolean get() = context.environment.profiles.gui.hud.oit && active(true, context.framebuffer.world.polygonMode)

    /** [enabled] and the render system has the targets */
    val active: Boolean get() = enabled && targets() != null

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

    /** Runs the pass, [geometry] drawing the translucent terrain with the shader of each stage after it is in use. */
    fun draw(geometry: (TerrainShader) -> Unit) {
        val targets = targets() ?: return
        val framebuffer = context.framebuffer.world.framebuffer
        val depth = depthTerms(CameraDefinition.NEAR_PLANE, context.camera.matrix.far, context.system.zeroToOneDepth)
        targets.bounds(framebuffer)
        stage(0, targets, depth, geometry)
        targets.cull(depth)
        targets.transmittance()
        stage(1, targets, depth, geometry)
        targets.accumulate()
        stage(2, targets, depth, geometry)
        targets.composite(framebuffer)
    }

    private fun stage(index: Int, targets: TransparencyTargets, depth: FloatArray, geometry: (TerrainShader) -> Unit) {
        val shader = shaders[index]
        shader.use()
        val native = shader.native
        native.setVec3f(DEPTH, Vec3f(depth[0], depth[1], depth[2]))
        if (index >= 1) {
            native.setUInt(BOUNDS, targets.boundsUnit)
            native.setTexture("uTextures[${targets.boundsUnit}]", targets.boundsUnit)
        }
        if (index >= 2) {
            native.setUInt(BINS, targets.binsUnit)
            native.setTexture("uTextures[${targets.binsUnit}]", targets.binsUnit)
        }
        geometry(shader)
    }

    fun unload() {
        targets?.unload()
        targets = null
    }

    companion object {
        const val STAGES = 3
        private const val DEPTH = "uOitDepth"
        private const val BOUNDS = "uOitBounds"
        private const val BINS = "uOitBins"
        const val BINS_COUNT = 8

        /** Rule 87 */
        fun active(option: Boolean, polygonMode: PolygonModes) = option && polygonMode == PolygonModes.FILL

        /** The defines of the terrain shader of [stage] (0 to 2) */
        fun defines(stage: Int) = mapOf("OIT_STAGE" to "${stage + 1}")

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
