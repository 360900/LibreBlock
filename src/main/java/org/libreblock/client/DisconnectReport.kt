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

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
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
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.time.LocalDateTime
import java.util.*
import kotlin.concurrent.thread

object DisconnectReport {

    /** A report whose text differs only by the entries added since when it is written again. */
    internal class Content(private val report: CrashReport, private val comment: String) {
        private val time = LocalDateTime.now()

        fun text() = report.text(time, comment, "Network Protocol Error Report")

        /** Adds what the system tells, which may take long. */
        internal fun fillHost() = ClientCrashes.fillHost(report)
    }

    /** Everything that needs the [session]; [Content.fillHost] adds the rest. */
    internal fun build(session: PlaySession, error: Throwable): Content {
        val handling = error as? PacketHandleException
        val cause = handling?.cause ?: error
        val loading = cause as? RegistryLoadException
        val report = CrashReport(loading?.title ?: if (handling != null) "Packet handling error" else "Disconnected with an error", cause)
        loading?.let { report.sections += it.sections }
        handling?.packet?.let { (name, state) -> ClientCrashes.packet(report, name, state, session) } ?: ClientCrashes.connection(report, (session.connection as? NetworkConnection)?.state, session)
        for (section in report.sections) section.frames = emptyArray()
        ClientCrashes.fillClient(report)
        val link = session.serverLinks.find(ServerLink.REPORT_BUG)?.let { "\n// Server bug reporting link: ${it.uri}" }.orEmpty()
        return Content(report, CrashReport.comment(System.nanoTime()) + link)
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

    /** Writes the report without waiting for what the system tells; a thread of its own adds that. */
    fun save(session: PlaySession, error: Throwable): File? {
        return try {
            val file = KeptFiles.report(RunConfiguration.home / "debug", "disconnect-${SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(Date())}-client").toFile()
            val content = build(session, error)
            file.writeText(content.text())
            Log.log(LogMessageType.NETWORK, LogLevels.INFO) { "Saved disconnect report to $file" }
            catchAll { thread(name = "Disconnect report", isDaemon = true) { complete(file.toPath(), content) } }
            file
        } catch (exception: Throwable) {
            Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Can not save disconnect report: $exception" }
            null
        }
    }

    /** Replaces [file] by the whole report in one step; it stays as it is if that fails or the client ends before. */
    private fun complete(file: Path, content: Content) {
        try {
            content.fillHost()
            if (!Files.exists(file)) return // deleted meanwhile
            val temporary = KeptFiles.temporary(file)
            try {
                KeptFiles.write(temporary, content.text().toByteArray(), file)
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(temporary)
            }
        } catch (exception: Throwable) {
            Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Can not add the system details to $file: $exception" }
        }
    }
}
