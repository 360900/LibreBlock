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

package org.libreblock.config.profile.profiles.account

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.SimpleDelegate
import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.types.StringDelegate
import org.libreblock.config.profile.delegate.types.map.MapDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.accounts.Account
import org.libreblock.data.registries.identified.Namespaces.libreblock

/**
 * Profile for accounts
 */
class AccountProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    @Deprecated("Account warning", level = DeprecationLevel.HIDDEN)
    val NOTICE by StringDelegate(this, "NEVER EVER SHARE THIS FILE WITH SOMEBODY (NOT IN ISSUES, BUG REPORTS, NOWHERE!). IF YOU DO SO, YOU PUT YOUR ACCOUNTS AT HIGH RISK!!!")


    /**
     * Before using an account, it always tries to fetch the profile.
     * If the fetch is successful, we can be sure that the account is working.
     */
    var alwaysFetchProfile by BooleanDelegate(this, true)

    /**
     * LibreBlock prevents joining online servers with offline accounts.
     * If you still need to join that server (with an invalid secret key), enable it.
     */
    var ignoreNotEncryptedAccount by BooleanDelegate(this, false)

    /**
     * All accounts
     */
    @get:JsonInclude(JsonInclude.Include.NON_EMPTY)
    var entries: MutableMap<String, Account> by MapDelegate(this, mutableMapOf())
        private set

    @get:JsonProperty("selected")
    private var _selected: String? by SimpleDelegate(this, null)

    @get:JsonIgnore
    var selected: Account? by SimpleDelegate(this, null)

    private var resolving = false

    init {
        this::selected.observe(this) { if (!resolving) _selected = it?.id }
        this::_selected.observe(this, true) { resolve(it) }
        this::entries.observeMap(this) { if (selected == null) resolve(_selected) } // the file may name the account before its entry
    }

    /** Selects [account] for the next starts too, also where it is the one of [use] already: no change tells of that. */
    fun select(account: Account?) {
        selected = account
        _selected = account?.id
    }

    /** An id without an entry yet stays: the entry may follow. */
    private fun resolve(id: String?) = use(entries[id])

    /** Selects [account], which may be none of [entries], for this start only: the file keeps the one that was selected before. */
    fun use(account: Account?) {
        resolving = true
        try {
            selected = account
        } finally {
            resolving = false
        }
    }

    /** The id of the selected account if there is no such account. */
    @get:JsonIgnore
    val absent: String? get() = _selected?.takeIf { it !in entries }

    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }


    companion object : ProfileType<AccountProfile> {
        override val identifier = libreblock("account")
        override val clazz = AccountProfile::class.java

        override fun create(storage: ProfileStorage?) = AccountProfile(storage)
    }
}
