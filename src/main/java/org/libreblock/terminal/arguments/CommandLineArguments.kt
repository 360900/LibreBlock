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

package org.libreblock.terminal.arguments

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse as cliktParse
import com.github.ajalt.clikt.parameters.groups.groupSwitch
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.optionalValue
import com.github.ajalt.clikt.parsers.CommandLineParser
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashActivity
import org.libreblock.client.crash.Restart
import org.libreblock.commands.stack.print.SystemPrintTarget
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.connect.AutoConnectArgument
import org.libreblock.terminal.arguments.connect.AutoConnectFactory
import org.libreblock.terminal.arguments.connect.ConnectArgument
import org.libreblock.terminal.arguments.connect.LocalArgument
import org.libreblock.terminal.arguments.connect.QuickPlayArgument
import org.libreblock.terminal.arguments.connect.SingleplayerArgument
import org.libreblock.terminal.arguments.ui.ClientArgument
import org.libreblock.terminal.arguments.ui.RenderingArgument
import org.libreblock.terminal.arguments.ui.UiArgument
import org.libreblock.terminal.commands.AboutCommand.printAbout
import kotlin.system.exitProcess

/** Options that are right one by one but not together. */
class ConflictError(message: String, option: String? = null) : UsageError(message, option)

object CommandLineArguments : CliktCommand(RunConfiguration.APPLICATION_NAME), AppliedArgument {
    val log by LogArgument()
    val mod by ModArgument()
    val mojang by MojangArgument()
    val profile by ProfileArgument()
    val storage by StorageArgument()
    val update by UpdateArgument()

    val client by ClientArgument()
    val rendering by RenderingArgument()
    val ui by UiArgument()

    val singleplayer by SingleplayerArgument()
    val quickPlay by QuickPlayArgument()

    private val connector: AutoConnectFactory? by option(help = "Join a test world without a server, or the server at --address").groupSwitch(
        "--local" to LocalArgument(),
        "--connect" to ConnectArgument(),
    )
    val connect by AutoConnectArgument { if (Restart.restarted) null else connector ?: singleplayer.factory }

    override val treatUnknownOptionsAsArgs = true
    private val ignored by argument("ignored", help = "Unknown options and values, ignored").multiple()
    private val version by option("--version", help = "Print the version and exit; a value is ignored").convert { false }.optionalValue(true)

    private val COLORS = Regex("\u001B\\[[0-9;]*m")
    var raw: List<String> = unsafeNull()

    fun parse(args: Array<String>) {
        val list = args.toList()
        raw = list
        try {
            cliktParse(args)
        } catch (error: CliktError) {
            exit(error)
        }
    }

    /** Whether [args] ask for a start without any window: for a crash before [parse]. */
    fun headless(args: List<String>) = CommandLineParser.parse(this, args).invocation.optionInvocations.keys.any { "--headless" in it.names }

    /** Starts the join the arguments ask for; some values can only be checked now. */
    fun join() = try {
        connect.connect()
    } catch (error: UsageError) {
        error.context = currentContext
        exit(error)
    }

    private fun exit(error: CliktError): Nothing {
        if (error.statusCode == 0) {
            echoFormattedHelp(error)
            exitProcess(0)
        }
        ClientCrashes.printing { echoFormattedHelp(error) }
        if (error is ConflictError) ClientCrashes.refuse(CrashActivity.OPTIONS, -5, getFormattedHelp(error).orEmpty().replace(COLORS, ""))
        exitProcess(-5)
    }

    override fun apply() {
        log.apply()
        mod.apply()
        mojang.apply()
        profile.apply()
        storage.apply()
        update.apply()

        client.apply()
        rendering.apply()
        ui.apply()
        if (!Restart.restarted && connector != null && singleplayer.world != null) throw ConflictError("--singleplayer can not be combined with --local or --connect")
        rendering.check()
        quickPlay.apply()
    }

    override fun run() {
        if (version == true) {
            LibreBlockProperties = LibreBlockPropertiesLoader.read() ?: LibreBlockPropertiesLoader.UNKNOWN
            SystemPrintTarget.printAbout()
            throw ProgramResult(0)
        }
        apply()
    }
}
