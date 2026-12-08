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

import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.PixLyzerFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.Registry

class FluidRegistry : Registry<Fluid>(codec = PixLyzerFluid, integrated = FluidFactories) {
    // yep, bad design, but physics heavy rely on them atm, boosting performance a lot
    var water: Fluid? = null
    var lava: Fluid? = null

    fun updateWaterLava() {
        water = this[WaterFluid]
        lava = this[LavaFluid]
    }

    override fun postInit(registries: Registries) {
        updateWaterLava()
    }
}
