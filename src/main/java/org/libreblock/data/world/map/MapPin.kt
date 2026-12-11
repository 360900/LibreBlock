/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.map

import org.libreblock.data.text.ChatComponent

data class MapPin(
    val type: MapPinTypes,
    val x: Byte,
    val y: Byte,
    val rotation: Int,
    val displayName: ChatComponent? = null,
) {
    val centerX: Float get() = x / 2.0f + 64.0f
    val centerY: Float get() = y / 2.0f + 64.0f
    val angleDegrees: Float get() = (rotation and 0x0F) * 22.5f
}
