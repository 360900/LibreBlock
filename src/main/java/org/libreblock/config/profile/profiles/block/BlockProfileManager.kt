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

package org.libreblock.config.profile.profiles.block

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.options.OptionsSpec
import org.libreblock.config.profile.storage.CarriedSettings
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager

object BlockProfileManager : StorageProfileManager<BlockProfile>() {
    override val type get() = BlockProfile
    override val latestVersion get() = 1

    /** The first release had a default view distance of 10 and a simulation distance of 8, and allowed other ranges. */
    override fun upgrade(data: ObjectNode): Boolean {
        if (data["outline"]?.nullCast<ObjectNode>()?.has("high_contrast") != false || data["rendering"]?.nullCast<ObjectNode>()?.has("cutout_leaves") != false) return false
        data[VIEW_DISTANCE]?.takeIf { it.isNumber }?.asInt()?.let {
            if (it == 10) return@let data.remove(VIEW_DISTANCE)
            val distance = it.coerceIn(ClientSettingsManager.MIN_VIEW_DISTANCE, ClientSettingsManager.maxViewDistance())
            data.put(VIEW_DISTANCE, distance)
            CarriedSettings.option(data, "renderDistance", "$distance") // even the default of today is a choice then
        }
        data[SIMULATION_DISTANCE]?.takeIf { it.isNumber }?.asInt()?.let {
            if (it == OLD_SIMULATION_DISTANCE) data.remove(SIMULATION_DISTANCE) else data.put(SIMULATION_DISTANCE, it.coerceIn(OptionsSpec.simulationMinDistance(), ClientSettingsManager.maxViewDistance()))
        }
        return true
    }

    const val OLD_SIMULATION_DISTANCE = 8
    private const val VIEW_DISTANCE = "view_distance"
    private const val SIMULATION_DISTANCE = "simulation_distance"
}
