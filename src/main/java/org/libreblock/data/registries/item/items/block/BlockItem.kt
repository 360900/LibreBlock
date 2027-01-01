/*
 * LibreBlock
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

package org.libreblock.data.registries.item.items.block

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.protocol.network.session.play.PlaySession

abstract class BlockItem<T : Block>(identifier: ResourceLocation) : Item(identifier), StackableItem, PlaceableItem {
    var block: T = unsafeNull()
        private set
    protected abstract val _block: Identified
    override val translationKey: ResourceLocation get() = block.translationKey
    override var model: ItemRender?
        get() = super.model ?: block.model ?: block.states.default.model
        set(value) {
            super.model = value
        }

    init {
        BLOCK_FIELD.inject<RegistryItem>(_block)
    }

    override fun getPlacementState(session: PlaySession, target: BlockTarget, stack: ItemStack) = block.states.default


    private companion object {
        private val BLOCK_FIELD = BlockItem<*>::block.field
    }
}
