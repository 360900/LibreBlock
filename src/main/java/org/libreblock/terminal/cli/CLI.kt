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

package org.libreblock.terminal.cli

import com.sun.jna.LastErrorException
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.shutdown.AbstractShutdownReason
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.string.WhitespaceUtil.trimWhitespaces
import org.libreblock.commands.errors.ReaderError
import org.libreblock.commands.nodes.RootNode
import org.libreblock.gui.eros.crash.CrashReportState
import org.libreblock.main.LibreBlockBoot
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.terminal.Commands
import org.libreblock.terminal.commands.CommandException
import org.libreblock.terminal.commands.session.SessionCommand
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.jline.reader.*
import org.jline.terminal.Terminal
import org.jline.terminal.TerminalBuilder
import java.io.IOError
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

object CLI {
    const val CLI_PREFIX = '.'
    private const val CLOSE_MS = 1_000L
    var session: PlaySession? by observed(null)
    val commands = RootNode()
    private val activeTerminal = AtomicReference<Terminal>()

    @Synchronized
    private fun register() {
        commands.clear()
        val session = this.session

        for (command in Commands.COMMANDS) {
            if (command is SessionCommand && session == null) {
                continue
            }
            commands.addChild(command.node ?: continue)
        }
    }


    fun startThread(latch: AbstractLatch?) {
        latch?.inc()
        Thread({ latch?.dec(); startLoop() }, "CLI").start()
    }

    private fun startLoop() {
        register()
        val builder = TerminalBuilder.builder()

        val terminal: Terminal = builder.build()
        activeTerminal.set(terminal)
        val reader: LineReader = LineReaderBuilder.builder()
            .appName("LibreBlock")
            .terminal(terminal)
            .completer(NodeCompleter)
            .build()

        this::session.observe(this) { register() }

        LibreBlockBoot.LATCH.await()

        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "§aA headless input system is available, §epress tab§a or type §ehelp§a to see all available commands!" }
        reader.pollLines()
    }

    /** Restores the terminal even if the crash was on another thread. A stuck terminal must not keep the report window from opening. */
    internal fun closeForCrash() {
        val terminal = activeTerminal.getAndSet(null) ?: return
        val closing = Thread({ catchAll(terminal::close) }, "Close crash terminal").apply { isDaemon = true; start() }
        closing.join(CLOSE_MS)
    }

    private fun LineReader.pollLines() {
        while (!CrashReportState.crashed) {
            val line: String
            try {
                line = readLine().trimWhitespaces().replace("\n", "").replace("\r", "")
                terminal.flush()
            } catch (exception: EndOfFileException) {
                eol(exception); break
            } catch (exception: LastErrorException) {
                eol(exception); break
            } catch (exception: IOException) {
                eol(exception); break
            } catch (exception: IOError) { // of the reader, as when a shell has the terminal and this process is in its background: each try fails
                eol(exception); break
            } catch (exception: UserInterruptException) {
                if (!CrashReportState.crashed) ShutdownManager.shutdown(reason = AbstractShutdownReason.DEFAULT)
                break
            } catch (exception: Throwable) {
                if (closed(exception)) break
                exception.printStackTrace()
                continue
            }
            if (line.isBlank()) continue
            if (CrashReportState.crashed) break

            execute(line)
        }
    }

    /**
     * Whether [exception] is that of a closed terminal, for which JLine has no type. It closes the terminal while the process is [ending]: then the
     * memory of a call may be gone in the middle of that.
     */
    internal fun closed(exception: Throwable, ending: Boolean = ShutdownManager.shuttingDown || CrashReportState.crashed): Boolean {
        return exception is IllegalStateException && (ending || exception.message == "Terminal has been closed")
    }

    private fun eol(exception: Throwable) {
        if (CrashReportState.crashed) return
        Log.log(LogMessageType.GENERAL, LogLevels.VERBOSE) { exception }
        Log.log(LogMessageType.GENERAL, if (exception is EndOfFileException) LogLevels.VERBOSE else LogLevels.WARN) { "End of file error in cli thread. Disabling cli." }
    }

    fun execute(line: String) {
        try {
            commands.execute(line, session)
        } catch (error: ReaderError) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { error.message }
        } catch (error: CommandException) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { error.message }
        } catch (error: Throwable) {
            error.printStackTrace()
        }
    }

    object NodeCompleter : Completer {

        override fun complete(reader: LineReader, line: ParsedLine, candidates: MutableList<Candidate>) {
            val line = line.line()
            val suggestions = commands.getSuggestions(line)
            for (suggestion in suggestions) {
                candidates += Candidate(suggestion.text) // TODO: add offset, ...
            }
        }
    }
}
