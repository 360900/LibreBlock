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
package org.libreblock.util.logging

import de.bixilon.kutil.ansi.ANSI.RESET
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.exception.StacklessException
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.time.TimeUtil.format1
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.config.StaticConfiguration
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.formatting.TextFormattable
import java.io.PrintStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

object Log {
    private const val AWAIT_MS = 5000L
    private val LIBREBLOCK_START_TIME = now()
    private val TIME_FORMAT = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS")
    private val QUEUE = LinkedBlockingQueue<QueuedMessage>()
    private val PENDING = AtomicInteger()
    private val SYSTEM_ERR_STREAM = System.err
    /** The process's standard output, before it is replaced by the log stream. */
    val SYSTEM_OUT_STREAM: PrintStream = System.out
    private var levels: Map<LogMessageType, LogLevels>? = null

    val FATAL_PRINT_STREAM: PrintStream = LogPrintStream(LogMessageType.OTHER, LogLevels.FATAL)
    val ERROR_PRINT_STREAM: PrintStream = LogPrintStream(LogMessageType.OTHER, LogLevels.WARN)
    val OUT_PRINT_STREAM: PrintStream = LogPrintStream(LogMessageType.OTHER, LogLevels.INFO)


    init {
        if (StaticConfiguration.REPLACE_SYSTEM_OUT_STREAMS) {
            System.setErr(ERROR_PRINT_STREAM)
            System.setOut(OUT_PRINT_STREAM)
        }
        Thread({
            while (true) {
                try {
                    val message = QUEUE.take()
                    try {
                        message.print()
                    } finally {
                        PENDING.decrementAndGet()
                    }
                } catch (_: Throwable) {
                }
            }
        }, "Log").start()
        ShutdownManager.addHook {
            catchAll { await() }
            if (PENDING.get() == 0) LogOptions.async = false // else nobody reads the output, and each message would wait for that
            catchAll { await() }
        }
    }

    private fun QueuedMessage.print() {
        try {
            val message = BaseComponent()
            val typeColor = this.type.colorMap[this.level] ?: this.type.defaultColor
            message += if (LogOptions.relative) {
                TextComponent("[${now() - LIBREBLOCK_START_TIME}] ")
            } else {
                TextComponent("[${TIME_FORMAT.format1(this.time)}] ")
            }
            message += TextComponent("[${this.thread.name}] ")
            message += TextComponent("[${this.type}] ").color(typeColor)
            message += TextComponent("[${this.level}] ").color(this.level.levelColors)
            this.prefix?.let { message += it }
            this.message.setFallbackColor(typeColor)

            val stream = if (this.level.error) SYSTEM_ERR_STREAM else SYSTEM_OUT_STREAM

            val color = LogOptions.color
            val prefix = if (color) message.ansi.removeSuffix(RESET) else message.message
            val lines = LogSecrets.hide(if (color) this.message.ansi else this.message.message)
            for (line in lines.lineSequence()) {
                stream.println(if (color) prefix + line + RESET else prefix + line)
            }
            stream.flush()

        } catch (exception: Throwable) {
            SYSTEM_ERR_STREAM.println("Can not send log message $this: $exception!")
        }
    }


    fun skipLogging(type: LogMessageType, level: LogLevels): Boolean {
        if (LogOptions.verbose) {
            return false
        }
        val setLevel = levels?.get(type) ?: LogLevels.INFO
        return setLevel.ordinal < level.ordinal
    }

    /** A copy of [text] with every sprite as its fallback text. */
    private fun readable(text: ChatComponent): ChatComponent {
        val pieces = TextVisit.styledPieces(text)
        if (pieces.none { it is ObjectComponent }) return text.copy()
        return BaseComponent(pieces.mapTo(ArrayList<ChatComponent>()) { if (it is ObjectComponent) TextComponent(it.plain, it.color, it.formatting.copy()) else it.copy() })
    }

    internal fun formatMessage(message: Any?, vararg formatting: Any) = when (message) {
        is ChatComponent -> readable(message)
        is TextFormattable -> ChatComponent.of(message.toText())
        is StacklessException -> TextComponent("StacklessException: " + message.message)
        is Throwable -> {
            val stringWriter = StringWriter()
            message.printStackTrace(PrintWriter(stringWriter))
            ChatComponent.of(stringWriter.toString().trimEnd(), ignoreJson = true)
        }

        is String -> when {
            message.isBlank() -> ChatComponent.EMPTY
            formatting.isNotEmpty() -> ChatComponent.of(message.format(*formatting), ignoreJson = true)
            else -> ChatComponent.of(message, ignoreJson = true)
        }

        else -> ChatComponent.of(message, ignoreJson = true)
    }

    @JvmStatic
    fun logInternal(type: LogMessageType, level: LogLevels, prefix: ChatComponent?, message: Any?, vararg formatting: Any) {
        val formatted = formatMessage(message, *formatting)
        if (formatted.length <= 0) return

        QueuedMessage(message = formatted, time = Clock.System.now(), type = type, level = level, thread = Thread.currentThread(), prefix = prefix).queue()
    }

    @JvmStatic
    fun log(type: LogMessageType, level: LogLevels, prefix: ChatComponent?, message: Any?, vararg formatting: Any) {
        if (skipLogging(type, level)) return
        logInternal(type, level, prefix, message, formatting)
    }

    @JvmStatic
    fun log(type: LogMessageType, level: LogLevels, prefix: ChatComponent?, message: Any?) {
        if (skipLogging(type, level)) return
        logInternal(type, level, prefix, message)
    }

    @JvmStatic
    fun log(type: LogMessageType, level: LogLevels, message: Any?) {
        if (skipLogging(type, level)) return
        logInternal(type, level, null, message)
    }

    inline fun log(type: LogMessageType, level: LogLevels, prefix: ChatComponent?, builder: () -> Any?, vararg formatting: Any) {
        if (skipLogging(type, level)) return
        logInternal(type, level, prefix, builder.invoke(), *formatting)
    }

    inline fun log(type: LogMessageType, level: LogLevels, prefix: ChatComponent?, builder: () -> Any?) {
        if (skipLogging(type, level)) return
        logInternal(type, level, prefix, builder.invoke())
    }

    inline fun log(type: LogMessageType, level: LogLevels, builder: () -> Any?) {
        if (skipLogging(type, level)) return
        logInternal(type, level, null, builder.invoke())
    }

    inline fun log(type: LogMessageType, builder: () -> Any?) {
        if (skipLogging(type, LogLevels.INFO)) return
        logInternal(type, LogLevels.INFO, null, builder.invoke())
    }


    private fun QueuedMessage.queue() {
        if (!LogOptions.async) {
            this.print()
            return
        }
        PENDING.incrementAndGet()
        QUEUE += this
    }

    /** Waits until the queue is printed, at most [AWAIT_MS], so a log thread that cannot print never holds up the shutdown. */
    fun await() {
        val end = System.nanoTime() + AWAIT_MS * 1_000_000
        while (PENDING.get() > 0 && System.nanoTime() < end) {
            sleep(1.milliseconds)
        }
    }

    fun init() = Unit

    fun observeProfile() {
        OtherProfileManager::selected.observe(this, true) { this.levels = it.log.levels }
    }
}
