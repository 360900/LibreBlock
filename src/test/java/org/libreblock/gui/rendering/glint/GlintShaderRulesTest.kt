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

package org.libreblock.gui.rendering.glint

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Shader rules for inline and separate glint. */
class GlintShaderRulesTest {
    private val glsl = javaClass.getResourceAsStream("/assets/libreblock/rendering/shader/includes/glint.glsl")!!.reader().readText()

    private fun body(name: String) = Regex("""\b$name\([^)]*\) \{(.*?)\n\}""", RegexOption.DOT_MATCHES_ALL).find(glsl)!!.groupValues[1]

    private fun shader(path: String) = javaClass.getResourceAsStream("/assets/libreblock/rendering/shader/$path")!!.reader().readText()

    @Test
    fun `special foil uv comes from the vertex attribute`() {
        assertFalse("glint_decal" in glsl)
        assertFalse("vec3 position" in glsl)
        assertTrue("finGlintSpecialUV" in body("glint_uv"))
        for (path in listOf("entities/features/block/block.vsh", "entities/features/block/flashing/flashing.vsh", "entities/player/held_item/held_item.vsh")) {
            val source = shader(path)
            assertTrue("vec2 vinGlintUV" in source, path)
            assertTrue("glint_set(" in source && "vinGlintUV" in source.substringAfter("glint_set("), path)
        }
        for (path in listOf("entities/player/player.vsh", "skeletal/lightmap/lightmap.vsh")) {
            val source = shader(path)
            assertTrue("glint_set(" in source && "vec2(0.0f)" in source.substringAfter("glint_set("), path)
        }
        val gui = shader("gui/gui.vsh")
        assertFalse("vinGlintUV" in gui)
        assertTrue("rawTint" in gui && "glint_set(" in gui && "specialUV" in gui.substringAfter("glint_set("))
    }

    @Test
    fun `both gui quads of special glint raise the alpha and only the second adds the glint`() {
        assertTrue("(finGlint & (GLINT_SPECIAL | GLINT_OVERLAY)) == GLINT_OVERLAY" in body("glint_alpha"))
        val gui = shader("gui/gui.fsh")
        assertTrue("if ((finGlint & GLINT_SPECIAL) == 0u) glint_apply();" in gui)
        assertTrue(gui.indexOf("glint_alpha();") < gui.indexOf("glint_apply();"))
    }

    @Test
    fun `separate glint pass uses its own pipeline`() {
        val block = shader("entities/features/block/block.fsh")
        assertTrue("GLINT_OVERLAY" in block && "glint_pass(glintColor)" in block)
        assertTrue("finTintColor" in body("glint_overlay"))
        assertFalse("finTintColor" in body("glint_pass"))
        assertTrue("sampleColor * uColorModulator" in body("glint_pass"))
        assertEquals(1, Regex("""glint_texel\(glint_uv\(\)\)""").findAll(block).count())
    }

    @Test
    fun `inline glint alpha and separate glint color modulator`() {
        val alpha = body("glint_alpha")
        assertFalse("discard" in alpha)
        assertTrue("max(foutColor.a, uGlintStrength)" in alpha)
        for (name in listOf("glint_overlay", "glint_pass")) {
            val body = body(name)
            assertTrue("texel.a < 0.1f" in body, name)
        }
    }
}
