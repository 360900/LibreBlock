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

package org.libreblock.gui.rendering.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import java.nio.ByteBuffer

interface PostBackend {

    fun createTarget(size: Vec2i, depth: Boolean = true): PostRenderTarget

    fun clear(target: PostRenderTarget, color: FloatArray)

    fun loadTexture(location: ResourceLocation): PostSampled

    /** Hands the programs of [passes], and those the backend itself needs, to the driver for a later [compile], without waiting for it. An error is left to [compile]. */
    fun start(passes: List<PostPass>) = Unit

    /**
     * Compiles and validates both stages of a pass against its allowed interface.
     * @throws PostShaderException if a stage does not compile or declares anything outside the interface
     */
    fun compile(pass: PostPass): PostProgram

    /**
     * Draws one full screen triangle into the colour of [output].
     */
    fun draw(program: PostProgram, output: PostRenderTarget, samplers: List<PostSampler>, blocks: Map<String, ByteBuffer>, blend: PostBlend = PostBlend.NONE)

    /** Copies every nonzero depth texel of [source] into the depth attachment of [target]. */
    fun integrateDepth(target: Framebuffer, source: Framebuffer) = Unit
}

interface PostSampled {
    val size: Vec2i

    fun delete() = Unit
}

interface PostRenderTarget : PostSampled {
    val depth: Boolean
}

interface PostProgram {
    fun delete() = Unit
}

class PostSampler(
    val name: String,
    val source: PostSampled,
    val depth: Boolean,
    val bilinear: Boolean,
)

/** [skipped] if nothing is wrong with the shader and its effect is only left out */
class PostShaderException(message: String, val skipped: Boolean = false) : Exception(message)

enum class PostBlend(val sourceRGB: BlendingFunctions, val destinationRGB: BlendingFunctions, val sourceAlpha: BlendingFunctions, val destinationAlpha: BlendingFunctions) {
    NONE(BlendingFunctions.ONE, BlendingFunctions.ZERO, BlendingFunctions.ONE, BlendingFunctions.ZERO),

    /** Colour over the output by source alpha, output alpha kept (entity outline composite) */
    OUTLINE(BlendingFunctions.SOURCE_ALPHA, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, BlendingFunctions.ZERO, BlendingFunctions.ONE),
}
