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
import org.libreblock.config.KeptFiles
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.ServerLink.Companion.find
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.crash.CrashReportBuilder
import org.libreblock.util.crash.CrashReportUtil
import org.libreblock.util.crash.section.CrashSection
import org.libreblock.util.crash.section.GeneralSection
import org.libreblock.util.crash.section.ThrowableSection
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

object DisconnectReport {

    fun build(session: PlaySession, error: Throwable): String {
        val comments = mutableListOf(CrashReportUtil.CRASH_REPORT_COMMENTS.random())
        session.serverLinks.find(ServerLink.REPORT_BUG)?.let { comments += "Server bug reporting link: ${it.uri}" }
        val builder = CrashReportBuilder("LibreBlock Disconnect Report", comments)
        builder += GeneralSection("Disconnected with an error")
        builder += ThrowableSection(error)
        builder += CrashSection("Connection", connection(session))
        builder += CrashSection("Custom Server Details", session.reportDetails.toList().toTypedArray())
        return builder.build()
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
