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

package org.libreblock.gui.rendering.system.opengl.texture

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.file.ResourcesAssetsUtil
import org.libreblock.gui.rendering.system.base.shader.code.glsl.GLSLShaderCode
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.lwjgl.opengl.GL33.*
import org.lwjgl.system.MemoryUtil.memAlloc
import org.lwjgl.system.MemoryUtil.memFree
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TerrainSamplingTest {
    @Test
    fun `llvmpipe preserves the terrain colours at fractional mip levels`() = OffscreenGl.use {
        assumeTrue(OpenGlRenderSystem.isLlvmpipe(glGetString(GL_RENDERER).orEmpty()), "Requires llvmpipe")
        val assets = ResourcesAssetsUtil.create(GLSLShaderCode::class.java, canUnload = false).apply { load() }
        val vao = glGenVertexArrays()
        val texture = glGenTextures()
        val texels = memAlloc(32 * 32 * 4)
        val pixels = memAlloc(16 * 16 * 4)
        try {
            glBindVertexArray(vao)
            glViewport(0, 0, 16, 16)
            glDisable(GL_DITHER)
            glBindTexture(GL_TEXTURE_2D_ARRAY, texture)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, 4)
            for (level in 0..4) {
                val side = 32 shr level
                texels.clear()
                for (y in 0 until side) for (x in 0 until side) {
                    texels.put((x * 19 + y * 13 + level * 57).toByte())
                    texels.put((x * 31 + y * 7 + level * 119).toByte())
                    texels.put(((x xor y) * 21 + level * 71).toByte())
                    texels.put((64 + (x * 23 + y * 17 + level * 53) % 192).toByte())
                }
                texels.flip()
                glTexImage3D(GL_TEXTURE_2D_ARRAY, level, GL_RGBA8, side, side, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, texels)
            }
            val cases = listOf(false to false, false to true, true to false, true to true)
            fun draw(software: Boolean): List<ByteArray> {
                val source = GLSLShaderCode(assets, FRAGMENT).apply {
                    defines += TextureUnits(2).defines()
                    if (software) defines["LLVMPIPE"] = ""
                }
                val program = glCreateProgram()
                try {
                    for ((type, code) in listOf(GL_VERTEX_SHADER to VERTEX, GL_FRAGMENT_SHADER to source.code)) {
                        val shader = compile(type, code)
                        glAttachShader(program, shader)
                        glDeleteShader(shader)
                    }
                    glLinkProgram(program)
                    assertEquals(GL_TRUE, glGetProgrami(program, GL_LINK_STATUS), glGetProgramInfoLog(program))
                    glUseProgram(program)
                    glUniform1iv(glGetUniformLocation(program, "uTextures"), intArrayOf(0, 1))
                    return cases.map { (rgss, single) ->
                        glUniform1i(glGetUniformLocation(program, "uUseRGSS"), if (rgss) 1 else 0)
                        glUniform1ui(glGetUniformLocation(program, "uHandle"), if (single) 2048 else 0)
                        glDrawArrays(GL_TRIANGLES, 0, 3)
                        glReadPixels(0, 0, 16, 16, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
                        assertEquals(GL_NO_ERROR, glGetError())
                        ByteArray(pixels.capacity()) { pixels[it] }
                    }
                } finally {
                    glUseProgram(0)
                    glDeleteProgram(program)
                }
            }
            val expected = draw(false)
            val actual = draw(true)
            assertTrue(!expected[0].contentEquals(expected[2]), "The fixture must exercise RGSS")
            for ((index, mode) in cases.withIndex()) {
                // RGSS can round one byte differently when using gradients for each mip level.
                val tolerance = if (mode.first) 1 else 0
                val differences = expected[index].indices.count { abs(expected[index][it].toUByte().toInt() - actual[index][it].toUByte().toInt()) > tolerance }
                assertEquals(0, differences, "(RGSS, single level) = $mode: channels outside tolerance $tolerance")
            }
        } finally {
            memFree(pixels)
            memFree(texels)
            glDeleteTextures(texture)
            glDeleteVertexArrays(vao)
        }
    }

    private fun compile(type: Int, source: String): Int = glCreateShader(type).also {
        glShaderSource(it, source)
        glCompileShader(it)
        assertEquals(GL_TRUE, glGetShaderi(it, GL_COMPILE_STATUS), glGetShaderInfoLog(it))
    }

    private companion object {
        val VERTEX = """
            #version 330 core
            void main() {
                gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0);
            }
        """.trimIndent()
        val FRAGMENT = """
            #version 330 core
            #define TERRAIN_SAMPLING
            uniform uint uHandle;
            out vec4 foutColor;
            #include "libreblock:texture"
            void main() {
                vec2 p = gl_FragCoord.xy;
                vec2 uv = vec2(0.083 * p.x + 0.023 * p.y, 0.071 * p.y - 0.033 * p.x)
                    / (0.57 + 0.085 * p.x + 0.06 * p.y) + vec2(0.0, 0.2);
                foutColor = texture_terrain(uHandle, vec3(uv, 0.0), dFdx(uv), dFdy(uv));
            }
        """.trimIndent()
    }
}
