/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.util.mesh.builder.quad

import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.ints.IntList
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.dynamic.HeldTextures
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

abstract class QuadMeshBuilder(
    context: RenderContext,
    struct: MeshStruct,
    estimate: Int = 512,
    data: FloatList? = null,
    index: IntList? = null,
    held: HeldTextures = HeldTextures(),
) : MeshBuilder(context, struct, if (PrimitiveTypes.QUAD in context.system.primitives) PrimitiveTypes.QUAD else PrimitiveTypes.TRIANGLE, estimate, data, index, held), QuadConsumer {
    protected val remap = this.primitive == PrimitiveTypes.TRIANGLE

    override fun addIndexQuad(front: Boolean, reverse: Boolean) {
        val data = _data
        val offset = if (data != null) (data.size / struct.floats) - PrimitiveTypes.QUAD.vertices else 0
        assert(offset >= 0)

        if (remap) {
            IndexUtil.addTriangleQuad(index, offset, front, reverse)
        } else {
            // That could be left out (=> no index buffer)
            IndexUtil.addNativeQuad(index, offset, front, reverse)
        }
    }
}
