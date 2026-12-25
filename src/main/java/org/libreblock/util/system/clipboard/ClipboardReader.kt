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

package org.libreblock.util.system.clipboard

import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread

/** Asks the owner of the clipboard for its text. */
fun interface ClipboardReader {

    /** Called on the render thread and returns at once; the answer is null for an empty clipboard, one without text and an owner that does not answer. */
    fun request(): CompletableFuture<String?>

    companion object {
        /** How long an owner may take for its next answer. */
        const val TIMEOUT = 5000L

        /** Each request has its own thread: one owner that does not answer must not hold up the next one. */
        fun background(read: () -> String?): CompletableFuture<String?> {
            val future = CompletableFuture<String?>()
            thread(name = "Clipboard", isDaemon = true) {
                try {
                    future.complete(read())
                } catch (error: Throwable) {
                    future.completeExceptionally(error)
                }
            }
            return future
        }
    }
}
