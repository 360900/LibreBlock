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

package org.libreblock.gui.rendering.system.base.buffer.frame

/**
 * The targets and full-screen draws of the improved transparency pass (rendering/terrain rules 94 to 101, rendering/shaders-core 9 to 16) over the depth of a framebuffer.
 * The geometry of each stage is drawn between the calls with the shaders' variants of that stage; blending, the depth function and mask and the depth bias stay as the stage set them.
 */
interface TransparencyTargets {
    val cloudUnit: Int
    val cloudDepthUnit: Int

    /** The geometry stage being drawn: 1 depth bounds, 2 transmittance, 3 accumulate, 0 outside of them */
    val stage: Int

    /** Loads what the full-screen draws need; false when that fails, then nothing else may be called this frame */
    fun ready() = true

    /** The shaders were reloaded: the full-screen ones follow with the next [ready] */
    fun reload() = Unit

    /** Frees the full-size textures, which the next draw makes again */
    fun free() = Unit

    /** Clears the cloud target sized to [framebuffer] to transparent and its own depth to 0 and binds it (rendering/sky rule 39b) */
    fun clouds(framebuffer: Framebuffer)

    /** Restores the world target and exposes the cloud textures for terrain fog and compositing. */
    fun finishClouds(framebuffer: Framebuffer)

    /** Draws the cloud target as one full-screen layer of the current stage at the cloud depth (rule 101) */
    fun drawClouds()

    /** Clears the targets of [framebuffer] and binds the depth bounds target, blended by per-channel maximum; [depth] is (P[3][2], P[2][2], 1 for depth range −1..1 else 0) */
    fun bounds(framebuffer: Framebuffer, depth: FloatArray)

    /** Copies the depth bounds and culls behind the nearest near-opaque fragment (rule 96) */
    fun cull()

    /** Binds the transmittance bins, blended additively */
    fun transmittance()

    /** Binds the accumulation target, blended additively */
    fun accumulate()

    /** Composites the accumulated colour over [framebuffer] and writes the nearest depth (rule 100) */
    fun composite(framebuffer: Framebuffer)

    fun unload()
}

interface WaterMaskTarget {
    val unit: Int
    fun begin(framebuffer: Framebuffer)
    fun finish(framebuffer: Framebuffer)
    fun unload()
}
