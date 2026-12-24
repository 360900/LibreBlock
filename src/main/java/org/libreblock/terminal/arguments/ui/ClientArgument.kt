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

package org.libreblock.terminal.arguments.ui

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.deprecated
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import org.libreblock.client.ClientOptions
import org.libreblock.terminal.arguments.AppliedArgument

class ClientArgument : OptionGroup(), AppliedArgument {
    private val _noEros by option("--no-eros", help = "Old name of --no-title").flag(default = ClientOptions.skipTitle).deprecated("--no-eros is deprecated, use --no-title instead")
    val noTitle by option("--no-title", help = "Skip the title screen, together with --connect, --local or --singleplayer").flag(default = ClientOptions.skipTitle)
    val disableMultiplayer by option("--disableMultiplayer", help = "Switch multiplayer off in the menu").flag(default = ClientOptions.disableMultiplayer)
    val offlineDeveloperMode by option("--offlineDeveloperMode", help = "Do not contact the account services").flag(default = ClientOptions.offlineDeveloperMode)

    override fun apply() {
        ClientOptions.skipTitle = _noEros || noTitle
        ClientOptions.disableMultiplayer = disableMultiplayer
        ClientOptions.offlineDeveloperMode = offlineDeveloperMode
    }
}
