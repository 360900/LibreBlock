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

package org.libreblock.gui.eros.main

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.eros.main.about.AboutController
import org.libreblock.gui.eros.main.account.AccountController
import org.libreblock.gui.eros.main.mods.ModsController
import org.libreblock.gui.eros.main.play.PlayController
import org.libreblock.gui.eros.main.profiles.ProfilesController
import org.libreblock.util.KUtil.toResourceLocation

enum class ErosMainActivities(
    val layout: ResourceLocation,
) {
    PLAY(PlayController.LAYOUT),
    PROFILES(ProfilesController.LAYOUT),
    HELP("".toResourceLocation()),
    MODS(ModsController.LAYOUT),
    ABOUT(AboutController.LAYOUT),


    ACCOUNT(AccountController.LAYOUT),
    ;

    companion object : ValuesEnum<ErosMainActivities> {
        override val VALUES: Array<ErosMainActivities> = values()
        override val NAME_MAP: Map<String, ErosMainActivities> = EnumUtil.getEnumValues(VALUES)
    }
}
