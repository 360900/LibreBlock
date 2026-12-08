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

package org.libreblock.data.registries.item.items.tool

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.tool.properties.LeveledTool
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager

abstract class LeveledToolItem(identifier: ResourceLocation) : ToolItem(identifier), LeveledTool {

    private fun isLevelSuitable(tags: TagManager, state: BlockState): Boolean? {
        val miningTag = this.tag ?: return null
        val tags = tags[MinecraftTagTypes.BLOCK] ?: return null
        val tag = tags[miningTag] ?: return null
        if (state.block !in tag) {
            return false
        }
        for (level in ToolLevels.REVERSED) {
            val levelTag = tags[level.tag ?: continue] ?: continue
            if (state.block in levelTag) {
                // minimum tool level required
                return this.level >= level
            }
        }
        return true
    }

    override fun isLevelSuitable(session: PlaySession, state: BlockState): Boolean? {
        return isLevelSuitable(session.tags, state) ?: isLevelSuitable(session.legacyTags, state)
    }
}
