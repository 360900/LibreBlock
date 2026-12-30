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
 * This software is not affiliated with Mojang AB.
 */

package org.libreblock.gui.rendering.system.opengl.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.pack.DirectoryPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.post.*
import org.libreblock.gui.rendering.shader.pack.PackProgram
import org.libreblock.gui.rendering.shader.pack.PackProgramSource
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.PackShaderFiles
import org.libreblock.gui.rendering.shader.pack.PackShaderOptions
import org.libreblock.gui.rendering.shader.pack.PackShaders
import org.libreblock.gui.rendering.shader.pack.check.SpirvCompiler
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.pack.OpenGlPackShaderBackend
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.libreblock.gui.rendering.system.window.Window
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*
import org.lwjgl.system.APIUtil.apiGetFunctionAddress
import org.lwjgl.system.Configuration
import org.lwjgl.util.shaderc.Shaderc
import org.lwjgl.util.spvc.Spvc
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintStream
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Draws post effects in a context of OpenGL 3.3 */
class OpenGlPostBackendTest {
    private class Scene(val system: OpenGlRenderSystem, val backend: OpenGlPostBackend) {
        val from = backend.createTarget(Vec2i(SIZE, SIZE), false)
        val to = backend.createTarget(Vec2i(SIZE, SIZE), false)

