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

package org.libreblock.data.entities.data.types

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

object RotationsEntityDataType : EntityDataType<Vec3f> {

    override fun read(buffer: PlayInByteBuffer): Vec3f {
        return Vec3f(normalize(buffer.readFloat()), normalize(buffer.readFloat()), normalize(buffer.readFloat()))
    }

    private fun normalize(value: Float): Float {
        if (!value.isFinite()) return 0.0f
        return value % 360.0f
    }
}
