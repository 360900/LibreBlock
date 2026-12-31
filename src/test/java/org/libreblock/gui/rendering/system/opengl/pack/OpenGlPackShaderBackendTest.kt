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

package org.libreblock.gui.rendering.system.opengl.pack

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil
import kotlin.math.abs
import kotlin.test.*
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.MatrixHandler
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.camera.fog.FogState
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMesh
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.model.ModelVertices
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.shader.pack.text.PackTextVertices
import org.libreblock.gui.rendering.shader.pack.world.PackSky
import org.libreblock.gui.rendering.shader.pack.world.PackTerrain
import org.libreblock.gui.rendering.sky.SkyGeometry
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramStore
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureData
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.SpriteTransparency
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*
import org.lwjgl.system.MemoryUtil.memAllocFloat
import org.lwjgl.system.MemoryUtil.memAllocInt
import java.lang.reflect.Proxy
import java.nio.file.Files

/** Draws with the shaders of packs in a context of OpenGL 3.3 */
class OpenGlPackShaderBackendTest {
    private class Scene(val context: RenderContext, val system: OpenGlRenderSystem) {
        val backend = OpenGlPackShaderBackend(system)

        fun source(vertex: String, fragment: String, format: PackShaderFamilies.Format, samplers: List<String> = emptyList(), pack: Boolean = true): PackProgramSource {
            val variant = PackShaderVariant("test", emptyMap(), format.inputs.asList(), listOf(PackBlock.GLOBALS, PackBlock.SECTION), samplers)
            val family = PackShaderFamily("test", format.stride, listOf(variant))
            return PackProgramSource.of(family, variant) { PackShaderSource.File(if (it == family.vertex) vertex else fragment, pack) }
        }

        fun program(vertex: String, fragment: String, format: PackShaderFamilies.Format, samplers: List<String> = emptyList()) = backend.compile(source(vertex, fragment, format, samplers))

        /** The bytes of the pixel at [x], [y] */
        fun pixel(x: Int = SIZE / 2, y: Int = SIZE / 2): List<Int> {
            val pixel = BufferUtils.createByteBuffer(4)
            glReadPixels(x, y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel)
            return List(4) { pixel.get(it).toInt() and 0xFF }
        }

        fun clear() = glClear(GL_COLOR_BUFFER_BIT)
    }

    private fun scene(action: Scene.() -> Unit) = OffscreenGl.use {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        context::thread.forceSet(Thread.currentThread())
        Rendering.runInContext(context) {
            val system = OpenGlRenderSystem(context, log = false).also { context::system.forceSet(it) }
            val texture = glGenTextures()
            glBindTexture(GL_TEXTURE_2D, texture)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
            glBindFramebuffer(GL_FRAMEBUFFER, glGenFramebuffers())
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
            glBindTexture(GL_TEXTURE_2D, 0)
            system.viewport = Vec2i(SIZE, SIZE)
            glViewport(0, 0, SIZE, SIZE)
            Scene(context, system).action()
            assertEquals(GL_NO_ERROR, glGetError())
        }
    }

    /** [quads] quads over the whole target, each vertex as [format] with nothing but its position */
    private fun vertices(format: PackShaderFamilies.Format, quads: Int = 1) = PackVertices(format.stride, quads).apply {
        repeat(quads) {
            for ((x, y) in listOf(-1.0f to -1.0f, 1.0f to -1.0f, 1.0f to 1.0f, -1.0f to 1.0f)) {
                add(x, y, 0.0f)
                repeat(format.stride / 4 - 3) { add(0) }
            }
        }
    }

    /** How many buffers, textures, programs, shaders, vertex arrays, framebuffers and samplers there are */
    private fun glCounts() = listOf<(Int) -> Boolean>(::glIsBuffer, ::glIsTexture, ::glIsProgram, ::glIsShader, ::glIsVertexArray, ::glIsFramebuffer, ::glIsSampler).map { exists -> (1..2048).count(exists) }

