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

package org.libreblock.data.registries.fluid

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.data.registries.fluid.fluids.EmptyFluid
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.integrated.IntegratedRegistry
import org.libreblock.data.registries.registries.Registries

object FluidFactories : DefaultFactory<FluidFactory<*>>(
    EmptyFluid,
    WaterFluid,
    LavaFluid,
), IntegratedRegistry<Fluid> {

    override fun build(name: ResourceLocation, registries: Registries, data: JsonObject): Fluid? {
        return this[name]?.build(name, registries)
    }
}
