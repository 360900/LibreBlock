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

package org.libreblock.config.profile.profiles.account

import com.fasterxml.jackson.databind.node.ObjectNode
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object AccountProfileManager : StorageProfileManager<AccountProfile>() {
    override val type get() = AccountProfile
    override val latestVersion get() = 2
    override val private get() = true


    override fun load() {
        super.load()
        selected.absent?.let { id -> Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "The selected account $id does not exist, choose another one" } }
    }

    override fun migrate(version: Int, data: ObjectNode) = when (version) {
        1 -> AccountProfileMigration.migrate1(data)
        else -> Unit
    }
}
