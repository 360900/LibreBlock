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

package org.libreblock.data.registries.item.items.bucket

import de.bixilon.kutil.json.JsonObject
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.pixlyzer.snow.PowderSnowBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.block.PlaceableItem
import org.libreblock.data.registries.item.items.fluid.FluidDrainable
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.network.session.play.PlaySession


abstract class BucketItem(identifier: ResourceLocation) : Item(identifier) {

    open class EmptyBucketItem(identifier: ResourceLocation = this.identifier) : BucketItem(identifier), FluidDrainable, StackableItem {
        override val maxStackSize get() = 16

        companion object : ItemFactory<BucketItem> {
            override val identifier = minecraft("bucket")

            override fun build(registries: Registries, data: JsonObject) = EmptyBucketItem()
        }
    }

    open class PowderSnowBucketItem(identifier: ResourceLocation = this.identifier) : BucketItem(identifier), PlaceableItem {
        protected var block: Block = this::block.inject(PowderSnowBlock.identifier)
            private set
        override val placeSound get() = EMPTY_POWDER_SNOW

        override fun getPlacementState(session: PlaySession, target: BlockTarget, stack: ItemStack) = block.states.default

        companion object : ItemFactory<BucketItem> {
            override val identifier = minecraft("powder_snow_bucket")
            private val EMPTY_POWDER_SNOW = minecraft("item.bucket.empty_powder_snow")

            override fun build(registries: Registries, data: JsonObject) = PowderSnowBucketItem()
        }
    }
}
