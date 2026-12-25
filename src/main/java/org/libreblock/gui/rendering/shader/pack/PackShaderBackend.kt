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

package org.libreblock.gui.rendering.shader.pack

import java.nio.ByteBuffer

interface PackProgram {
    fun delete()
}

/** The texture of a sampler: the layer of a shader texture [id], read as its red channel alone with [intensity] */
data class PackTexture(val id: Int, val intensity: Boolean = false)

/** A rectangle of the framebuffer in pixels, from its bottom left corner */
data class PackScissor(val x: Int, val y: Int, val width: Int, val height: Int)

/** Draws with shaders of resource packs; everything but [start] and [busy] is for the render thread */
interface PackShaderBackend {
    /** What this device defines for every shader */
    val defines: Map<String, String> get() = emptyMap()

    /** Whether a program that was [started][start] is still compiled */
    val busy: Boolean

    /** The stage of the improved transparency pass that is drawn, 0 outside of it */
    val stage: Int

    /** Has the driver compile [source] for a later [compile] */
    fun start(source: PackProgramSource)

    /** Throws a [PackShaderException] unless [source] compiles, links and only uses what its variant has */
    fun compile(source: PackProgramSource): PackProgram

    /** The std140 [data] of [block] for the next draws */
    fun set(block: PackBlock, data: ByteBuffer)

    /** The 16 by 16 RGBA pixels of the lightmap, block light to the right and sky light down */
    fun lightmap(pixels: ByteBuffer)

    /**
     * Draws [quads] quads of [vertices], laid out as the inputs of the family, from the vertex [first] on, with the render state that is set; the shader in use stays the same.
     * False if there is no [texture] to draw with.
     */
    fun draw(program: PackProgram, texture: PackTexture, vertices: IntArray, first: Int, quads: Int, scissor: PackScissor? = null): Boolean
}