        /** The bytes of a pixel that [program] draws from a target of one colour */
        fun draw(program: PostProgram): List<Int> {
            backend.clear(from, floatArrayOf(0.2f, 0.4f, 0.6f, 1.0f))
            backend.clear(to, floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f))
            backend.draw(program, to, listOf(PostSampler("In", from, false, false)), mapOf("BlitConfig" to WHITE.duplicate()), PostBlend.NONE)
            backend.bind(to)
            val pixel = BufferUtils.createByteBuffer(4)
            glReadPixels(SIZE / 2, SIZE / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel)
            return List(4) { pixel.get(it).toInt() and 0xFF }
        }
    }

    private fun scene(files: () -> PackShaderFiles, integration: (OpenGlRenderSystem) -> PackProgram? = { null }, action: Scene.() -> Unit) = OffscreenGl.use {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        context::thread.forceSet(Thread.currentThread())
        val unbox = Vec2i::class.java.getMethod("unbox-impl") // a value class: its functions return what is in it
        val size: Any = Vec2i(SIZE, SIZE)
        context::window.forceSet(Proxy.newProxyInstance(Window::class.java.classLoader, arrayOf(Window::class.java)) { _, method, _ -> if (method.returnType == unbox.returnType) unbox.invoke(size) else null } as Window)
        Rendering.runInContext(context) {
            val system = OpenGlRenderSystem(context, log = false).also { context::system.forceSet(it) }
            val program = integration(system)
            Scene(system, OpenGlPostBackend(system, files) { program }).action()
            assertEquals(GL_NO_ERROR, glGetError())
        }
    }

    private val pass = PostPass(minecraft("core/screentriangle"), minecraft("post/blit"), listOf(PostInput.Target("In", PostEffectDefinition.MAIN)), PostEffectDefinition.MAIN, mapOf("BlitConfig" to listOf(UniformValue(UniformType.VEC4, DoubleArray(4) { 1.0 }))))

    private fun pack(vararg files: Pair<ResourceLocation, String>) = PackShaderFiles(Any(), files.toMap())

    /** Those with a pack in [folder] that has [files] */
    private fun assets(folder: Path, vararg files: Pair<ResourceLocation, String>): SessionAssetsManager {
        val game = Files.createDirectories(folder.resolve("game"))
        val root = folder.resolve("pack")
        for ((file, text) in files) root.resolve("assets/${file.namespace}/${file.path}").let { Files.createDirectories(it.parent); Files.writeString(it, text) }
        val packs = listOf(PackSources.vanilla { DirectoryPackResources(game) }, Pack("shaders", "shaders", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { DirectoryPackResources(root) })
        return SessionAssetsManager(AssetsManagerProperties(PackProperties(104))).apply { this.packs = PackStackAssetsManager(IntegratedAssets.DEFAULT, packs).apply { load(null) }.also { this += it } }
    }

    private fun own() = scene({ pack() }) {
        for (name in EFFECTS) {
            val json = OpenGlPostBackendTest::class.java.getResourceAsStream("/assets/minecraft/post_effect/$name.json")!!.reader().readText()
            for (pass in PostEffectParser.parse(json).passes) {
                val source = PostShaderSource.load(pass, emptyMap(), PackShaders::builtin)
                assertTrue(source.code.toList().none { "#extension" in it }, "$name ${pass.fragment}")
                backend.compile(pass).delete()
            }
        }
        assertEquals(OWN, draw(backend.compile(pass)))
    }

    @Test
    fun `the client's own effects do not need the extension`() = own()

    /** The libraries are loaded once for a process */
    @Test
    fun `without the shader compiler the client's own shaders draw and other effects are left out`() = without("shaderc")

    @Test
    fun `without the library that writes the shaders for OpenGL the client's own shaders draw and other effects are left out`() = without("spvc")

    private fun without(library: String) {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val output = Files.createTempFile("libreblock-no-$library", ".log").toFile()
        try {
            val command = listOf(java, "-Xmx512M", "--enable-native-access=ALL-UNNAMED", "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}", "-cp", System.getProperty("java.class.path"), OpenGlPostBackendTest::class.java.name, library)
            val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output).start()
            try {
                assertTrue(process.waitFor(120, TimeUnit.SECONDS), "The child process did not end")
            } finally {
                process.destroyForcibly()
            }
            val text = output.readText()
            assumeTrue("No OpenGL context" !in text)
            assertEquals(0, process.exitValue(), text.takeLast(4000))
            assertTrue(DONE in text, text)
        } finally {
            output.delete()
        }
    }

    /** Runs in a process where only [library] is missing */
    private fun withoutCompiler(library: String) {
        val libraries = mapOf("shaderc" to { apiGetFunctionAddress(Shaderc.getLibrary(), "spvValidateBinary") }, "spvc" to { apiGetFunctionAddress(Spvc.getLibrary(), "spvc_context_create") })
        IntegratedAssets.DEFAULT.load()
        own() // without a pack no library is loaded, so the name still counts
        (if (library == "spvc") Configuration.SPVC_LIBRARY_NAME else Configuration.SHADERC_LIBRARY_NAME).set("${System.getProperty("java.io.tmpdir")}/libreblock-no-$library.missing")
        val missing = SpirvCompiler.missing
        assertTrue(missing != null && "libreblock-no-$library" in missing, "$missing")
        for ((name, load) in libraries) if (name == library) assertFailsWith<LinkageError> { load() } else assertTrue(load() != 0L, name)
        own()
        val custom = PostPass(minecraft("core/screentriangle"), minecraft("post/custom"), pass.inputs, pass.output, pass.uniforms)
        scene({ pack(BLIT to RED, minecraft("shaders/post/custom.fsh") to RED) }) {
            assertEquals(OWN, draw(backend.compile(pass)))
            backend.start(listOf(pass, custom))
            assertTrue(assertFailsWith<PostShaderException> { backend.compile(custom) }.skipped)
            val folder = Files.createTempDirectory("libreblock-shaders")
            assertTrue(PackShaders(system.context, OpenGlPackShaderBackend(system)).prepare(assets(folder, PackText.FAMILY.fragment to RED), PackShaderOptions(false)).run { sources.isEmpty() && errors.isEmpty() && files.supplied })
            folder.toFile().deleteRecursively()
            // no file has it at all: the pack is wrong
            assertFalse(assertFailsWith<PostShaderException> { backend.compile(PostPass(custom.vertex, minecraft("post/none"), custom.inputs, custom.output, custom.uniforms)) }.skipped)
        }
    }

    @Test
    fun `a file of a pack that fails is tried again at every use with what the reload read`() {
        var tries = 0
        val texts = mapOf(BLIT to "syntax error")
        var files = PackShaderFiles(Any(), object : Map<ResourceLocation, String?> by texts {
            override fun get(key: ResourceLocation) = texts[key].also { if (key == BLIT) tries++ }
        })
        var reads = 0
        scene({ files.also { reads++ } }) {
            val program = backend.compile(pass)
            val once = tries
            repeat(2) { assertEquals(OWN, draw(program)) }
            assertEquals(3 * once, tries)
            files = pack(BLIT to RED) // the pack changes while it is used
            assertEquals(OWN, draw(program))
            assertEquals(1, reads)
            program.delete()
            backend.reload()
            val reloaded = backend.compile(pass)
            assertEquals(listOf(255, 0, 0, 255), draw(reloaded))
            assertEquals(2, reads)
            reloaded.delete()
        }
    }

    @Test
    fun `reloads and cancelled joins leave no buffer and no program of a pack behind`() {
        val wide = PostPass(pass.vertex, pass.fragment, pass.inputs, pass.output, pass.uniforms + mapOf("Wide" to listOf(UniformValue(UniformType.VEC4, DoubleArray(4) { 1.0 }))))
        val block = "#version 330\n#extension GL_ARB_separate_shader_objects : require\nlayout(std140) uniform Wide { vec4 Colour; };\nlayout(location = 0) out vec4 fragColor;\nvoid main() { fragColor = Colour; }"
        scene({ pack(BLIT to block) }) {
            fun counts() = listOf<(Int) -> Boolean>(::glIsBuffer, ::glIsProgram, ::glIsShader).map { exists -> (1..2048).count(exists) }
            backend.loadIntegration()
            val before = counts()
            val names = system.nextUniformBufferIndex
            var used = names
            for (round in 0 until 5) {
                val program = backend.compile(wide)
                backend.draw(program, to, listOf(PostSampler("In", from, false, false)), mapOf("Wide" to WHITE.duplicate()), PostBlend.NONE)
                assertTrue(counts()[0] > before[0])
                program.delete()
                backend.reload()
                assertEquals(before, counts(), "reload $round")
                if (round == 0) used = system.nextUniformBufferIndex
                assertEquals(used, system.nextUniformBufferIndex)
            }
            for ((name, value) in listOf("software" to false, "parallel" to true)) system.programs::class.java.getDeclaredField(name).apply { isAccessible = true }.set(system.programs, value)
            for (finished in listOf(false, true)) {
                backend.start(listOf(wide))
                assertEquals(before[1] + 1, counts()[1])
                while (finished && system.programs.busy) Thread.yield()
                system.shader.cancel()
                assertEquals(before, counts(), "a cancelled join, finished: $finished")
            }
        }
    }

    @Test
    fun `passes share a program until the last reference and keep distinct binding orders`() = scene({ pack() }) {
        val pass = PostEffects.COMPOSITE
        val first = backend.compile(pass)
        val second = backend.compile(pass.copy(uniforms = mapOf("BlitConfig" to listOf(UniformValue(UniformType.VEC4, doubleArrayOf(0.0, 1.0, 0.0, 1.0))))))
        assertSame(first, second)
        val handle = first.handle()

        val reordered = backend.compile(pass.copy(
            inputs = listOf(PostInput.Target("Unused", pass.output)) + pass.inputs,
            uniforms = mapOf("UnusedConfig" to emptyList<UniformValue>()) + pass.uniforms,
        ))
        assertNotSame(first, reordered)
        val other = reordered.handle()
        assertEquals(0, glGetUniformi(handle, glGetUniformLocation(handle, "InSampler")))
        assertEquals(1, glGetUniformi(other, glGetUniformLocation(other, "InSampler")))
        assertEquals(blockBinding(handle) + 1, blockBinding(other))

        first.delete()
        assertTrue(glIsProgram(handle))
        val third = backend.compile(pass)
        assertSame(second, third)
        second.delete()
        assertTrue(glIsProgram(handle))
        third.delete()
        assertFalse(glIsProgram(handle))
        assertTrue(glIsProgram(other))
        reordered.delete()
        assertFalse(glIsProgram(other))
        val recompiled = backend.compile(pass)
        assertNotSame(first, recompiled)
        recompiled.delete()
    }

    private fun PostProgram.handle() = javaClass.getDeclaredField("handle").apply { isAccessible = true }.getInt(this)

    private fun blockBinding(program: Int) = glGetActiveUniformBlocki(program, glGetUniformBlockIndex(program, "BlitConfig"), GL_UNIFORM_BLOCK_BINDING)

    @Test
    fun `an effect without its shaders is left out and does not remove the packs`() {
        val effect = """{"targets":{},"passes":[{"vertex_shader":"minecraft:core/screentriangle","fragment_shader":"minecraft:post/custom","inputs":[{"sampler_name":"In","target":"minecraft:main"}],"output":"minecraft:main"}]}"""
        for ((skipped, removed) in listOf(true to 0, false to 1)) {
            val nothing = Proxy.newProxyInstance(PostBackend::class.java.classLoader, arrayOf(PostBackend::class.java)) { _, _, _ -> null } as PostBackend
            val backend = object : PostBackend by nothing {
                override fun compile(pass: PostPass): PostProgram = throw PostShaderException("no", skipped)
            }
            var recoveries = 0
            val effects = PostEffects(backend, { effect }) { recoveries++ }
            assertTrue(effects.apply(listOf(minecraft("custom")), Vec2i(SIZE, SIZE)).isEmpty())
            assertNull(effects.special(minecraft("other"), PostEffects.MAIN_ONLY))
            assertEquals(removed, recoveries)
        }
    }

    @Test
    fun `depths are joined with the checked program of a pack`() {
        val family = PackShaderFamilies.INTEGRATE_DEPTH
        var compiled = 0
        for (pack in listOf(false, true)) scene({ pack() }, { system ->
            val files = pack(family.fragment to DEPTH)
            if (pack) OpenGlPackShaderBackend(system).compile(PackProgramSource.of(family, family.variants.single(), emptyMap(), files)).also { compiled++ } else null
        }) {
            val (target, source) = List(2) { index ->
                system.createFramebuffer(Vec2i(SIZE, SIZE), 1.0f, texture = TextureModes.NEAREST, depth = DepthModes.DEPTH32F, depthTexture = true).apply {
                    init()
                    system.framebuffer = this
                    glClearDepth(if (index == 0) 0.25 else 0.75)
                    system.clear(IntegratedBufferTypes.DEPTH_BUFFER)
                }
            }
            backend.integrateDepth(target, source)
            system.framebuffer = null
            system.framebuffer = target
            val depth = FloatArray(1)
            glReadPixels(SIZE / 2, SIZE / 2, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, depth)
            assertEquals(if (pack) 0.5f else 0.75f, depth[0], 0.001f)
        }
        assertEquals(1, compiled)
    }

    companion object {
        private const val SIZE = 16
        private const val DONE = "drawn without a compiler"
        private val BLIT = minecraft("shaders/post/blit.fsh")
        private const val DEPTH = "#version 330\n#extension GL_ARB_separate_shader_objects : require\nuniform sampler2D InSampler;\nvoid main() { gl_FragDepth = texelFetch(InSampler, ivec2(0), 0).r - 0.25; }"

        /** The process without a compiler */
        @JvmStatic
        fun main(args: Array<String>) {
            val output = PrintStream(FileOutputStream(FileDescriptor.out), true) // the log does not end in time
            try {
                OpenGlPostBackendTest().withoutCompiler(args.single())
                output.println(DONE)
            } catch (error: Throwable) {
                error.printStackTrace(output)
                Runtime.getRuntime().halt(1)
            }
            Runtime.getRuntime().halt(0)
        }

        private const val RED = "#version 330\n#extension GL_ARB_separate_shader_objects : require\nlayout(location = 0) out vec4 fragColor;\nvoid main() { fragColor = vec4(1.0, 0.0, 0.0, 1.0); }"
        private val OWN = listOf(51, 102, 153, 255)
        private val WHITE = UniformValue.pack(listOf(UniformValue(UniformType.VEC4, DoubleArray(4) { 1.0 })))
        private val EFFECTS = listOf("blur", "creeper", "entity_outline", "invert", "spider")
    }
}
