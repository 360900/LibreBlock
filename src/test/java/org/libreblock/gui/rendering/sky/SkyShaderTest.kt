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

package org.libreblock.gui.rendering.sky

import kotlin.test.Test
import kotlin.test.assertTrue

/** The sky environment shader drops fragments whose texel alpha times vertex alpha is 0. */
class SkyShaderTest {
    private val source = SkyShaderTest::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/sky/environment/environment.fsh")!!.use { it.readAllBytes().decodeToString() }

    @Test
    fun `transparent texels are discarded`() {
        val sampled = source.substringAfter("vec4 texel = getTexture(").substringBefore("foutColor")
        assertTrue("if (finColor.a * texel.a == 0.0f) discard;" in sampled, sampled)
    }
}
