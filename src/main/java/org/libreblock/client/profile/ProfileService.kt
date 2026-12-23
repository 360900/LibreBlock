/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.profile

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileUtil.isValidName
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext

object ProfileService {

    fun managers(): List<StorageProfileManager<*>> = ProfileManagers.toList()

    fun profiles(manager: StorageProfileManager<*>): List<Profile> = manager.profiles.values.sortedBy { it.storage?.name }

    fun canCreate(manager: StorageProfileManager<*>, name: String): Boolean = name.isValidName() && manager[name] == null

    fun create(manager: StorageProfileManager<*>, name: String): Profile? {
        if (!canCreate(manager, name)) return null
        return manager.typed().create(name)
    }

    fun delete(manager: StorageProfileManager<*>, profile: Profile): Boolean {
        val typed = manager.typed()
        if (typed.selected === profile) return false
        typed.delete(profile)
        return true
    }

    fun select(manager: StorageProfileManager<*>, profile: Profile) {
        manager.typed().selected = profile
    }

    /** Applies the selected profiles to the live client without recreating it */
    fun apply(context: RenderContext) {
        val profiles = SelectedProfiles()
        val environment = context.rendering.environment
        environment.profiles = profiles
        if (context.environment !== environment) context.environment = context.environment.copy(profiles = profiles)
        context.profile = profiles.rendering
        GameOptionsManager.useKeys(profiles.controls)
        IntegratedLanguage.load(profiles.eros.general.language)
    }

    @Suppress("UNCHECKED_CAST")
    private fun StorageProfileManager<*>.typed() = unsafeCast<StorageProfileManager<Profile>>()
}
