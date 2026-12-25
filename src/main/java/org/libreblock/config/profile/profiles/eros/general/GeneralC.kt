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

package org.libreblock.config.profile.profiles.eros.general

import org.libreblock.config.profile.delegate.types.StringDelegate
import org.libreblock.config.profile.delegate.types.map.MapDelegate
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.registries.identified.ResourceLocation

class GeneralC(profile: ErosProfile) {
    /**
     * LanguageFile to use for eros. This is also the fallback language for other profiles
     */
    var language: String by StringDelegate(profile, LanguageUtil.FALLBACK_LANGUAGE)

    /**
     * Profiles to use for connections
     * If profile is not set or not found, the global default profile is used
     */
    var profileOverrides: MutableMap<ResourceLocation, String> by MapDelegate(profile, mutableMapOf())
}
