/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.terminal.arguments.connect

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.optionalValue
import org.libreblock.client.quickplay.QuickPlay
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.AppliedArgument
import org.libreblock.util.crash.CrashReportUtil
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.system.exitProcess

/** The quick play launch options (spec ui/world-options-remote statements 25, 26 and 31). */
class QuickPlayArgument : OptionGroup(), AppliedArgument {
    private val path by option("--quickPlayPath").multiple()
    private val singleplayer by option("--quickPlaySingleplayer").optionalValue("").multiple()
    private val multiplayer by option("--quickPlayMultiplayer").multiple()
    private val realms by option("--quickPlayRealms").multiple()

    /** Runs once, after `--home`; an invalid combination writes a crash report and exits before the window opens. */
    override fun apply() {
        try {
            QuickPlay.requested = QuickPlay.variant(path, singleplayer, multiplayer, realms)
        } catch (error: QuickPlay.QuickPlayException) {
            crash(error)
        }
        QuickPlayLog.path = path.firstOrNull()?.let { RunConfiguration.home.resolve(it) }
    }

    private fun crash(error: Throwable): Nothing {
        error.printStackTrace()
        val saved = try {
            val folder = RunConfiguration.home.resolve("crash-reports")
            Files.createDirectories(folder)
            Files.writeString(folder.resolve("crash-${SimpleDateFormat("yyyy-MM-dd-HH.mm.ss").format(Date())}.txt"), CrashReportUtil.createCrashReport(error, "Failed to parse the quick play options"))
            true
        } catch (failure: Throwable) {
            failure.printStackTrace()
            false
        }
        exitProcess(if (saved) -1 else -2)
    }
}
