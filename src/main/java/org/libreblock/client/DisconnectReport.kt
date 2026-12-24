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

package org.libreblock.client

import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.config.KeptFiles
import org.libreblock.data.registries.registries.synced.RegistryLoadException
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.ServerLink.Companion.find
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

object DisconnectReport {

    fun build(session: PlaySession, error: Throwable): String {
        val handling = error as? PacketHandleException
        val cause = handling?.cause ?: error
        val loading = cause as? RegistryLoadException
        val report = CrashReport(loading?.title ?: if (handling != null) "Packet handling error" else "Disconnected with an error", cause)
        loading?.let { report.sections += it.sections }
        handling?.packet?.let { (name, state) -> ClientCrashes.packet(report, name, state, session) } ?: ClientCrashes.connection(report, (session.connection as? NetworkConnection)?.state, session)
        for (section in report.sections) section.frames = emptyArray()
        ClientCrashes.fillSystem(report)
        val link = session.serverLinks.find(ServerLink.REPORT_BUG)?.let { "\n// Server bug reporting link: ${it.uri}" }.orEmpty()
        return report.text(comment = CrashReport.comment(System.nanoTime()) + link, kind = "Network Protocol Error Report")
    }

    fun connection(session: PlaySession): Array<Pair<String, Any?>> {
        val local = session.connection !is NetworkConnection || SingleplayerSessions.manager(session) != null
        val server = session.server
        return arrayOf(
            "Is Local" to local,
            "Server type" to when {
                server == null -> "<none>"
                server.isLan -> "LAN"
                server.isRealm -> "REALM"
                else -> "OTHER"
            },
            "Server brand" to session.serverInfo.brand,
        )
    }

    fun save(session: PlaySession, error: Throwable): File? {
        return try {
            val file = KeptFiles.report(RunConfiguration.home / "debug", "disconnect-${SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(Date())}-client").toFile()
            file.writeText(build(session, error))
            Log.log(LogMessageType.NETWORK, LogLevels.INFO) { "Saved disconnect report to $file" }
            file
        } catch (exception: Throwable) {
            Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Can not save disconnect report: $exception" }
            null
        }
    }
}
