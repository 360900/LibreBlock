/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.tags.block

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager

object MinecraftBlockTags {
    val SOUL_SPEED_BLOCKS = minecraft("soul_speed_blocks")


    fun Block.isIn(tags: TagManager, name: ResourceLocation?): Boolean {
        return tags.isIn(MinecraftTagTypes.BLOCK, name, this)
    }

    fun BlockState?.isIn(tags: TagManager, name: ResourceLocation?): Boolean {
        return tags.isIn(MinecraftTagTypes.BLOCK, name, this?.block)
    }

    fun Block.isIn(tags: TagList<RegistryItem>?, name: ResourceLocation?): Boolean {
        return tags?.isIn(name, this) ?: return false
    }
}
