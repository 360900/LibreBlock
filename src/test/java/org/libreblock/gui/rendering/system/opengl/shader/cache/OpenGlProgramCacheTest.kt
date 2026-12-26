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

package org.libreblock.gui.rendering.system.opengl.shader.cache

import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Timeout
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.window.SharedContext
import org.lwjgl.opengl.GL32.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenGlProgramCacheTest {

    @Test
    fun `warmup queries the core input primitive only for geometry programs`() {
        val vertex = ProgramSource.Stage(GL_VERTEX_SHADER, "")
        val fragment = ProgramSource.Stage(GL_FRAGMENT_SHADER, "")
        val plain = ProgramSource(listOf(vertex, fragment))
        assertEquals(GL_TRIANGLES, OpenGlProgramCache.warmupMode(plain) { error("No geometry stage") })

        for ((layout, primitive) in listOf("points" to GL_POINTS, "lines" to GL_LINES)) {
            val geometry = ProgramSource.Stage(GL_GEOMETRY_SHADER, "layout ($layout) in;")
            val source = ProgramSource(listOf(vertex, geometry, fragment))
            val mode = OpenGlProgramCache.warmupMode(source) { parameter ->
                assertEquals(0x8917, parameter, "OpenGL 3.2 core GL_GEOMETRY_INPUT_TYPE")
                primitive
            }
            assertEquals(primitive, mode)
        }
    }

    @Test
    fun `sampler indexing requires an extension that supports the driver path`() {
        val extensions = setOf("GL_ARB_gpu_shader5")
        assertEquals(OpenGlRenderSystem.GPU_SHADER5, OpenGlRenderSystem.samplerIndexingExtension("llvmpipe (LLVM 23.1.7, 256 bits)", extensions))
        assertNull(OpenGlRenderSystem.samplerIndexingExtension("llvmpipe (LLVM 23.1.7, 256 bits)", emptySet()))
        assertNull(OpenGlRenderSystem.samplerIndexingExtension("Mesa Intel(R) Iris(R) Xe Graphics (RPL-P)", extensions))
        val nv = "GL_NV_gpu_shader5"
        assertEquals(nv, OpenGlRenderSystem.samplerIndexingExtension("NVIDIA", extensions + nv))
        assertNull(OpenGlRenderSystem.samplerIndexingExtension("NVIDIA", extensions))
    }

    @Test
    fun `only llvmpipe reserves the unit of later glyph pages`() {
        assertTrue(OpenGlRenderSystem.isLlvmpipe("llvmpipe (LLVM 23.1.7, 256 bits)"))
        assertFalse(OpenGlRenderSystem.isLlvmpipe("softpipe"))
        assertFalse(OpenGlRenderSystem.isLlvmpipe("NVIDIA GeForce RTX 4070/PCIe/SSE2"))
    }

    @Test
    fun `software rasterizers are not warmed`() {
        assertTrue(OpenGlProgramCache.software("llvmpipe (LLVM 23.1.5, 256 bits)"))
        assertTrue(OpenGlProgramCache.software("softpipe"))
        assertTrue(OpenGlProgramCache.software("Google SwiftShader"))
        assertTrue(OpenGlProgramCache.software("Mesa X11 Software Rasterizer"))
        assertFalse(OpenGlProgramCache.software("AMD Radeon RX 7900 XTX (radeonsi, navi31, LLVM 23.1.5, DRM 3.64)"))
        assertFalse(OpenGlProgramCache.software("NVIDIA GeForce RTX 4070/PCIe/SSE2"))
        assertFalse(OpenGlProgramCache.software("Mesa Intel(R) Graphics (ADL GT2)"))
    }

    @Test
    fun `Mesa needs threads of its own to link`() {
        assertTrue(OpenGlProgramCache.blocksLink("4.6 (Core Profile) Mesa 26.3.3-arch1.1"))
        assertFalse(OpenGlProgramCache.blocksLink("4.6.0 NVIDIA 620.85.02"))
        assertFalse(OpenGlProgramCache.blocksLink("4.1 ATI-4.12.1"))
    }

    @Test
    fun `the slow steps of a program are not in one frame`() {
        var now = 0L
        val steps = ArrayList<String>()
        val items = mutableListOf("a" to 34_000_000L, "b" to 1_000_000L, "late" to 0L, "c" to 1_000_000L)
        fun frame(): List<String> {
            steps.clear()
            OpenGlProgramCache.collect(items, { now }, { it.first != "late" }) { (name, cost) ->
                now += cost
                val linked = !linked.add(name)
                steps += if (linked) "draw $name" else "link $name"
                linked
            }
            return steps.toList()
        }
        assertEquals(listOf("link a"), frame())
        assertEquals(listOf("draw a"), frame())
        assertEquals(listOf("link b", "draw b", "link c", "draw c"), frame())
        assertEquals(listOf("late"), items.map { it.first })
    }

    private val linked = HashSet<String>()

    /** A reload in the menus asks for its programs in the same frame that warms those of the next join */
    @Test
    @Timeout(20)
    fun `programs are collected once in a frame`() {
        val context = object : SharedContext {
            override fun bind() = Unit
            override fun unbind() = Unit
            override fun destroy() = Unit
        }
        val go = CountDownLatch(1)
        val cache = OpenGlProgramCache(UnsafeUtil.UNSAFE.allocateInstance(OpenGlRenderSystem::class.java) as OpenGlRenderSystem)
        OpenGlProgramCache::class.java.getDeclaredField("compiler").apply { isAccessible = true }.set(cache, ProgramCompiler(listOf(context), {}, { go.await(); 1 }, {}))
        val compiling = OpenGlProgramCache::class.java.getDeclaredField("compiling").apply { isAccessible = true }.get(cache) as List<*>
        try {
            cache.compile(ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, "a"))), draw = false)
            assertTrue(cache.busy)
            go.countDown()
            val job = compiling.single()!!.let { pending -> pending::class.java.getDeclaredField("job").apply { isAccessible = true }.get(pending) as ProgramCompiler.Job }
            while (!job.done) Thread.sleep(1)
            cache.frame(warm = true)
            assertEquals(1, compiling.size)
            cache.frame(warm = true)
            assertEquals(0, compiling.size)
        } finally {
            cache.destroy()
        }
    }

    /** Without a GL context, so a call of the driver on this thread fails the test */
    @Test
    fun `two shaders of the same code both get a program the compiler linked`() {
        val context = object : SharedContext {
            override fun bind() = Unit
            override fun unbind() = Unit
            override fun destroy() = Unit
        }
        val programs = AtomicInteger()
        val cache = OpenGlProgramCache(UnsafeUtil.UNSAFE.allocateInstance(OpenGlRenderSystem::class.java) as OpenGlRenderSystem)
        val compiler = ProgramCompiler(listOf(context), {}, { programs.incrementAndGet() }, {})
        OpenGlProgramCache::class.java.getDeclaredField("compiler").apply { isAccessible = true }.set(cache, compiler)
        try {
            val source = ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, "same")))
            repeat(2) { cache.compile(source) }
            val jobs = (OpenGlProgramCache::class.java.getDeclaredField("compiling").apply { isAccessible = true }.get(cache) as List<*>).size
            assertEquals(2, jobs)
            val end = System.nanoTime() + 5_000_000_000L
            while (programs.get() < 2 && System.nanoTime() < end) Thread.sleep(1)
            assertEquals(setOf(1, 2), setOf(cache.link(source, listOf("a"), "a"), cache.link(source, listOf("b"), "b")))
        } finally {
            cache.destroy()
        }
    }

    @Test
    fun `preloading a shared program twice before linking submits one job`() {
        val context = object : SharedContext {
            override fun bind() = Unit
            override fun unbind() = Unit
            override fun destroy() = Unit
        }
        val go = CountDownLatch(1)
        val cache = OpenGlProgramCache(UnsafeUtil.UNSAFE.allocateInstance(OpenGlRenderSystem::class.java) as OpenGlRenderSystem)
        val compiler = ProgramCompiler(listOf(context), {}, { go.await(); 1 }, {})
        OpenGlProgramCache::class.java.getDeclaredField("compiler").apply { isAccessible = true }.set(cache, compiler)
        val compiling = OpenGlProgramCache::class.java.getDeclaredField("compiling").apply { isAccessible = true }.get(cache) as List<*>
        try {
            val source = ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, "shared")))
            cache.preload(source)
            assertTrue(cache.busy)
            cache.preload(source)
            assertEquals(1, compiling.size)
            cache.cancel()
            cache.preload(source)
            assertEquals(1, compiling.size, "the next join takes the surviving pending program")
        } finally {
            go.countDown()
            cache.destroy()
        }
    }
}
