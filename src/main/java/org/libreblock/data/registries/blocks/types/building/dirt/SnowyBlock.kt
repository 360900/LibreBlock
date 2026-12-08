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

package org.libreblock.data.registries.blocks.types.building.dirt

import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.properties.primitives.BooleanProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser
import org.libreblock.protocol.versions.Version

abstract class SnowyBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), ModelChooser {

    override fun registerProperties(version: Version, list: MapPropertyList) {
        super<Block>.registerProperties(version, list)
        list += SNOWY
    }


    companion object {
        val SNOWY = BooleanProperty("snowy")
    }
}
