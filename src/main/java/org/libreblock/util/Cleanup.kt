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

package org.libreblock.util

/** Cleanup steps that all run, also after one failed: [cause] (the error that made the cleanup necessary) or else the first failure is thrown by [finish], every later failure is suppressed in it. */
class Cleanup(private var cause: Throwable? = null) {

    fun step(action: () -> Unit) {
        try {
            action()
        } catch (error: Throwable) {
            val first = cause
            if (first == null) cause = error else if (first !== error) first.addSuppressed(error)
        }
    }

    fun finish() {
        cause?.let { throw it }
    }
}
