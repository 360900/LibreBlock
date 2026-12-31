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

package org.libreblock.util.crash.section

import org.libreblock.config.profile.ProfileOptions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.CommandLineArguments
import org.libreblock.util.logging.ArgumentSecrets
import java.lang.management.ManagementFactory

class RuntimeSection : CrashSection(
    "Runtime details", arrayOf(
        "Start arguments" to arguments(),
        "JVM flags" to ArgumentSecrets.hide(ManagementFactory.getRuntimeMXBean().inputArguments),
        "Environment" to System.getenv().keys, // values may be secrets
        "Home path" to RunConfiguration.home,
        "Profiles path" to ProfileOptions.path,
    )
) {
    private companion object {
        fun arguments(): List<String>? {
            val arguments: List<String>? = CommandLineArguments.raw // null in a crash before the command line was read
            return arguments?.let(ArgumentSecrets::hide)
        }
    }
}
