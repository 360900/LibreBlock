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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PostShaderSourceTest {
    private val files = mapOf(
        minecraft("shaders/post/test.fsh") to "#version 330 core\n#moj_import <minecraft:globals.glsl>\n#moj_import \"common.glsl\"\n#moj_import <globals.glsl>\nvoid main() {}",
        minecraft("shaders/include/globals.glsl") to "uniform Globals {};",
        minecraft("shaders/post/common.glsl") to "float common() { return 1.0; }",
    )

    private fun resolve(file: ResourceLocation) = PostShaderSource.resolve(file, HashSet()) { files[it] }

    @Test
    fun imports() {
        val source = resolve(minecraft("shaders/post/test.fsh"))
        assertEquals(1, Regex("uniform Globals").findAll(source).count())
        assertTrue("float common()" in source)
        assertTrue(source.startsWith("#version 330 core\n"))
    }

    @Test
    fun `an include names the whole file`() {
        val include = files + (minecraft("shaders/post/include.fsh") to "#include <minecraft:globals.glsl>\n#include \"globals.glsl\"\nvoid main() {}")
        assertEquals("uniform Globals {};\nvoid main() {}\n", PostShaderSource.resolve(minecraft("shaders/post/include.fsh"), HashSet()) { include[it] })
    }

    @Test
    fun `missing shader`() {
        assertFailsWith<PostShaderException> { resolve(minecraft("shaders/post/missing.fsh")) }
    }

    @Test
    fun `shipped shaders exist`() {
        for (name in listOf("core/screentriangle.vsh", "post/rotscale.vsh", "post/box_blur.fsh", "post/entity_outline_box_blur.fsh", "post/entity_sobel.fsh", "post/blit.fsh", "post/color_convolve.fsh", "post/bits.fsh", "post/invert.fsh", "post/spiderclip.fsh", "post/integrate_depth.fsh")) {
            val source = PostShaderSource.resolve(minecraft("shaders/$name"), HashSet()) { PostShaderSourceTest::class.java.getResourceAsStream("/assets/${it.namespace}/${it.path}")?.reader()?.readText() }
            assertTrue("#version 330 core" in source, name)
            assertTrue("#moj_import" !in source, name)
        }
    }
}
