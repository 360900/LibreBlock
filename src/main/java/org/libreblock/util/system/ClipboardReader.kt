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

package org.libreblock.util.system

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/** Reads the clipboard on a thread of its own: the program that holds it may answer late or never, which gives no text after [timeout] ms. A text is kept for [keep] ms. */
class ClipboardReader(private val timeout: Long = 2000L, private val keep: Long = 1000L, private val read: () -> String?) {
    @Volatile
    private var fetched: CompletableFuture<String?>? = null

    @Volatile
    private var used = 0L

    fun fetch(): Future<*> = start()

    private fun start(): CompletableFuture<String?> {
        val future = CompletableFuture<String?>()
        used = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout)
        fetched = future
        future.completeOnTimeout(null, timeout, TimeUnit.MILLISECONDS)
        try {
            Thread({ future.complete(text()) }, "Clipboard").apply { isDaemon = true }.start()
        } catch (error: Throwable) {
            failed(error)
            future.complete(null)
        }
        return future
    }

    private fun text(): String? = try {
        read()
    } catch (error: Throwable) {
        failed(error)
        null
    }

    private fun failed(error: Throwable) = Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read the clipboard: $error" }

    /** The fetched text, which also serves the repeats of a held key; reads now when none was fetched. */
    fun get(): String? {
        val current = fetched?.takeIf { !it.isDone || System.nanoTime() - used < TimeUnit.MILLISECONDS.toNanos(keep) } ?: start()
        return current.join().also { used = System.nanoTime() }
    }

    /** Another text is in the clipboard. */
    fun forget() {
        fetched = null
    }
}
