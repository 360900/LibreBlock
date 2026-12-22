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

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.lang.reflect.Proxy

@Test(groups = ["rendering"])
class WorldTextMeshTest {

    private fun page(id: Int) = Proxy.newProxyInstance(ShaderTexture::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, method, _ -> if (method.name == "getShaderId") id else null } as ShaderTexture

    fun `a page draws all its quads and no others`() {
        val builder = BillboardTextMeshBuilder(GuiRenderTestUtil.create().context)
        val quad = if (builder.primitive == PrimitiveTypes.QUAD) 4 else 6
        for (id in listOf(7, 7, 9, 7)) builder.addChar(Vec2f.EMPTY, Vec2f(5.0f, 8.0f), page(id), Vec2f.EMPTY, Vec2f(1.0f, 1.0f), 0.0f, 0.0f, ChatColors.WHITE, null)
        val mesh = builder.bake()
        assertEquals(mesh.pages, listOf(7, 9))

        val draws = ArrayList<Pair<Int, Int>>()
        mesh::buffer.forceSet(Proxy.newProxyInstance(VertexBuffer::class.java.classLoader, arrayOf(VertexBuffer::class.java)) { _, method, args ->
            if (method.name == "draw") draws += Pair(args[0] as Int, args[1] as Int)
            null
        } as VertexBuffer)
        mesh.draw(7)
        assertEquals(draws, listOf(Pair(0, 2 * quad), Pair(3 * quad, quad)))
        draws.clear()
        mesh.draw(9)
        assertEquals(draws, listOf(Pair(2 * quad, quad)))
    }
}
