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
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashActivity
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.crash.Restart
import org.libreblock.config.KeptFiles
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.AppliedArgument
import org.libreblock.util.crash.CrashReportUtil
import java.nio.file.Files
import java.nio.file.Path
import java.text.SimpleDateFormat
import java.util.Date

/** The quick play launch options (spec ui/world-options-remote statements 25, 26 and 31). */
class QuickPlayArgument : OptionGroup(), AppliedArgument {
    private val path by option("--quickPlayPath", help = "File for a record of the world joined, inside the home folder").multiple()
    private val singleplayer by option("--quickPlaySingleplayer", help = "Open the world with this folder name, or the last one played without a value").optionalValue("").multiple()
    private val multiplayer by option("--quickPlayMultiplayer", help = "Join the server with this address").multiple()
    private val realms by option("--quickPlayRealms", help = "Accepted for launchers; Realms are not supported").multiple()

    /** Runs once, after `--home`; an invalid combination writes a crash report and exits before the window opens. */
    override fun apply() {
        if (!Restart.restarted) try {
            QuickPlay.requested = QuickPlay.variant(path, singleplayer, multiplayer, realms)
        } catch (error: QuickPlay.QuickPlayException) {
            crash(error)
        }
        QuickPlayLog.path = path.firstOrNull()?.let { RunConfiguration.home.resolve(it) }
    }

    private fun crash(error: Throwable): Nothing {
        var failure: Throwable? = null
        var file: Path? = null
        val report = try {
            CrashReportUtil.createCrashReport(error, TITLE)
        } catch (thrown: Throwable) {
            CrashReport.least(TITLE, error, thrown) // the options are what went wrong, and this one is saved like the full one
        }
        try {
            val target = KeptFiles.report(RunConfiguration.home.resolve("crash-reports"), "crash-${SimpleDateFormat("yyyy-MM-dd-HH.mm.ss").format(Date())}")
            Files.writeString(target, report)
            file = target
        } catch (thrown: Throwable) {
            failure = thrown
        }
        ClientCrashes.printing {
            error.printStackTrace()
            failure?.printStackTrace()
        }
        ClientCrashes.refuse(CrashActivity.OPTIONS, if (failure == null) -1 else -2, report, file?.toFile(), reported = true)
    }

    private companion object {
        const val TITLE = "Failed to parse the quick play options"
    }
}
