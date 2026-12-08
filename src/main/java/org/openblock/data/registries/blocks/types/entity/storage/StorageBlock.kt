/*
 * OpenBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.data.registries.blocks.types.entity.storage

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.openblock.camera.target.targets.BlockTarget
import org.openblock.config.DebugOptions
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.entities.block.container.storage.ChestBlockEntity
import org.openblock.data.entities.block.container.storage.StorageBlockEntity
import org.openblock.data.entities.entities.player.Hands
import org.openblock.data.registries.blocks.types.entity.BlockWithEntity
import org.openblock.data.registries.blocks.types.properties.InteractBlockHandler
import org.openblock.input.interaction.InteractionResults
import org.openblock.protocol.network.session.play.PlaySession

interface StorageBlock<T : StorageBlockEntity> : BlockWithEntity<T>, InteractBlockHandler {

    override fun interact(session: PlaySession, target: BlockTarget, hand: Hands, stack: ItemStack?): InteractionResults {
        if (!DebugOptions.FORCE_CHEST_ANIMATION) return super.interact(session, target, hand, stack)

        val entity = target.entity.unsafeCast<ChestBlockEntity>()
        entity.setBlockActionData(0, if (entity.viewing > 0) 0 else 1)
        return InteractionResults.SUCCESS
    }
}
