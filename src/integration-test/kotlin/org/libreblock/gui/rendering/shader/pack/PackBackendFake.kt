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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.post.PostEffectManager
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.test.ITUtil.allocate
import java.nio.ByteBuffer

/** Has nothing to draw with: notes what it shall draw. As the real one it needs the lightmap before a program that reads it is [ready]. */
open class PackBackendFake : PackShaderBackend {
    class Program(val variant: PackShaderVariant) : PackProgram {
        val name get() = variant.name
        override fun delete() = Unit
    }

    /** The texture that is not there */
    var missing: PackSampled? = null
    var lit = false
    val skipped = ArrayList<Triple<PackBatch, Int, Int>>()
    override val busy get() = false
    override var stage = 0
    override var batch = PackBatch.WORLD
    override fun start(source: PackProgramSource) = Unit
    override fun compile(source: PackProgramSource): PackProgram = Program(source.variant)
    override fun set(block: PackBlock, data: ByteBuffer) = Unit
    override fun skip(vertices: Int, stride: Int) { skipped += Triple(batch, vertices, stride) }

    override fun lightmap(pixels: ByteBuffer) { lit = true }

    override fun ready(program: PackProgram, texture: PackSampled?, others: Map<String, PackSampled>) = (missing == null || texture != missing) && (lit || "Sampler2" !in (program as Program).variant.samplers)
    override fun upload(vertices: List<PackVertices>): List<PackPart> = throw AssertionError()
    override fun draw(program: PackProgram, texture: PackSampled?, part: PackPart, order: IntArray?, start: Int, quads: Int, others: Map<String, PackSampled>): Boolean = throw AssertionError()
    override fun draw(program: PackProgram, texture: PackSampled?, vertices: IntArray, first: Int, quads: Int, scissor: PackScissor?, others: Map<String, PackSampled>): Boolean = throw AssertionError()
    override fun shape(program: PackProgram, texture: PackSampled?, vertices: IntArray, count: Int, shape: PackShape, id: Int?, others: Map<String, PackSampled>): Boolean = throw AssertionError()
    override fun sections(program: PackProgram, texture: PackSampled, sections: PackSections, others: Map<String, PackSampled>): Boolean = throw AssertionError()
    override fun pixels(program: PackProgram, size: Int): ByteBuffer = throw AssertionError()

    companion object {
        /** What the block of each frame reads */
        fun RenderContext.packFrame(backend: PackShaderBackend): PackFrame {
            this::window.forceSet(DummyWindow(this))
            this::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply { this::post.forceSet(PostEffectManager(this@packFrame)) })
            return PackFrame(this, backend)
        }
    }
}
