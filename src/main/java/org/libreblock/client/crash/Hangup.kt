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

package org.libreblock.client.crash

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import sun.misc.Signal
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT

/**
 * What this process does when its terminal goes: with the first program of a terminal the system hangs up all others there. Needs only Java, as the
 * library for native calls may be what failed. Never throws.
 */
internal object Hangup {
    private const val SIGNAL = 1
    private const val NONE = 0
    private val DEFAULT = MemorySegment.NULL
    private val linker by lazy { Linker.nativeLinker() }
    private val signal by lazy { linker.downcallHandle(find("signal"), FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS)) }

    private fun find(name: String) = linker.defaultLookup().find(name).orElseThrow { UnsatisfiedLinkError(name) }

    /** Loads what [ignore] needs while there is memory. */
    fun prepare() = attempt { set(NONE, DEFAULT) } // there is no such signal

    /** This process stays, and so do those it starts from now on. */
    fun ignore() = attempt { set(SIGNAL, MemorySegment.ofAddress(1L)) }

    /** This process stays, but those it starts end, as every program does. */
    fun survive() = attempt {
        Signal.handle(Signal("HUP")) {}
        // Java leaves a signal ignored that was so at its start, so its handler comes from another one: at no moment does a hangup end the process
        val spare = Signal("WINCH")
        Signal.handle(spare) {}
        set(SIGNAL, set(spare.number, DEFAULT))
    }

    /** Returns the handler before. */
    private fun set(number: Int, handler: MemorySegment) = signal.invokeWithArguments(number, handler) as MemorySegment

    private fun attempt(action: () -> Unit) {
        if (PlatformInfo.OS != OSTypes.WINDOWS) catchAll(action)
    }
}
