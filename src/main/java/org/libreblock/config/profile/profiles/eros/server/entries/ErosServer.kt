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

package org.libreblock.config.profile.profiles.eros.server.entries

import com.fasterxml.jackson.annotation.JacksonInject
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.assets.util.HashTypes
import org.libreblock.config.profile.delegate.SimpleDelegate
import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.types.NullableStringDelegate
import org.libreblock.config.profile.delegate.types.map.MapDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.storage.ProfileExchange
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions

class ErosServer(
    @JacksonInject profile: ErosProfile,
    address: String,
    name: ChatComponent = ChatComponent.of(address),
    forcedVersion: Any? = null, // must be version
    profiles: MutableMap<ResourceLocation, String> = mutableMapOf(),
    queryVersion: Boolean = true,
) : AbstractServer, ProfileExchange.Member {
    private val owner = Owner(profile)

    init {
        check(forcedVersion == null || forcedVersion is Version)
    }

    /**
     * Server-address as string. May contain the port
     */
    override var address by SimpleDelegate(owner, address) { check(it.isNotBlank()) { "Server address must not be blank!" } }

    /**
     * Server name (showed in eros)
     */
    override var name by SimpleDelegate(owner, name) { check(it.message.isNotBlank()) { "Server name must not be blank!" } }

    /**
     * Sends version -1 in the handshake to query the servers version
     */
    override var queryVersion by BooleanDelegate(owner, queryVersion)

    /**
     * Profiles to use for the session to the server.
     * Changing profiles requires reconnect
     * If profile is unset, defaults to eros global profiles
     */
    @get:JsonInclude(JsonInclude.Include.NON_EMPTY)
    override var profiles: MutableMap<ResourceLocation, String> by MapDelegate(owner, profiles)

    @get:JsonProperty("forcedVersion")
    @get:JsonInclude(JsonInclude.Include.NON_NULL)
    private var _forcedVersion: String? by SimpleDelegate(owner, (forcedVersion as Version?)?.name)

    @get:JsonIgnore
    override var forcedVersion: Version? by SimpleDelegate(owner, forcedVersion as Version?)

    init {
        this::forcedVersion.observe(this) { _forcedVersion = it?.name }
        this::_forcedVersion.observe(this, true) { this.forcedVersion = Versions[it] }
    }

    @get:JsonProperty("acceptTextures")
    @get:JsonInclude(JsonInclude.Include.NON_NULL)
    override var acceptTextures: Boolean? by SimpleDelegate(owner, null)

    @get:JsonInclude(JsonInclude.Include.NON_DEFAULT)
    override var faviconHash: String? by NullableStringDelegate(owner, null) { if (it != null) check(it.length == HashTypes.SHA256.length) { "Not a valid sha256 hash!" } }

    override fun moveTo(profile: Profile) {
        owner.profile = profile
    }

    private class Owner(var profile: Profile) : Profile {
        override var storage: ProfileStorage?
            get() = profile.storage
            set(value) {
                profile.storage = value
            }
        override val lock get() = profile.lock
    }
}
