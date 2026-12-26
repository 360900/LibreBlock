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

package org.libreblock.config.profile.profiles.eros

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.profile.storage.CarriedSettings
import org.libreblock.config.profile.storage.StorageProfileManager

object ErosProfileManager : StorageProfileManager<ErosProfile>() {
    override val type get() = ErosProfile
    override val latestVersion get() = 1

    /** The old launcher kept the servers here and chose the account profile. */
    override fun upgrade(data: ObjectNode): Boolean {
        val general = data["general"]?.nullCast<ObjectNode>()
        if (general?.get("language")?.asText()?.endsWith('_') == true) general.remove("language") // of a system without a country
        val servers = data["server"]?.nullCast<ObjectNode>()?.remove("entries")
        val accounts = general?.remove("account_profile")
        if (servers != null && servers.isArray && !servers.isEmpty) CarriedSettings.put(data, CarriedSettings.SERVERS, servers)
        if (accounts?.isTextual == true) CarriedSettings.put(data, CarriedSettings.ACCOUNTS, accounts)
        return servers != null || accounts != null
    }
}
