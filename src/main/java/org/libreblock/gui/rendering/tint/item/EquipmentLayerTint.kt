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

package org.libreblock.gui.rendering.tint.item

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.gui.rendering.tint.item.ItemTintSource.Companion.opaque

/** The color of a worn equipment layer (rendering/item-glint-dye, rule 11); 0 skips the layer. */
object EquipmentLayerTint {

    fun color(stack: ItemStack, dyeable: Boolean, undyed: Int?): Int {
        if (!dyeable) return -1
        return stack.components.dyedColor?.let { opaque(it) } ?: undyed?.let { opaque(it) } ?: 0
    }
}
