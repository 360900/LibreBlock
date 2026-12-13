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
 * The targets and full-screen draws of the improved transparency pass (rendering/terrain rules 94 to 101) over the depth of a framebuffer.
 * The stages draw their geometry between the calls; it tests depth greater or equal without writing it and keeps back faces culled.
 */
interface TransparencyTargets {
    /** The unit of uTextures holding the culled depth bounds (layer 0) */
    val boundsUnit: Int

    /** The unit of uTextures holding the eight transmittance bins, four per layer */
    val binsUnit: Int

    /** Clears the targets of [framebuffer] and binds the depth bounds target, blended by per-channel maximum */
    fun bounds(framebuffer: Framebuffer)

    /** Copies the depth bounds and culls behind the nearest near-opaque fragment (rule 96); [depth] is (P[3][2], P[2][2], 1 for depth range −1..1 else 0) */
    fun cull(depth: FloatArray)

    /** Binds the transmittance bins, blended additively */
    fun transmittance()

    /** Binds the accumulation target, blended additively */
    fun accumulate()

    /** Composites the accumulated colour over [framebuffer] and writes the nearest depth (rule 100) */
    fun composite(framebuffer: Framebuffer)

    fun unload()
}
