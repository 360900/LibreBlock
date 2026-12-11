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

package org.libreblock.camera.target.targets

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.TextFormattable
import org.libreblock.data.world.positions.BlockPosition
import java.util.*

class BlockTarget(
    position: Vec3d,
    distance: Double,
    direction: Directions,
    val state: BlockState,
    val entity: BlockEntity?,
    val blockPosition: BlockPosition,
    val inside: Boolean = false,
    val worldBorder: Boolean = false,
) : GenericTarget(position, distance, direction), TextFormattable {
    val cursor = position - blockPosition

    override fun toString(): String {
        return toText().legacy
    }

    override fun toText(): ChatComponent {
        val text = BaseComponent()

        text += "Block target "
        text += blockPosition
        text += ": "
        text += state.block.identifier

        text += "\n"

        if (state.properties.isNotEmpty()) {
            text += state.toTextProperties()
        }

        return text
    }

    override fun hashCode(): Int {
        return Objects.hash(blockPosition, state, distance)
    }

    override fun equals(other: Any?): Boolean {
        if (other !is BlockTarget) return false
        return distance == other.distance && blockPosition == other.blockPosition && state == other.state
    }
}
