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
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.testng.Assert.*
import org.testng.annotations.Test
import java.nio.ByteBuffer

@Test(groups = ["rendering"])
class PackShadersIT {
    private class Backend : PackShaderBackend {
        val live = ArrayList<PackShaderVariant>()
        val builtin = ArrayList<PackShaderVariant>()
        var broken: String? = null
        override val busy get() = false
        override val stage get() = 0
        override fun start(source: PackProgramSource) = Unit
        override fun compile(source: PackProgramSource): PackProgram {
            if (source.variant.name == broken && !source.builtin) throw source.failure("broken")
            live += source.variant
            if (source.builtin) builtin += source.variant
            return object : PackProgram {
                override fun delete() { live -= source.variant }
            }
        }

        override fun set(block: PackBlock, data: ByteBuffer) = Unit
        override fun lightmap(pixels: ByteBuffer) = Unit
        override fun draw(program: PackProgram, texture: PackTexture, vertices: IntArray, first: Int, quads: Int, scissor: PackScissor?) = true
    }

    private val assets = MemoryAssetsManager()
    private val backend = Backend()
    private val context = GuiRenderTestUtil.create().context.apply { this::transparency.forceSet(ImprovedTransparency(this)) }
    private val shaders = PackShaders(context, backend)

    private fun sources(): Map<PackShaderFamily, List<PackProgramSource>> {
        val file = PackShaderSource.File("#version 330 core\nvoid main() {}", true)
        val family = org.libreblock.gui.rendering.shader.pack.text.PackText.FAMILY
        return mapOf(family to family.variants.map { variant -> PackProgramSource.of(family, variant) { file } })
    }

    private fun prepared(sources: Map<PackShaderFamily, List<PackProgramSource>>, error: PackShaderException? = null) = PackShaders.Prepared(Any(), sources, error)

    fun `without a file of a pack nothing is compiled`() {
        assets.push(minecraft("shaders/core/text.vsh"), "#version 330 core")
        val prepared = shaders.prepare(assets)
        assertTrue(prepared.sources.isEmpty())
        assertNull(prepared.error)
    }

    fun `a variant of the pass that fails after the reload is the client's own one`() {
        shaders.finish(prepared(sources()))
        backend.broken = "world, transmittance"
        backend.builtin.clear()
        shaders.transparency()
        shaders.transparency()
        assertNotNull(context.packText)
        assertEquals(backend.live.size, 10)
        assertEquals(backend.builtin.map { it.name }, listOf("world, transmittance"))
        backend.broken = null
        shaders.finish(prepared(emptyMap()))
        assertTrue(backend.live.isEmpty())
    }

    fun `every variant that fails is named`() {
        val prepared = prepared(sources())
        backend.broken = "world"
        val family = prepared.sources.keys.single()
        val message = expectThrows(PackShaderException::class.java) { shaders.finish(prepared(mapOf(family to prepared.sources.getValue(family) + prepared.sources.getValue(family).filter { it.variant.name == "world" }))) }.message!!
        assertEquals(message.lines().count { "variant world" in it }, 2)
        backend.broken = null
    }

    fun `the variants of the pass are only compiled with it, and an error keeps none`() {
        val fonts = context.fontRevision
        shaders.finish(prepared(sources()))
        assertNotNull(context.packText)
        assertEquals(backend.live.map { it.stage }, listOf(0, 0, 0, 0))
        assertEquals(context.fontRevision, fonts + 1)

        shaders.finish(prepared(sources()))
        assertEquals(backend.live.size, 4)
        assertEquals(context.fontRevision, fonts + 1)

        backend.broken = "world"
        val error = expectThrows(PackShaderException::class.java) { shaders.finish(prepared(sources())) }
        assertTrue("world" in error.message!!)
        assertTrue(backend.live.isEmpty())
        assertNull(context.packText)
        assertEquals(context.fontRevision, fonts + 2)

        backend.broken = null
        shaders.finish(prepared(sources()))
        assertNotNull(context.packText)
        assertThrows(PackShaderException::class.java) { shaders.finish(prepared(emptyMap(), PackShaderException("missing"))) }
        assertNull(context.packText)
        assertTrue(backend.live.isEmpty())
    }
}

private val PackProgramSource.builtin get() = "fragColor" in fragment.code
