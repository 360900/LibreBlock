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

package org.libreblock.data.registries.blocks.types.pixlyzer

import org.libreblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries

/** A small block without own rules, left out in the distance. */
open class MinorBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : PixLyzerBlock(identifier, registries, data) {
    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT

    companion object : PixLyzerBlockFactory<MinorBlock> {
        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): MinorBlock {
            return MinorBlock(identifier, registries, data)
        }
    }
}
