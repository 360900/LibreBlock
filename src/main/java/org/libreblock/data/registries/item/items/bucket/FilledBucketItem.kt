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

package org.libreblock.data.registries.item.items.bucket

import de.bixilon.kutil.cast.CastUtil
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.FluidFactory
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.items.fluid.FluidItem
import org.libreblock.data.registries.registries.Registries

open class FilledBucketItem<T : Fluid>(
    identifier: ResourceLocation,
    factory: FluidFactory<T>,
) : BucketItem(identifier), FluidItem {
    override var fluid: Fluid = CastUtil.unsafeNull()
        protected set

    init {
        this::fluid.inject(factory.identifier)
    }

    open class Lava(resourceLocation: ResourceLocation = this.identifier) : FilledBucketItem<LavaFluid>(resourceLocation, LavaFluid) {

        companion object : ItemFactory<Lava> {
            override val identifier = minecraft("lava_bucket")

            override fun build(registries: Registries, data: JsonObject) = Lava()
        }
    }

    open class Water(resourceLocation: ResourceLocation = this.identifier) : FilledBucketItem<WaterFluid>(resourceLocation, WaterFluid) {

        companion object : ItemFactory<Water> {
            override val identifier = minecraft("water_bucket")

            override fun build(registries: Registries, data: JsonObject) = Water()
        }
    }
}
