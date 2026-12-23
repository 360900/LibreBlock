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

package org.libreblock.data.accounts.types.offline

import com.fasterxml.jackson.annotation.JacksonInject
import com.fasterxml.jackson.annotation.JsonIgnore
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import java.util.*

class OfflineAccount(username: String, @JacksonInject storage: ProfileStorage?) : Account(username, storage) {
    override val id: String = username
    @get:JsonIgnore override val uuid: UUID = ResolvableProfile.offline(username)
    override val type = identifier
    override var state: AccountStates
        get() = AccountStates.WORKING
        set(value) {}

    override val capabilities = AccountCapabilities.set()

    @JsonIgnore
    override val properties: PlayerProperties = PlayerProperties()

    override fun join(serverId: String) = Unit

    override fun logout() = Unit

    override fun check(latch: AbstractLatch?) = Unit

    override fun toString(): String {
        return "OfflineAccount{$username}"
    }

    companion object : Identified {
        override val identifier = libreblock("offline_account")
    }
}
