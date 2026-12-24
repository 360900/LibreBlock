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

package org.libreblock.config.profile.profiles.controls

import com.fasterxml.jackson.databind.node.ObjectNode
import org.libreblock.config.profile.storage.StorageProfileManager

object ControlsProfileManager : StorageProfileManager<ControlsProfile>() {
    override val type get() = ControlsProfile
    override val latestVersion get() = 6

    override fun migrate(version: Int, data: ObjectNode) = when (version) {
        1 -> ControlsProfileMigration.migrate1(data)
        2 -> ControlsProfileMigration.migrate2(data)
        3 -> ControlsProfileMigration.migrate3(data)
        4 -> ControlsProfileMigration.migrate4(data)
        5 -> ControlsProfileMigration.migrate5(data)
        else -> Unit
    }
}
