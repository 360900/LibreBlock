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

import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo

/** The ways out that a process has when the one of the JVM hangs: it stops every Java thread, then runs the exit handlers of the native libraries. */
internal object ProcessEnd {
    private var alarm: Function? = null
    private var exit: Function? = null

    /** Looks the functions up while there is memory; needs JNA. */
    fun prepare() {
        if (PlatformInfo.OS == OSTypes.WINDOWS || NativeLibraries.jnaFailure != null) return
        catchAll {
            val library = NativeLibrary.getInstance("c")
            alarm = library.getFunction("alarm")
            exit = library.getFunction("_exit")
        }
    }

    /** The system ends the process in [milliseconds], whatever it does then. */
    fun limit(milliseconds: Long) {
        catchAll { alarm?.invokeInt(arrayOf((milliseconds / 1000L).toInt())) }
    }

    /** Ends the process without the exit handlers of the native libraries; returns where that is not possible. */
    fun leave(code: Int) {
        catchAll { exit?.invokeVoid(arrayOf(code)) }
    }
}