    @Test
    fun `a checked module draws in OpenGL 3_3 as it was written`() = scene {
        val vertex = "#version 460\nlayout(location = 0) in vec3 Position;\nlayout(location = 0) out vec4 tint;\nlayout(location = 1) flat out int corner;\nvoid main() { gl_Position = vec4(Position, 1.0); corner = gl_VertexIndex * 0 + 51; tint = vec4(0.2, 0.4, 0.6, 0.8); }"
        val fragment = "#version 460\n#if __VERSION__ == 460\n#define SCALE 1.0\n#else\n#define SCALE 0.0\n#endif\nlayout(location = 0) in vec4 other;\nlayout(location = 1) flat in int id;\nlayout(location = 0) out vec4 color;\nvoid main() { color = vec4(other.rg * SCALE, float(id) / 255.0, other.a); }"
        assertTrue(source(vertex, fragment, PackShaderFamilies.PLAIN).code.toList().all { it.startsWith("#version 330\n") })
        val program = program(vertex, fragment, PackShaderFamilies.PLAIN)
        assertTrue(backend.draw(program, null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
        assertEquals(listOf(51, 102, 51, 204), pixel())
    }

    @Test
    fun `values that are split up in another way are matched by location`() = scene {
        val vertex = "#version 460\nlayout(location = 0) in vec3 Position;\nlayout(location = 1) out vec4 parts[2];\nvoid main() { gl_Position = vec4(Position, 1.0); parts[0] = vec4(1.0, 0.0, 0.0, 1.0); parts[1] = vec4(0.0, 1.0, 0.0, 1.0); }"
        val fragment = "#version 460\nlayout(location = 2) in vec4 second;\nlayout(location = 0) out vec4 color;\nvoid main() { color = second; }"
        backend.draw(program(vertex, fragment, PackShaderFamilies.PLAIN), null, vertices(PackShaderFamilies.PLAIN).data, 0, 1)
        assertEquals(listOf(0, 255, 0, 255), pixel())
    }

    @Test
    fun `split values are found beside names with LibreBlock's prefix`() = scene {
        val vertex = "#version 460\nlayout(location = 0) in vec3 Position;\nlayout(location = 1) out vec4 libreblock_parts[2];\nvoid main() { gl_Position = vec4(Position, 1.0); libreblock_parts[0] = vec4(1.0, 0.0, 0.0, 1.0); libreblock_parts[1] = vec4(0.0, 1.0, 0.0, 1.0); }"
        val fragment = "#version 460\nlayout(location = 2) in vec4 second;\nlayout(location = 0) out vec4 color;\nvoid main() { color = second; }"
        assertTrue(backend.draw(program(vertex, fragment, PackShaderFamilies.PLAIN), null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
        assertEquals(listOf(0, 255, 0, 255), pixel())
    }

    @Test
    fun `matrix columns and single element arrays are matched by location`() = scene {
        val vertex = """
            #version 460
            layout(location = 0) in vec3 Position;
            layout(location = 1) out vec2 rg;
            layout(location = 2) out vec2 ba;
            layout(location = 3) flat out uint alpha[1];
            void main() {
                gl_Position = vec4(Position, 1.0);
                rg = vec2(0.2, 0.4);
                ba = vec2(0.6, 1.0);
                alpha[0] = 204u;
            }
        """.trimIndent()
        val fragment = """
            #version 460
            layout(location = 1) in mat2 channels;
            layout(location = 3) flat in uint transparency;
            layout(location = 0) out vec4 color;
            void main() {
                color = vec4(channels[0], channels[1].x, float(transparency) / 255.0);
            }
        """.trimIndent()
        assertTrue(backend.draw(program(vertex, fragment, PackShaderFamilies.PLAIN), null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
        assertEquals(listOf(51, 102, 153, 204), pixel())
    }

    @Test
    fun `names that OpenGL reserves work`() = scene {
        for (word in listOf("packed", "patch", "sample", "precise", "subroutine", "coherent", "restrict", "readonly", "writeonly", "atomic_uint", "resource", "buffer")) {
            val vertex = "#version 330\n#extension GL_ARB_separate_shader_objects : require\nlayout(location = 0) in vec3 Position;\nfloat twice(float $word) { return 2.0 * $word; }\nvoid main() { float un$word = 0.5; gl_Position = vec4(Position, twice(un$word)); }"
            backend.draw(program(vertex, WHITE, PackShaderFamilies.PLAIN), null, vertices(PackShaderFamilies.PLAIN).data, 0, 1)
            assertEquals(listOf(255, 255, 255, 255), pixel(), word)
            clear()
        }
    }

    @Test
    fun `keywords of newer versions work`() = scene {
        val vertex = "#version 400\n#extension GL_ARB_separate_shader_objects : require\nlayout(location = 0) in vec3 Position;\nvoid main() { precise vec4 place = vec4(Position, 1.0); gl_Position = place; }"
        backend.draw(program(vertex, WHITE, PackShaderFamilies.PLAIN), null, vertices(PackShaderFamilies.PLAIN).data, 0, 1)
        assertEquals(listOf(255, 255, 255, 255), pixel())
    }

    @Test
    fun `ids go on in a batch for every format`() = scene {
        val plain = program(ID, SHOW, PackShaderFamilies.COLOR)
        val textured = program(ID, SHOW, PackShaderFamilies.TEXTURE_COLOR)
        backend.batch = PackBatch.INTERFACE
        backend.draw(plain, null, vertices(PackShaderFamilies.COLOR).data, 0, 1)
        assertEquals(0, pixel()[0])
        // 64 bytes are before it: the third vertex of 24 bytes is the first behind them
        backend.draw(textured, null, vertices(PackShaderFamilies.TEXTURE_COLOR).data, 0, 1)
        assertEquals(3, pixel()[0])
        backend.draw(textured, null, vertices(PackShaderFamilies.TEXTURE_COLOR).data, 0, 1)
        assertEquals(7, pixel()[0])
        backend.draw(plain, null, vertices(PackShaderFamilies.COLOR).data, 0, 1)
        assertEquals((3 + 8) * 24 / 16 + 1, pixel()[0])

        backend.batch = PackBatch.HAND // a buffer of its own
        backend.draw(textured, null, vertices(PackShaderFamilies.TEXTURE_COLOR).data, 0, 1)
        assertEquals(0, pixel()[0])
        backend.shape(textured, null, vertices(PackShaderFamilies.TEXTURE_COLOR).data, 4, PackShape.QUADS, id = 20)
        assertEquals(20, pixel()[0])
        backend.frame()
        backend.batch = PackBatch.INTERFACE
        backend.draw(textured, null, vertices(PackShaderFamilies.TEXTURE_COLOR).data, 0, 1)
        assertEquals(0, pixel()[0])
    }

    @Test
    fun `sorting changes the order of the draws and not the ids`() = scene {
        val program = program(ID, SHOW, PackShaderFamilies.COLOR)
        val other = program(ID, SHOW, PackShaderFamilies.TEXTURE_COLOR)
        for ((order, last) in listOf(intArrayOf(0, 1, 2) to 2, intArrayOf(2, 1, 0) to 0, intArrayOf(0, 2, 1) to 1)) {
            backend.frame()
            val (first, second) = backend.upload(listOf(vertices(PackShaderFamilies.COLOR, 3), vertices(PackShaderFamilies.TEXTURE_COLOR, 2)))
            assertEquals(listOf(0, 8), listOf(first.id, second.id))
            assertTrue(backend.draw(program, null, first, order, 0, 3))
            assertEquals(last * 4, pixel()[0])
            assertTrue(backend.draw(program, null, first, order, 0, 1)) // a part of the order
            assertEquals(order[0] * 4, pixel()[0])
            assertTrue(backend.draw(other, null, second, null, 1, 1))
            assertEquals(12, pixel()[0])
        }
    }

    private fun Scene.buffer(vararg ints: Int): TexelBuffer = system.createTexelBuffer(memAllocInt(4).also { data -> ints.forEachIndexed { index, int -> data.put(index, int) } }).apply { init() }

    @Test
    fun `terrain faces keep their numbers when they are sorted`() = scene {
        val vertex = "#version 330\n#extension GL_ARB_separate_shader_objects : require\nuniform usamplerBuffer TerrainVertexBuffer;\nlayout(location = 0) flat out int id;\nvoid main() { int corner = gl_VertexIndex & 3; id = (gl_VertexIndex >> 2) + int(texelFetch(TerrainVertexBuffer, 0).r); gl_Position = vec4(corner == 1 || corner == 2 ? 1.0 : -1.0, corner >= 2 ? 1.0 : -1.0, 0.0, 1.0); }"
        val program = program(vertex, SHOW, PackShaderFamilies.NONE, listOf("TerrainVertexBuffer"))
        val buffer = buffer(100, 0, 0, 0)
        for ((order, last) in listOf(null to 2, intArrayOf(2, 1, 0) to 0, intArrayOf(0, 2, 1) to 1)) {
            val sections = PackSections()
            sections.add(buffer, 3, 0, 0, 0, 1.0f, 0, 0, order)
            assertTrue(backend.sections(program, PackAtlas(TextureAtlasType.BLOCKS), sections))
            assertEquals(100 + last, pixel()[0])
        }
        buffer.unload()
    }

    @Test
    fun `the lightmap keeps its alpha`() = scene {
        val pixels = BufferUtils.createByteBuffer(16 * 16 * 4)
        repeat(256) { pixels.put(it * 4, 10).put(it * 4 + 1, 20).put(it * 4 + 2, 30).put(it * 4 + 3, 40) }
        backend.lightmap(pixels)
        val fragment = "#version 330\n#extension GL_ARB_separate_shader_objects : require\nuniform sampler2D Sampler2;\nlayout(location = 0) out vec4 color;\nvoid main() { color = texelFetch(Sampler2, ivec2(3, 4), 0); }"
        assertTrue(backend.draw(program(PLACE, fragment, PackShaderFamilies.PLAIN, listOf("Sampler2")), null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
        assertEquals(listOf(10, 20, 30, 40), pixel())
    }

    @Test
    fun `every element of a sampler array reads the texture`() = scene {
        val pixels = BufferUtils.createByteBuffer(16 * 16 * 4)
        repeat(256 * 4) { pixels.put(it, 100) }
        backend.lightmap(pixels)
        val fragment = "#version 330\n#extension GL_ARB_separate_shader_objects : require\nuniform sampler2D Sampler2[2];\nuniform sampler2D Sampler1;\nlayout(location = 0) out vec4 color;\nvoid main() { color = vec4(texelFetch(Sampler2[0], ivec2(0), 0).r, texelFetch(Sampler2[1], ivec2(0), 0).r, texelFetch(Sampler1, ivec2(0), 0).r * 0.0, 1.0); }"
        assertTrue(backend.draw(program(PLACE, fragment, PackShaderFamilies.PLAIN, listOf("Sampler1", "Sampler2")), null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
        assertEquals(listOf(100, 100, 0, 255), pixel())
    }

    @Test
    fun `the state of the caller is there after a draw and after a failure`() = scene {
        glEnable(GL_SCISSOR_TEST)
        glScissor(1, 2, 3, 4)
        val program = program(PLACE, WHITE, PackShaderFamilies.PLAIN)
        val box = IntArray(4)
        backend.draw(program, null, vertices(PackShaderFamilies.PLAIN).data, 0, 1, PackScissor(0, 0, SIZE, SIZE))
        glGetIntegerv(GL_SCISSOR_BOX, box)
        assertContentEquals(intArrayOf(1, 2, 3, 4), box)
        assertTrue(glIsEnabled(GL_SCISSOR_TEST))
        glDisable(GL_SCISSOR_TEST)
        backend.draw(program, null, vertices(PackShaderFamilies.PLAIN).data, 0, 1, PackScissor(0, 0, 1, 1))
        assertFalse(glIsEnabled(GL_SCISSOR_TEST))

        // without a texture nothing is drawn
        val sampled = program(PLACE, "#version 330\n#extension GL_ARB_separate_shader_objects : require\nuniform sampler2D Sampler0;\nlayout(location = 0) out vec4 color;\nvoid main() { color = texture(Sampler0, vec2(0.0)); }", PackShaderFamilies.PLAIN, listOf("Sampler0"))
        clear()
        assertFalse(backend.ready(sampled, null))
        assertFalse(backend.draw(sampled, null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
        assertEquals(listOf(0, 0, 0, 0), pixel())
        assertEquals(0, glGetInteger(GL_CURRENT_PROGRAM))

        // a draw that throws
        assertFails { backend.draw(program, null, IntArray(1), 0, 1) }
        assertEquals(0, glGetInteger(GL_CURRENT_PROGRAM))
        assertEquals(GL_NO_ERROR, glGetError())
    }

    @Test
    fun `a shader of a world that was left is not used again`() = scene {
        val old = object : Shader(system.shader.create(minecraft("old"), fragment = minecraft("old"))) {}
        val field = generateSequence<Class<*>>(system.shader::class.java) { it.superclass }.firstNotNullOf { type -> type.declaredFields.firstOrNull { it.name == "shader" } }.apply { isAccessible = true }
        field.set(system.shader, old)
        val program = program(PLACE, WHITE, PackShaderFamilies.PLAIN)
        field.set(system.shader, old)
        assertTrue(backend.draw(program, null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
        assertEquals(listOf(255, 255, 255, 255), pixel())
        assertNull(system.shader.shader)
    }

    @Test
    fun `everything is given back`() = scene {
        fun use() {
            val program = program(ID, SHOW, PackShaderFamilies.COLOR)
            backend.set(PackBlock.GLOBALS, BufferUtils.createByteBuffer(PackBlock.GLOBALS.size))
            backend.lightmap(BufferUtils.createByteBuffer(16 * 16 * 4))
            val sampled = program(PLACE, "#version 330\n#extension GL_ARB_separate_shader_objects : require\nuniform sampler2D Sampler1;\nuniform sampler2D Sampler2;\nlayout(location = 0) out vec4 color;\nvoid main() { color = texture(Sampler1, vec2(0.0)) + texture(Sampler2, vec2(0.0)); }", PackShaderFamilies.PLAIN, listOf("Sampler1", "Sampler2"))
            assertTrue(backend.draw(sampled, null, vertices(PackShaderFamilies.PLAIN).data, 0, 1))
            assertTrue(backend.shape(program, null, vertices(PackShaderFamilies.COLOR).data, 4, PackShape.LINES))
            val screen = program(PLACE_ID, WHITE, PackShaderFamilies.NONE)
            backend.pixels(screen, 16)
            assertFailsWith<PackShaderException> { program(PLACE, "syntax error", PackShaderFamilies.PLAIN) }
            assertFailsWith<PackShaderException> { backend.compile(source("#version 330 core\nsyntax error", WHITE, PackShaderFamilies.PLAIN, pack = false)) }
            for (made in listOf(program, sampled, screen)) made.delete()
        }
        val before = glCounts()
        repeat(20) {
            use()
            backend.release()
            assertEquals(before, glCounts())
        }
        assertTrue(system.nextUniformBufferIndex <= 2)
    }

    @Test
    fun `what the programs in use need stays with them`() = scene {
        val before = glCounts()
        val program = program(ID, SHOW, PackShaderFamilies.COLOR)
        backend.set(PackBlock.FOG, BufferUtils.createByteBuffer(PackBlock.FOG.size)) // no program has it
        backend.draw(program, null, vertices(PackShaderFamilies.COLOR).data, 0, 1)
        backend.release()
        assertEquals(before[0] + 1, glCounts()[0]) // the vertices
        backend.frame()
        assertTrue(backend.draw(program, null, vertices(PackShaderFamilies.COLOR).data, 0, 1))
        assertEquals(0, pixel()[0])
        program.delete()
        backend.release()
        assertEquals(before, glCounts())
    }

    /** What a caller has bound on the first texture units, its vertex array, program, framebuffers and buffers */
    private fun bindings() = List(4) { unit ->
        glActiveTexture(GL_TEXTURE0 + unit)
        listOf(GL_TEXTURE_BINDING_2D, GL_TEXTURE_BINDING_2D_ARRAY, GL_TEXTURE_BINDING_BUFFER).map(::glGetInteger)
    } + listOf(listOf(glGetInteger(GL_VERTEX_ARRAY_BINDING), glGetInteger(GL_CURRENT_PROGRAM), glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), glGetInteger(GL_READ_FRAMEBUFFER_BINDING)), listOf(GL_ARRAY_BUFFER_BINDING, GL_UNIFORM_BUFFER_BINDING, GL_TEXTURE_BUFFER).map(::glGetInteger))

    @Test
    fun `everything the caller has bound is bound again`() = scene {
        val lit = program(PLACE, "${HEAD}uniform sampler2D Sampler0;\nuniform sampler2D Sampler1;\nuniform sampler2D Sampler2;\nuniform isamplerBuffer CloudFaces;\nlayout(location = 0) out vec4 color;\nvoid main() { color = texture(Sampler0, vec2(0.0)) + texture(Sampler1, vec2(0.0)) + texture(Sampler2, vec2(0.0)) + vec4(texelFetch(CloudFaces, 0)); }", PackShaderFamilies.PLAIN, listOf("Sampler0", "Sampler1", "Sampler2", "CloudFaces"))
        val screen = program(PLACE_ID, WHITE, PackShaderFamilies.NONE)
        val array = glGenTextures()
        system.activeTexture(5)
        glBindTexture(GL_TEXTURE_2D_ARRAY, array)
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 4, 4, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
        val texture = PackTexture(5 shl ShaderTextureIds.ARRAY_SHIFT)
        val faces = mapOf("CloudFaces" to PackBytes(ByteArray(3)))
        val buffer = buffer(0, 0, 0, 0)
        for (unit in 0 until 4) {
            system.activeTexture(unit)
            glBindTexture(GL_TEXTURE_2D, glGenTextures())
            glBindTexture(GL_TEXTURE_BUFFER, glGenTextures())
        }
        val vao = glGenVertexArrays()
        glBindVertexArray(vao)
        system.boundVao = vao
        for (target in listOf(GL_ARRAY_BUFFER, GL_UNIFORM_BUFFER, GL_TEXTURE_BUFFER)) glBindBuffer(target, glGenBuffers())
        system.boundBuffer.clear() // nothing has told the render system
        val own = raw() // nor of this program
        glUseProgram(own)
        system.activeTexture(3)
        system.boundTexture = 77
        val before = bindings()
        assertEquals(own, before[4][1])
        assertTrue(before.last().all { it > 0 })
        glActiveTexture(GL_TEXTURE3)

        val pixels = BufferUtils.createByteBuffer(16 * 16 * 4)
        val data = vertices(PackShaderFamilies.PLAIN).data
        val sections = PackSections().apply { add(buffer, 1, 0, 0, 0, 1.0f, 0, 0) }
        val uses = listOf<Pair<String, () -> Unit>>(
            "a block" to { backend.set(PackBlock.GLOBALS, BufferUtils.createByteBuffer(PackBlock.GLOBALS.size)) },
            "the block again" to { backend.set(PackBlock.GLOBALS, BufferUtils.createByteBuffer(PackBlock.GLOBALS.size).put(0, 1)) },
            "an upload" to { backend.upload(listOf(vertices(PackShaderFamilies.PLAIN))) },
            "a missing lightmap" to { assertFalse(backend.ready(lit, texture, faces)) },
            "a missing texture" to { assertFalse(backend.draw(lit, null, data, 0, 1)) },
            "the lightmap" to { backend.lightmap(pixels) },
            "a preflight" to { assertTrue(backend.ready(lit, texture, faces)) },
            "a draw" to { assertTrue(backend.draw(lit, texture, data, 0, 1, others = faces)) },
            "a shape" to { assertTrue(backend.shape(lit, texture, data, 4, PackShape.LINES, others = faces)) },
            "a part" to { assertTrue(backend.draw(lit, texture, backend.upload(listOf(vertices(PackShaderFamilies.PLAIN))).single(), null, 0, 1, faces)) },
            "terrain" to { assertTrue(backend.sections(screen, texture, sections)) },
            "terrain that throws" to { assertFails { backend.sections(screen, texture, PackSections().apply { add(buffer, 1, 0, 0, 0, 1.0f, 0, 0); quads.clear() }) } },
            "a draw that throws" to { assertFails { backend.draw(lit, texture, IntArray(1), 0, 1, others = faces) } },
            "the lightmap's shader" to { backend.pixels(screen, 16) },
            "a program" to { program(PLACE, WHITE, PackShaderFamilies.PLAIN) },
            "a program that fails" to { assertFailsWith<PackShaderException> { program("$HEAD/* */layout(location = 0) in vec3 Other;\nvoid main() { gl_Position = vec4(Other, 1.0); }", WHITE, PackShaderFamilies.PLAIN) } },
        )
        for ((name, use) in uses) {
            use()
            assertEquals(GL_NO_ERROR, glGetError(), name)
            assertEquals(GL_TEXTURE3, glGetInteger(GL_ACTIVE_TEXTURE), name)
            assertEquals(before, bindings(), name)
            glActiveTexture(GL_TEXTURE3)
            assertEquals(listOf(3, vao, 77), listOf(system.activeTextureUnit, system.boundVao, system.boundTexture), name)
        }
        buffer.unload()
    }

    /** A program that the shader management does not know */
    private fun raw(): Int {
        val program = glCreateProgram()
        for ((type, code) in listOf(GL_VERTEX_SHADER to "void main() { gl_Position = vec4(0.0); }", GL_FRAGMENT_SHADER to "out vec4 color;\nvoid main() { color = vec4(1.0); }")) {
            val shader = glCreateShader(type)
            glShaderSource(shader, "#version 330 core\n$code")
            glCompileShader(shader)
            glAttachShader(program, shader)
            glDeleteShader(shader)
        }
        glLinkProgram(program)
        assertEquals(GL_TRUE, glGetProgrami(program, GL_LINK_STATUS))
        return program
    }

    @Test
    fun `copies of the screen's targets have their colours and depths`() = scene {
        fun array(unit: Int, internal: Int, format: Int, vararg values: Float) = glGenTextures().also {
            system.activeTexture(unit)
            glBindTexture(GL_TEXTURE_2D_ARRAY, it)
            glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, internal, 2, 1, 1, 0, format, GL_FLOAT, values)
        }
        fun read(texture: Int, format: Int, count: Int) = FloatArray(count).also {
            system.activeTexture(0)
            glBindTexture(GL_TEXTURE_2D, texture)
            glGetTexImage(GL_TEXTURE_2D, 0, format, GL_FLOAT, it)
        }.toList()
        val before = glCounts()
        val targets = OpenGlTargetTextures(system)
        val colors = array(3, GL_RGBA8, GL_RGBA, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f)
        val mask = array(4, GL_R32F, GL_RED, 0.25f, 700.5f)
        val depths = array(5, GL_DEPTH_COMPONENT32F, GL_DEPTH_COMPONENT, 0.125f, 0.75f)
        assertEquals(listOf(1.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f), read(targets[PackTarget(PackTarget.Kind.CLOUDS, 3, 1)], GL_RGBA, 8))
        assertEquals(listOf(0.25f, 700.5f), read(targets[PackTarget(PackTarget.Kind.WATER_MASK, 4, 1)], GL_RED, 2))
        assertEquals(listOf(0.125f, 0.75f), read(targets[PackTarget(PackTarget.Kind.CLOUDS_DEPTH, 5, 1)], GL_DEPTH_COMPONENT, 2))

        // OpenGL 3.3 without later extensions refuses a framebuffer whose buffers are not there
        val (read, draw) = listOf(GL_READ_FRAMEBUFFER_BINDING, GL_DRAW_FRAMEBUFFER_BINDING).map(::glGetInteger)
        val buffers = (1..2048).filter { glIsFramebuffer(it) && it != read }.map {
            glBindFramebuffer(GL_FRAMEBUFFER, it)
            Pair(glGetInteger(GL_DRAW_BUFFER), glGetInteger(GL_READ_BUFFER))
        }
        assertEquals(1, buffers.count { it == Pair(GL_NONE, GL_NONE) }, "$buffers")
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read)
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw)

        // what can not be read is not taken for the copy of its frame
        assertEquals(-1, targets[PackTarget(PackTarget.Kind.SKY, 5, 1)])
        assertEquals(GL_NO_ERROR, glGetError())
        assertEquals(listOf(1.0f, 0.0f, 1.0f, 0.0f), read(targets[PackTarget(PackTarget.Kind.SKY, 3, 1)], GL_RGBA, 8).take(4))
        targets.clear()
        for (texture in listOf(colors, mask, depths)) glDeleteTextures(texture)
        assertEquals(before, glCounts())
    }

    @Test
    fun `ids go on behind what something else draws`() = scene {
        val program = program(ID, SHOW, PackShaderFamilies.ENTITY)
        backend.skip(4, PackShaderFamilies.SPECIAL.stride)
        backend.draw(program, null, vertices(PackShaderFamilies.ENTITY).data, 0, 1)
        assertEquals(5, pixel()[0]) // 176 bytes are before it
        backend.skip(8, PackShaderFamilies.ENTITY.stride)
        val part = backend.upload(listOf(vertices(PackShaderFamilies.ENTITY))).single()
        assertEquals(17, part.id)
        backend.draw(program, null, part, null, 0, 1)
        assertEquals(17, pixel()[0])
    }

    /** Reloads, leaves and joins as the client does, with programs that are drawn with */
    @Test
    fun `reloads, joins and the removal of a pack leave nothing behind`() = scene {
        context::renderer.forceSet(UnsafeUtil.UNSAFE.allocateInstance(RendererManager::class.java) as RendererManager)
        val profiles = SelectedProfiles(
            eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
            rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
        )
        context.environment = RenderEnvironment(profiles, made(), null)
        context::transparency.forceSet(ImprovedTransparency(context))
        context.preparing = made()
        val families = listOf(PackText.FAMILY, PackShaderFamilies.SHADOW, PackShaderFamilies.INTEGRATE_DEPTH, PackShaderFamilies.LIGHTMAPS)
        var fails = -1
        val shaders = PackShaders(context, object : PackShaderBackend by backend {
            override fun compile(source: PackProgramSource) = if (fails-- == 0) throw source.failure("the driver refuses it") else backend.compile(source)
        })
        val files = PackShaderFiles(Any(), families.associate { it.fragment to PackShaders.builtin(it.fragment)!!.text })
        fun prepared(files: PackShaderFiles) = PackShaderSet.read(files, families, PackShaderOptions(false), backend.defines, files)
        fun draw() {
            backend.frame()
            for (block in PackBlock.entries) backend.set(block, BufferUtils.createByteBuffer(block.size))
            backend.lightmap(BufferUtils.createByteBuffer(16 * 16 * 4))
            for (variant in listOf(PackText.INTERFACE, PackShaderFamilies.SHADOW.variants.first(), PackShaderFamilies.LIGHTMAPS.variants.single())) shaders.program(variant)!!
            backend.pixels(shaders.program(PackShaderFamilies.LIGHTMAPS.variants.single())!!, 16)
            backend.upload(listOf(vertices(PackShaderFamilies.ENTITY)))
        }
        val none = glCounts()
        fails = 3
        assertFailsWith<PackShaderException> { shaders.finish(prepared(files)) }
        assertEquals(none, glCounts(), "a first reload that fails")

        val counts = List(10) {
            shaders.finish(prepared(files))
            draw()
            glCounts()
        }
        assertEquals(1, counts.distinct().size, "$counts")
        repeat(3) {
            fails = 3
            assertFailsWith<PackShaderException> { shaders.finish(prepared(files)) }
            draw()
            assertEquals(counts[0], glCounts(), "a reload that fails")
        }
        val left = List(5) {
            shaders.leave()
            glCounts().also {
                for (step in shaders.starts() + shaders.steps()) step()
                draw()
                assertEquals(counts[0], glCounts(), "a join")
            }
        }
        assertEquals(1, left.distinct().size, "$left")
        assertEquals(none[2] + PackText.MENU.size, left[0][2])

        compiling() // the driver works ahead of the steps
        for (taken in 0..2) {
            shaders.leave()
            val starts = shaders.starts()
            assertTrue(starts.size > 2)
            for (step in starts) step()
            assertTrue(glCounts()[2] >= left[0][2] + starts.size)
            for (step in shaders.steps().take(taken)) step()
            shaders.leave()
            system.shader.cancel()
            assertEquals(left[0], glCounts(), "a join that is cancelled after $taken programs")
        }
        for (step in shaders.starts()) step()
        while (system.programs.busy) Thread.yield() // finished and not taken
        system.shader.cancel()
        assertEquals(left[0], glCounts(), "a join that is cancelled before its programs are taken")
        for (step in shaders.starts() + shaders.steps()) step()
        draw()
        assertEquals(counts[0], glCounts(), "the join after it")
        shaders.leave()
        for (step in shaders.starts()) step()
        assertEquals(none[1], left[0][1])
        shaders.finish(PackShaderSet(PackShaderFiles(Any()), emptyMap(), PackShaderOptions(false)))
        assertEquals(none, glCounts(), "without the pack")
    }

    /** Has programs compiled ahead, which software renderers do not */
    private fun Scene.compiling() {
        for ((name, value) in listOf("software" to false, "parallel" to true)) system.programs::class.java.getDeclaredField(name).apply { isAccessible = true }.set(system.programs, value)
    }

    /** Both pipelines of a text variant are one program here, which draws into targets with and without depth */
    @Test
    fun `text is drawn into targets with and without depth`() = scene {
        backend.lightmap(BufferUtils.createByteBuffer(16 * 16 * 4).also { for (index in 0 until it.limit()) it.put(index, -1) })
        for (block in PackBlock.entries) backend.set(block, BufferUtils.createByteBuffer(block.size))
        backend.set(PackBlock.PROJECTION, PackShaderBlocks.projection(Mat4f()))
        backend.set(PackBlock.TRANSFORMS, PackShaderBlocks.transforms(Mat4f()))
        val page = glGenTextures()
        system.activeTexture(5)
        glBindTexture(GL_TEXTURE_2D_ARRAY, page)
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_FLOAT, floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f))
        val text = PackVertices(PackTextVertices.STRIDE, 1).apply {
            for ((x, y) in listOf(-1.0f to -1.0f, 1.0f to -1.0f, 1.0f to 1.0f, -1.0f to 1.0f)) {
                add(x, y, 0.5f)
                repeat(PackTextVertices.STRIDE / 4 - 3) { index -> add(if (PackTextVertices.COLOR.offset == (index + 3) * 4) -1 else 0) }
            }
        }
        val depth = glGenRenderbuffers()
        glBindRenderbuffer(GL_RENDERBUFFER, depth)
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT32F, SIZE, SIZE)
        glDepthFunc(GL_LESS)
        glEnable(GL_DEPTH_TEST)
        val texture = PackTexture(5 shl ShaderTextureIds.ARRAY_SHIFT)
        for (variant in PackText.FAMILY.variants.filter { it.stage == 0 }) {
            assertEquals(2, variant.pipelines)
            val program = backend.compile(PackProgramSource.of(PackText.FAMILY, variant, backend.defines) { PackShaders.builtin(it)?.let { file -> PackShaderSource.File(file.text, true) } })
            // depth 0.75 with a range of 0 to 1: behind 0.5 nothing is drawn, without a depth buffer everything
            for ((attached, cleared, drawn) in listOf(Triple(false, 0.5, true), Triple(true, 1.0, true), Triple(true, 0.5, false))) {
                glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, if (attached) depth else 0)
                glClearDepth(cleared)
                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                assertTrue(backend.draw(program, texture, text.data, 0, 1))
                assertEquals(if (drawn) listOf(255, 255, 255, 255) else listOf(0, 0, 0, 0), pixel(), "${variant.name}, depth: $attached $cleared")
            }
            program.delete()
        }
        glDisable(GL_DEPTH_TEST)
    }

    @Test
    fun `the client's own files draw without the extension`() = scene {
        for (family in PackShaderFamilies.ALL) for (variant in family.variants.filter { it.attachments.isEmpty() }) {
            backend.compile(PackProgramSource.of(family, variant, backend.defines, PackShaders::builtin)).delete()
        }
    }

    @Test
    fun `a red fragment file makes everything red that is drawn with it`() = scene {
        backend.lightmap(BufferUtils.createByteBuffer(16 * 16 * 4))
        for (block in PackBlock.entries) backend.set(block, BufferUtils.createByteBuffer(block.size))
        backend.set(PackBlock.PROJECTION, PackShaderBlocks.projection(Mat4f()))
        backend.set(PackBlock.TRANSFORMS, PackShaderBlocks.transforms(Mat4f(), color = EnvColor(0.0f, 0.0f, 0.0f, 0.0f)))
        val drawn = ArrayList<String>()
        for (family in PackShaderFamilies.DRAWN) {
            if (family === PackShaderFamilies.LINES || family.stride == 0) continue // they have no place of their own
            for (variant in family.variants.filter { it.stage == 0 }) {
                clear()
                val program = backend.compile(PackProgramSource.of(family, variant, backend.defines) { if (it == family.fragment) PackShaderSource.File(RED, true) else PackShaders.builtin(it) })
                val stride = variant.stride ?: family.stride
                val vertices = PackVertices(stride, 1).apply {
                    for ((x, y) in listOf(-1.0f to -1.0f, 1.0f to -1.0f, 1.0f to 1.0f, -1.0f to 1.0f)) {
                        add(x, y, 0.0f)
                        repeat(stride / 4 - 3) { add(0) }
                    }
                }
                assertTrue(backend.shape(program, null, vertices.data, 4, PackShape.QUADS, id = null), variant.name)
                assertEquals(listOf(255, 0, 0, 255), pixel(), variant.name)
                program.delete()
                drawn += variant.name
            }
        }
        assertTrue(drawn.containsAll(listOf("entity_solid", "stars", "world_border", "leash", "entity_shadow", "beacon_beam__opaque", "beacon_beam__translucent", "crumbling", "additive_visual_effect__quads", "additive_visual_effect__triangles", "end_portal", "end_gateway", "screen_effect")))
    }

    private inline fun <reified T> made() = UnsafeUtil.UNSAFE.allocateInstance(T::class.java) as T

    /** The programs of a pack whose fragment files draw red */
    private fun Scene.red(variant: PackShaderVariant, fragment: String = RED): PackProgram {
        val family = PackShaderFamilies.DRAWN.first { variant in it.variants }
        return backend.compile(PackProgramSource.of(family, variant, backend.defines) { if (it == family.fragment) PackShaderSource.File(fragment, true) else PackShaders.builtin(it) })
    }

    /** A frame seen from the middle of the world along z, with [projection] */
    private fun Scene.frame(projection: Mat4f = Mat4f()): PackFrame {
        val matrix = made<MatrixHandler>()
        for ((name, value) in listOf("viewMatrix" to Mat4f()._0, "projectionMatrix" to projection._0, "matrixPosition" to Vec3f.EMPTY._0)) {
            MatrixHandler::class.java.getDeclaredField(name).apply { isAccessible = true }.set(matrix, value)
        }
        val fog = made<FogManager>()
        fog::state.forceSet(FogState())
        val camera = made<Camera>()
        camera::matrix.forceSet(matrix)
        camera::fog.forceSet(fog)
        context.camera = camera
        return PackFrame(context, backend).apply {
            light = BufferUtils.createByteBuffer(16 * 16 * 4)
            PackFrame::class.java.getDeclaredField("globals").apply { isAccessible = true }.set(this, BufferUtils.createByteBuffer(PackBlock.GLOBALS.size))
        }
    }

    private fun Scene.colours() = (0 until SIZE * SIZE).map { pixel(it % SIZE, it / SIZE) }.toSet()

    @Test
    fun `stars are red with a pack that draws them red`() = scene {
        val star = SkyGeometry.STARS.maxBy { corners -> abs(corners.map { it.z }.average()) }
        val (x, y) = listOf(star.map { it.x }.average().toFloat(), star.map { it.y }.average().toFloat())
        // the star fills the target
        val projection = MMat4f().apply {
            this[0, 0] = 100.0f
            this[1, 1] = 100.0f
            this[2, 2] = 0.001f
            this[0, 3] = -100.0f * x
            this[1, 3] = -100.0f * y
        }.unsafe
        assertTrue(PackSky(backend, frame()) { red(it) }.stars(projection, Mat4f(), EnvColor.WHITE))
        assertEquals(setOf(listOf(255, 0, 0, 255)), colours())
        clear()
        assertFalse(PackSky(backend, frame()) { null }.stars(projection, Mat4f(), EnvColor.WHITE))
        assertEquals(setOf(listOf(0, 0, 0, 0)), colours())
    }

    /** One quad over the target, as the mesh of an entity has it */
    private class Model : Mesh(buffer()), ModelVertices {
        override val floats get() = 6
        override val vertices = listOf(-1.0f to -1.0f, 1.0f to -1.0f, 1.0f to 1.0f, -1.0f to 1.0f).flatMap { (x, y) -> listOf(x, y, 0.0f, 0.0f, 0.0f, 0.0f) }.toFloatArray()

        private companion object {
            fun buffer() = Proxy.newProxyInstance(VertexBuffer::class.java.classLoader, arrayOf(VertexBuffer::class.java)) { _, _, _ -> null } as VertexBuffer
        }
    }

    @Test
    fun `entities are red with a pack that draws them red, in the world and in the hand`() = scene {
        val skin = glGenTextures()
        system.activeTexture(5)
        glBindTexture(GL_TEXTURE_2D_ARRAY, skin)
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_FLOAT, floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f))
        val texture = 5 shl ShaderTextureIds.ARRAY_SHIFT
        var works = true
        val models = PackModels(context, backend, frame()) { if (works) red(it) else null }
        fun draw(hand: Mat4f?, part: PackModels.PlayerPart = PackModels.PlayerPart.BODY): Boolean {
            clear()
            models.begin()
            assertTrue(models.player(Model(), null, Mat4f(), texture, 0, RGBAColor(255, 255, 255, 255), OverlayTexture.NO_OVERLAY, part, false, system.settings, hand = hand) { true })
            return models.flush()
        }
        for (hand in listOf(null, Mat4f())) for (part in PackModels.PlayerPart.entries) {
            assertTrue(draw(hand, part), "$part")
            assertEquals(setOf(listOf(255, 0, 0, 255)), colours(), "$part")
        }
        works = false
        assertFalse(draw(null))
        assertEquals(setOf(listOf(0, 0, 0, 0)), colours())
    }

    @Test
    fun `the first draw of a player keeps the buffers of the caller while its vertices are read back`() = scene {
        val layer = glGenTextures()
        system.activeTexture(5)
        glBindTexture(GL_TEXTURE_2D_ARRAY, layer)
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_FLOAT, floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f))
        val models = PackModels(context, backend, frame()) { red(it) }
        val quad = Model().vertices
        for (known in listOf(true, false)) for (hand in listOf(null, Mat4f())) {
            val mesh = PlayerMesh(system.createVertexBuffer(PlayerModelMeshBuilder.PlayerMeshStruct, memAllocFloat(quad.size).put(quad).flip(), PrimitiveTypes.QUAD, memAllocInt(6).put(IndexUtil.quads(1)).flip(), false), 6, 6).apply { load() }
            val other = glGenBuffers()
            system.bindBuffer(GL_ARRAY_BUFFER, other)
            if (!known) system.boundBuffer.clear()
            clear()
            models.begin()
            assertTrue(models.player(mesh, null, Mat4f(), 5 shl ShaderTextureIds.ARRAY_SHIFT, 0, RGBAColor(255, 255, 255, 255), OverlayTexture.NO_OVERLAY, PackModels.PlayerPart.BODY, false, system.settings, hand = hand) { true })
            assertEquals(other, glGetInteger(GL_ARRAY_BUFFER_BINDING), "read back")
            assertTrue(models.flush())
            assertEquals(other, glGetInteger(GL_ARRAY_BUFFER_BINDING), "drawn")
            assertEquals(other, system.boundBuffer[GL_ARRAY_BUFFER])
            assertEquals(setOf(listOf(255, 0, 0, 255)), colours())
            assertContentEquals(quad, mesh.vertices)
            mesh.unload()
        }
    }

    /** Screen effects keep the alpha of the world while they draw */
    @Test
    fun `sprites, layers and the lightmap keep their alpha without alpha writes`() = scene {
        val profiles = SelectedProfiles(
            eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
            rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
        )
        context.environment = RenderEnvironment(profiles, made(), null)
        val textures = system.createTextureManager()
        context::textures.forceSet(textures)
        val layer = glGenTextures()
        system.activeTexture(5)
        glBindTexture(GL_TEXTURE_2D_ARRAY, layer)
        val color = floatArrayOf(0.2f, 0.4f, 0.6f, 0.8f)
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 16, 16, 1, 0, GL_RGBA, GL_FLOAT, FloatArray(16 * 16 * 4) { color[it % 4] })
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, 0)
        val sprite = AtlasSprite(minecraft("block/fire_1"), minecraft("block/fire_1"), 0, 0, 16, 16, 0, 16, 16, SpriteMetadata.DEFAULT, SpriteTransparency.OPAQUE, null, arrayOf(RGBA8Buffer(Vec2i(16, 16))))
        val texture = Texture(Proxy.newProxyInstance(TextureLoader::class.java.classLoader, arrayOf(TextureLoader::class.java)) { _, _, _ -> null } as TextureLoader).apply {
            this::sprite.forceSet(sprite)
            atlas = TextureAtlasType.BLOCKS
            renderData = OpenGlTextureData(5, 0, null)
            state = TextureStates.LOADED
        }
        textures.atlases = TextureAtlasRegistry(mapOf(TextureAtlasType.BLOCKS to made<BuiltTextureAtlas>().apply { for (name in listOf("width", "height")) this::class.java.getDeclaredField(name).apply { isAccessible = true }.set(this, 16) }))
        val layout = StaticTextureArray::class.java.getDeclaredField("layout").apply { isAccessible = true }.get(textures.static) as TextureArrayLayout
        @Suppress("UNCHECKED_CAST")
        (TextureArrayLayout::class.java.getDeclaredField("slots").apply { isAccessible = true }.get(layout) as MutableMap<Texture, Any?>)[texture] = null

        fun texel(handle: Int): List<Int> {
            val pixels = BufferUtils.createByteBuffer(16 * 16 * 4)
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D, handle)
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
            return List(4) { pixels[(8 * 16 + 8) * 4 + it].toInt() and 0xFF }
        }
        val screen = program(PLACE_ID, WHITE, PackShaderFamilies.NONE)
        for (mask in listOf(listOf(true, true, true, false), listOf(false, true, false, true), listOf(true, true, true, true))) {
            glColorMask(mask[0], mask[1], mask[2], mask[3])
            fun kept(name: String) = BufferUtils.createByteBuffer(4).let { set -> glGetBooleanv(GL_COLOR_WRITEMASK, set); assertEquals(mask, List(4) { set[it] != 0.toByte() }, name) }
            val atlases = OpenGlAtlasTextures(system)
            val layers = OpenGlLayerTextures(system)
            repeat(2) {
                assertEquals(listOf(51, 102, 153, 204), texel(atlases[TextureAtlasType.BLOCKS]), "$mask")
                kept("the atlas")
                assertEquals(listOf(51, 102, 153, 204), texel(layers[PackTexture(5 shl ShaderTextureIds.ARRAY_SHIFT)]), "$mask")
                kept("a layer")
                system.layerRevisions.changed(5, 0) // the next frame of an animation
            }
            val light = backend.pixels(screen, 16)
            assertEquals(listOf(255, 255, 255, 255), List(4) { light[it].toInt() and 0xFF }, "$mask")
            kept("the lightmap")
            atlases.clear()
            layers.clear()
        }
        glColorMask(true, true, true, true)
    }

    @Test
    fun `only programs that can be stored on disk are kept in mind for it`() = scene {
        val root = Files.createTempDirectory("libreblock-programs")
        try {
            val cache = system.programs
            cache::class.java.getDeclaredField("store").apply { isAccessible = true }.set(cache, ProgramStore(root, "driver"))
            val linked = cache::class.java.getDeclaredField("linked").apply { isAccessible = true }.get(cache) as Set<*>
            repeat(3) { program(PLACE, "$WHITE\n// $it", PackShaderFamilies.PLAIN).delete() }
            assertEquals(emptySet<Any?>(), linked)
            val own = ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, "#version 330 core\nvoid main() { gl_Position = vec4(0.0); }"), ProgramSource.Stage(GL_FRAGMENT_SHADER, "#version 330 core\nvoid main() {}")))
            glDeleteProgram(cache.link(own, listOf("own.vsh", "own.fsh"), "own"))
            assertEquals(setOf<Any?>(own.key), linked)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a layer that can not be read yet is left to the client's own shader and drawn once it can be`() = scene {
        fun layer(internal: Int, format: Int) = glGenTextures().also {
            system.activeTexture(5)
            glBindTexture(GL_TEXTURE_2D_ARRAY, it)
            glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, internal, 1, 1, 1, 0, format, GL_FLOAT, floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f))
        }
        val models = PackModels(context, backend, frame()) { red(it, "${HEAD}uniform sampler2D Sampler0;\nlayout(location = 0) out vec4 color;\nvoid main() { color = vec4(texture(Sampler0, vec2(0.0)).r, 0.0, 0.0, 1.0); }") }
        fun draw(): Boolean {
            clear()
            models.begin()
            assertTrue(models.player(Model(), null, Mat4f(), 5 shl ShaderTextureIds.ARRAY_SHIFT, 0, RGBAColor(255, 255, 255, 255), OverlayTexture.NO_OVERLAY, PackModels.PlayerPart.BODY, false, system.settings) { true })
            return models.flush()
        }
        val textures = OpenGlLayerTextures(system)
        val texture = PackTexture(5 shl ShaderTextureIds.ARRAY_SHIFT)
        layer(GL_DEPTH_COMPONENT32F, GL_DEPTH_COMPONENT)
        repeat(2) {
            assertEquals(-1, textures[texture])
            assertFalse(draw())
            assertEquals(setOf(listOf(0, 0, 0, 0)), colours())
        }
        layer(GL_RGBA8, GL_RGBA)
        assertTrue(textures[texture] > 0)
        assertTrue(draw())
        textures.clear()
    }

    /** Improved transparency reads the clouds in the fog of its variants, but without improved fog there are none in the first draw */
    @Test
    fun `terrain with improved transparency and without improved fog is drawn`() = scene {
        val profiles = SelectedProfiles(
            eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
            rendering = RenderingProfile().apply { fog.improved = false }, block = BlockProfile(), session = SessionProfile(), gui = GUIProfile().apply { hud.oit = true }, controls = ControlsProfile(), other = OtherProfile(),
        )
        context.environment = RenderEnvironment(profiles, made(), null)
        context.preparing = made()
        context::renderer.forceSet(made<RendererManager>().also { RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(it, linkedMapOf<Any, Any>()) })
        context::transparency.forceSet(ImprovedTransparency(context))
        context::framebuffer.forceSet(made<FramebufferManager>().apply { this::world.forceSet(made<WorldFramebuffer>().apply { polygonMode = PolygonModes.FILL }) })
        assertTrue(context.transparency.enabled)
        val textures = system.createTextureManager()
        context::textures.forceSet(textures)
        textures.atlases = TextureAtlasRegistry(mapOf(TextureAtlasType.BLOCKS to made<BuiltTextureAtlas>().apply { for (name in listOf("width", "height")) this::class.java.getDeclaredField(name).apply { isAccessible = true }.set(this, 16) }))

        val family = PackShaderFamilies.TERRAIN
        val shaders = PackShaders(context, backend)
        val files = PackShaderFiles(Any(), mapOf(family.fragment to RED))
        shaders.finish(PackShaderSet.read(files, listOf(family), PackShaderOptions(context.transparency.enabled, profiles.rendering.fog.improved), backend.defines, files))
        assertNotNull(context.packTerrain)
        val drawn = ArrayList<String>()
        val terrain = PackTerrain(context, backend, frame()) { variant -> drawn += variant.name; shaders.program(variant) }

        val data = IntArray((TerrainPacking.FACE_TEXELS + TerrainPacking.QUAD_TEXELS) * 4)
        val zero = TerrainPacking.pack(0.0f)
        TerrainPacking.face(data, 0, zero, zero, zero, 0xFFFFFF, IntArray(4) { 0xFF }, IntArray(4), 0)
        for ((corner, place) in listOf(-1.0f to -1.0f, 1.0f to -1.0f, 1.0f to 1.0f, -1.0f to 1.0f).withIndex()) TerrainPacking.corner(data, TerrainPacking.FACE_INTS, corner, place.first, place.second, 0.0f, 0.0f, 0.0f, 0)
        val mesh = ChunkMesh(system.createTexelBuffer(memAllocInt(data.size).put(data).flip()), SectionPosition(0, 0, 0), 1, packed = true).apply { load() }
        for ((type, name) in listOf(ChunkMeshTypes.OPAQUE to "terrain_solid", ChunkMeshTypes.CUTOUT to "terrain_cutout")) {
            clear()
            drawn.clear()
            assertTrue(terrain.draw(type, listOf(mesh), 0L, 0.0f))
            assertEquals(listOf(name), drawn)
            assertEquals(setOf(listOf(255, 0, 0, 255)), colours(), name)
        }
        mesh.unload()
    }

    @Test
    fun `a strip is one draw`() = scene {
        val strip = PackVertices(PackShaderFamilies.PLAIN.stride, 1).apply { for ((x, y) in listOf(-1.0f to -1.0f, 1.0f to -1.0f, -1.0f to 1.0f, 1.0f to 1.0f)) add(x, y, 0.0f) }
        assertTrue(backend.shape(program(PLACE, WHITE, PackShaderFamilies.PLAIN), null, strip.data, 4, PackShape.STRIP, id = null))
        for ((x, y) in listOf(0 to 0, SIZE - 1 to 0, 0 to SIZE - 1, SIZE - 1 to SIZE - 1)) assertEquals(listOf(255, 255, 255, 255), pixel(x, y))
    }

    @Test
    fun `a broken debug point does not fail the reload and looks as without the pack`() = scene {
        val family = PackShaderFamilies.POINTS
        val shaders = PackShaders(context, backend)
        val files = PackShaderFiles(Any(), mapOf(family.vertex to "syntax error"))
        shaders.finish(PackShaderSet.read(files, listOf(family), PackShaderOptions(false), backend.defines, files))
        for (block in listOf(PackBlock.GLOBALS, PackBlock.PROJECTION, PackBlock.TRANSFORMS)) backend.set(block, BufferUtils.createByteBuffer(block.size))
        backend.set(PackBlock.PROJECTION, PackShaderBlocks.projection(Mat4f()))
        backend.set(PackBlock.TRANSFORMS, PackShaderBlocks.transforms(Mat4f()))
        val point = PackVertices(family.stride, 1).apply {
            add(0.0f, 0.0f, 0.0f)
            add(PackVertices.color(0x336699FF))
            add(6.0f)
        }
        glEnable(GL_PROGRAM_POINT_SIZE)
        val vao = glGenVertexArrays()
        glBindVertexArray(vao)
        system.boundVao = vao
        val buffer = glGenBuffers()
        glBindBuffer(GL_ARRAY_BUFFER, buffer)
        glBufferData(GL_ARRAY_BUFFER, point.data, GL_STATIC_DRAW)
        repeat(2) {
            clear()
            val program = (assertNotNull(shaders.program(family.variants.first())) as OpenGlPackProgram).handle
            glBindBuffer(GL_ARRAY_BUFFER, buffer)
            for ((name, size, type, offset) in listOf(listOf("Position", 3, GL_FLOAT, 0), listOf("Color", 4, GL_UNSIGNED_BYTE, 12), listOf("LineWidth", 1, GL_FLOAT, 16))) {
                val location = glGetAttribLocation(program, name as String)
                glVertexAttribPointer(location, size as Int, type as Int, type == GL_UNSIGNED_BYTE, family.stride, (offset as Int).toLong())
                glEnableVertexAttribArray(location)
            }
            glUseProgram(program)
            glDrawArrays(GL_POINTS, 0, 1)
            glUseProgram(0)
            assertEquals(listOf(0x33, 0x66, 0x99, 0xFF), pixel())
            assertEquals(listOf(0x33, 0x66, 0x99, 0xFF), pixel(SIZE / 2 - 3, SIZE / 2 - 3)) // six pixels wide
            assertEquals(listOf(0, 0, 0, 0), pixel(SIZE / 2 - 4, SIZE / 2 - 4))
        }
        shaders.unload()
    }

    private companion object {
        const val SIZE = 16
        const val HEAD = "#version 330\n#extension GL_ARB_separate_shader_objects : require\n"
        const val WHITE = "${HEAD}layout(location = 0) out vec4 color;\nvoid main() { color = vec4(1.0); }"
        const val RED = "${HEAD}layout(location = 0) out vec4 color;\nvoid main() { color = vec4(1.0, 0.0, 0.0, 1.0); }"
        const val PLACE = "${HEAD}layout(location = 0) in vec3 Position;\nvoid main() { gl_Position = vec4(Position, 1.0); }"
        const val PLACE_ID = "${HEAD}void main() { gl_Position = vec4(float(gl_VertexIndex & 1) * 4.0 - 1.0, float(gl_VertexIndex >> 1) * 4.0 - 1.0, 0.0, 1.0); }"

        /** The id of the first corner of the quad as red; the flat value comes from the last one, whichever that is */
        const val ID = "${HEAD}layout(location = 0) in vec3 Position;\nlayout(location = 0) flat out int id;\nvoid main() { int corner = Position.x < 0.0 ? (Position.y < 0.0 ? 0 : 3) : (Position.y < 0.0 ? 1 : 2); id = gl_VertexIndex - corner; gl_Position = vec4(Position, 1.0); }"
        const val SHOW = "${HEAD}layout(location = 0) flat in int id;\nlayout(location = 0) out vec4 color;\nvoid main() { color = vec4(float(id) / 255.0, 0.0, 0.0, 1.0); }"
    }
}
