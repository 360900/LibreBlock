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

package org.libreblock.gui.rendering.system.opengl.shader

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlTransparencyTargets
import org.libreblock.gui.rendering.system.opengl.shader.cache.OpenGlProgramCache
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramCompiler
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.libreblock.gui.rendering.system.opengl.vendor.OtherOpenGlVendor
import org.libreblock.gui.rendering.system.window.SharedContext
import org.lwjgl.opengl.GL20.glGetUniformLocation
import org.lwjgl.opengl.GL20.glGetUniformfv
import org.lwjgl.opengl.GL20.glUseProgram
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Collections
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Without a GL context, except for the uniforms of variants: the linked programs come from the cache, and any call of the driver fails the test */
class OpenGlNativeShaderTest {
    private val vertex = libreblock("rendering/shader/test.vsh")
    private val fragment = libreblock("rendering/shader/test.fsh")
    private val files = hashMapOf(vertex to "#version 330 core\nvoid main() {}", fragment to "#version 330 core\nvoid main() {}")
    private var reads = 0

    private inner class Files : AssetsManager {
        override val loaded get() = true
        override fun get(path: ResourceLocation) = getOrNull(path) ?: throw FileNotFoundException("$path")
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path]?.byteInputStream()?.also { reads++ }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation) = takeIf { path in files }
    }

    private fun Any.set(type: Class<*>, name: String, value: Any?) = type.getDeclaredField(name).apply { isAccessible = true }.set(this, value)
    private fun <T> blank(type: Class<T>): T = type.cast(UnsafeUtil.UNSAFE.allocateInstance(type))

    private val system = blank(OpenGlRenderSystem::class.java).also { system ->
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(5))).also { it += Files() }
        val context = blank(RenderContext::class.java)
        context.set(RenderContext::class.java, "_environment", RenderEnvironment(blank(SelectedProfiles::class.java), assets, null))
        system.set(OpenGlRenderSystem::class.java, "context", context)
        system.set(OpenGlRenderSystem::class.java, "vendor", OtherOpenGlVendor)
        system.set(OpenGlRenderSystem::class.java, "textureUnits", TextureUnits())
        system.set(OpenGlRenderSystem::class.java, "programs", OpenGlProgramCache(system))
    }

    @Suppress("UNCHECKED_CAST")
    private fun linked(key: String, program: Int) {
        val warmed = OpenGlProgramCache::class.java.getDeclaredField("warmed").apply { isAccessible = true }.get(system.programs) as MutableMap<String, ArrayDeque<Int>>
        warmed.getOrPut(key) { ArrayDeque() } += program
    }

    /** The programs of the workers need no draw to warm them up, which a context would be needed for */
    @Suppress("UNCHECKED_CAST")
    private fun drawn(programs: IntRange) {
        (OpenGlProgramCache::class.java.getDeclaredField("drawn").apply { isAccessible = true }.get(system.programs) as MutableSet<Int>) += programs
    }

    private fun shader() = OpenGlNativeShader(system, vertex, null, fragment)

    @Test
    fun `a transparency variant receives the last matrix snapshot even after the caller changes its matrix`() = OffscreenGl.use {
        files[vertex] = "#version 330 core\nuniform mat4 uMatrix;\nvoid main() { gl_Position = uMatrix * vec4(1.0); }"
        files[fragment] = "#version 330 core\n// \"libreblock:transparency\"\nout vec4 color;\nvoid main() { color = vec4(1.0); }"
        system.set(OpenGlRenderSystem::class.java, "shader", OpenGlShaderManagement(system))
        val root = shader().apply { load() }
        val variant = OpenGlNativeShader(system, vertex, null, fragment, root).apply { load() }
        try {
            assertTrue(root.transparent)
            val matrix = MMat4f()
            val uploaded = FloatArray(16)
            val location = glGetUniformLocation(variant.program, "uMatrix")
            assertTrue(location >= 0)
            for (x in listOf(4.0f, -7.0f)) {
                root.unsafeUse()
                matrix[0, 3] = x
                val expected = matrix.unsafe._0.array.copyOf()
                root.setMat4f("uMatrix", matrix.unsafe)
                matrix[0, 3] = 0.0f
                variant.unsafeUse()
                root.sync(variant)
                glGetUniformfv(variant.program, location, uploaded)
                assertContentEquals(expected, uploaded)
            }
        } finally {
            glUseProgram(0)
            variant.unload()
            root.unload()
        }
    }

    @Test
    fun `a reload keeps the program of unchanged code`() {
        val shader = shader()
        shader.prepare()
        linked(shader.code!!.key, 7)
        shader.load()
        assertEquals(7, shader.program)

        shader.reload()
        assertTrue(shader.loaded)
        assertEquals(7, shader.program)
        assertNull(shader.code)
    }

    /** The overlay of the reload that recovers from it is drawn with the old program */
    @Test
    fun `a reload that fails keeps the program and the next one works`() {
        val shader = shader()
        shader.prepare()
        linked(shader.code!!.key, 7)
        shader.load()

        val code = files.put(fragment, "#version 330 core\n#include \"libreblock:nowhere\"\nvoid main() {}")!!
        assertFails { shader.reload() }
        assertTrue(shader.loaded)
        assertEquals(7, shader.program)

        files[fragment] = code
        shader.reload()
        assertTrue(shader.loaded)
        assertEquals(7, shader.program)
    }

    /** The HUD of a join is built on several workers while the render thread takes the shaders of a reload */
    @Test
    fun `shaders created on several threads are all known`() {
        val shaders = OpenGlShaderManagement(system)
        val start = CyclicBarrier(4)
        val threads = List(4) {
            thread {
                start.await()
                repeat(5000) { shaders.create(vertex, null, fragment) }
            }
        }
        threads.forEach { it.join() }
        assertEquals(20_000, shaders.takeUnloaded().toSet().size)
    }

    @Test
    fun `only changed code compiles ahead of a reload`() {
        val next = AtomicInteger(10)
        compiler({ next.getAndIncrement() })
        drawn(10..20)
        try {
            val shaders = OpenGlShaderManagement(system)
            val shader = shader()
            shader.prepare()
            linked(shader.code!!.key, 7)
            shader.load()

            fun recompile(): Boolean {
                shader.prepare()
                shaders.recompile(shader)
                val started = shaders.compiling || next.get() > 10
                while (shaders.compiling) Thread.sleep(1)
                return started
            }
            assertFalse(recompile())
            files[fragment] = "#version 330 core\nvoid main() { }"
            assertTrue(recompile())
            assertEquals(7, shader.program)
            assertEquals(11, next.get())
        } finally {
            system.programs.destroy()
        }
    }

    @Test
    fun `a pack that breaks a full-screen shader of improved transparency turns it off until the next try`() {
        val names = listOf("blit", "cull", "composite", "clouds")
        for (name in names) for (type in listOf("vsh", "fsh")) files[libreblock("rendering/shader/transparency/$name/$name.$type")] = "#version 330 core\n// $name\nvoid main() {}"
        val builders = Collections.synchronizedSet(HashSet<Thread>())
        val next = AtomicInteger(10)
        compiler({ builders += Thread.currentThread(); next.getAndIncrement() })
        drawn(10..20)
        try {
            val shaders = OpenGlShaderManagement(system)
            system.set(OpenGlRenderSystem::class.java, "shader", shaders)
            system.context.set(RenderContext::class.java, "system", system)
            val targets = OpenGlTransparencyTargets(system)
            fun ready(): Boolean {
                while (!shaders.prepareStages(targets)) shaders.prepare(false)
                while (shaders.compiling) Thread.sleep(1)
                return targets.ready()
            }
            val cull = libreblock("rendering/shader/transparency/cull/cull.fsh")
            val code = files.remove(cull)!!
            assertFalse(ready())
            assertTrue(shaders.stagesFailed)
            assertFalse(targets.ready(), "not tried every frame")

            files[cull] = code
            shaders.cancelStages()
            assertTrue(ready())
            assertEquals(14, next.get())
            assertFalse(Thread.currentThread() in builders)
            assertEquals(4, shaders.count())

            files -= cull
            shaders.reload() // must not fail for the whole client
            targets.reload()
            assertFalse(ready())
            assertTrue(shaders.stagesFailed)
        } finally {
            system.programs.destroy()
        }
    }

    @Test
    fun `loading takes the prepared code unless a define changed since`() {
        val shader = shader()
        shader.prepare()
        linked(shader.code!!.key, 3)
        reads = 0
        shader.load()
        assertEquals(3, shader.program)
        assertEquals(0, reads)

        val later = shader()
        later.prepare()
        later.defines["LATER"] = "1"
        val expected = shader().apply { defines["LATER"] = "1"; prepare() }.code!!
        linked(expected.key, 4)
        later.load()
        assertEquals(4, later.program)
        assertEquals(expected, later.source)
    }

    private fun compiler(build: () -> Int, delete: (Int) -> Unit = {}): ProgramCompiler {
        val context = object : SharedContext {
            override fun bind() = Unit
            override fun unbind() = Unit
            override fun destroy() = Unit
        }
        return ProgramCompiler(listOf(context), {}, { build() }, delete).also { system.programs.set(OpenGlProgramCache::class.java, "compiler", it) }
    }

    @Test
    fun `ten cancelled joins leave as many programs as one`() {
        val built = AtomicInteger()
        for (file in listOf(vertex, fragment)) files[libreblock("rendering/shader/test/test.${file.path.substringAfter('.')}")] = files[file]!!
        val names = listOf(libreblock("test.vsh"), libreblock("test.fsh"))
        compiler({ built.incrementAndGet() })
        try {
            val shaders = OpenGlShaderManagement(system)
            system.set(OpenGlRenderSystem::class.java, "shader", shaders)
            var forgotten = true
            repeat(10) {
                val join = List(3) { index -> shaders.create(names[0], null, names[1]).also { it.defines["INDEX"] = index / 2 } } // two of the same code
                forgotten = forgotten && shaders.takeUnloaded() == join
                for (shader in join) {
                    shader.prepare()
                    shaders.compile(shader)
                }
                shaders.create(names[0], null, names[1])
                shaders.cancel()
            }
            val jobs = (OpenGlProgramCache::class.java.getDeclaredField("compiling").apply { isAccessible = true }.get(system.programs) as List<*>).size
            assertEquals(3, jobs)
            val end = System.nanoTime() + 5_000_000_000L
            while (built.get() < 3 && System.nanoTime() < end) Thread.sleep(1)
            Thread.sleep(20)
            assertEquals(3, built.get())
            assertTrue(forgotten && shaders.takeUnloaded().isEmpty(), "a join took the shaders of the one before")
        } finally {
            system.programs.destroy()
        }
    }

    /** The join before used other packs */
    @Test
    fun `a second cancelled join frees the programs only the first one needed`() {
        val built = AtomicInteger()
        val deleted = Collections.synchronizedList(ArrayList<Int>())
        compiler({ built.incrementAndGet() }, { deleted += it })
        try {
            val shaders = OpenGlShaderManagement(system)
            for (pack in 1..2) {
                val shader = shader().apply { defines["PACK"] = pack; prepare() }
                shaders.compile(shader)
                val end = System.nanoTime() + 5_000_000_000L
                while (built.get() < pack && System.nanoTime() < end) Thread.sleep(1)
                shaders.cancel()
            }
            val end = System.nanoTime() + 5_000_000_000L
            while (deleted.isEmpty() && System.nanoTime() < end) Thread.sleep(1)
            assertEquals(listOf(1), deleted.toList())
        } finally {
            system.programs.destroy()
        }
    }

    /** The code of a pack that only breaks the variants */
    @Test
    fun `a stage that does not compile turns improved transparency off until the reload`() {
        val include = libreblock("rendering/shader/includes/transparency.glsl")
        files[fragment] = "#version 330 core\n#include \"libreblock:transparency\"\nvoid main() {}"
        files[include] = "void transparency() {}"
        val next = AtomicInteger(10)
        compiler({ next.getAndIncrement() })
        try {
            val shaders = OpenGlShaderManagement(system)
            system.set(OpenGlRenderSystem::class.java, "shader", shaders)
            val shader = shader()
            shader.prepare()
            linked(shader.code!!.key, 7)
            shader.load()
            shaders += object : Shader(shader) {}
            val targets = OpenGlTransparencyTargets(system)
            shaders.takeUnloaded() // the full-screen shaders of the targets have no files here

            fun stagesReady(): Boolean {
                repeat(5000) {
                    if (shaders.prepareStages(targets)) return true
                    if (shaders.stagesFailed) return false
                    shaders.prepare(false)
                    Thread.sleep(1)
                }
                throw AssertionError("never ready")
            }
            val code = files.remove(include)!!
            assertFalse(stagesReady())
            assertFalse(shaders.prepareStages(targets), "not tried every frame")

            system.transparency = targets
            assertEquals(shader, shader.variant(1), "the rest of the frame is drawn without")
            system.transparency = null

            files[include] = code
            shaders.reload()
            assertFalse(shaders.stagesFailed)
            assertTrue(stagesReady())
            assertEquals(3, (1..3).map { shader.variant(it).program }.toSet().size)

            // a shader made after the others got their stages has none before its first draw
            val late = shader().apply { defines["LATE"] = ""; prepare() }
            linked(late.code!!.key, 8)
            late.load()
            files -= include
            system.transparency = targets
            assertEquals(late, late.variant(2))
            system.transparency = null
            assertTrue(shaders.stagesFailed)
        } finally {
            system.programs.destroy()
        }
    }

    @Test
    fun `the stages of improved transparency compile ahead on another thread`() = stages(early = false)

    /** A join starts them before the shaders are loaded, and does not compile them again after it */
    @Test
    fun `the stages of improved transparency start with the shaders of a join`() = stages(early = true)

    private fun stages(early: Boolean) {
        val include = libreblock("rendering/shader/includes/transparency.glsl")
        files[fragment] = "#version 330 core\n#include \"libreblock:transparency\"\nvoid main() {}"
        files[include] = "void transparency() {}"
        val cache = system.programs
        val type = OpenGlProgramCache::class.java
        val builders = Collections.synchronizedSet(HashSet<Thread>())
        val next = AtomicInteger(10)
        val context = object : SharedContext {
            override fun bind() = Unit
            override fun unbind() = Unit
            override fun destroy() = Unit
        }
        cache.set(type, "compiler", ProgramCompiler(listOf(context), {}, { builders += Thread.currentThread(); next.getAndIncrement() }, {}))
        try {
            val shaders = OpenGlShaderManagement(system)
            system.set(OpenGlRenderSystem::class.java, "shader", shaders)
            val shader = shader()
            shader.prepare()
            linked(shader.code!!.key, 7)
            val targets = OpenGlTransparencyTargets(system)
            if (early) {
                val steps = shaders.startStages(listOf(shader), targets)
                assertEquals(3, steps.size)
                for (step in steps) step()
                assertTrue(shaders.compiling || next.get() == 13)
            }
            shader.load()
            assertTrue(shader.transparent)
            shaders += object : Shader(shader) {}

            shaders.takeUnloaded() // the full-screen shaders of the targets have no files here
            var calls = 1
            while (!shaders.prepareStages(targets)) {
                assertTrue(++calls < 5000, "never ready")
                shaders.prepare(false)
                Thread.sleep(1)
            }
            assertEquals(setOf(10, 11, 12), (1..3).map { shader.variant(it).program }.toSet())
            assertEquals(3, (1..3).map { shader.variant(it).source }.toSet().size)
            assertFalse(Thread.currentThread() in builders)
            assertTrue(shaders.prepareStages(targets), "nothing is left to compile")
            assertEquals(13, next.get())
        } finally {
            cache.destroy()
        }
    }
}
