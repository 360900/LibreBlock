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

package org.libreblock.test

import java.io.PrintStream
import java.util.concurrent.CopyOnWriteArrayList

object LogCapture {
    private val WARNING = Regex("""^\[[^]]*] \[.*?] \[[A-Z_]+] \[WARN] (.*)$""")
    private val ANSI = Regex("\u001B\\[[0-9;]*m")
    private val captured = ThreadLocal<MutableList<String>>()

    @Volatile
    private var lines: MutableList<String>? = null

    /** Has to run before the log is loaded, which keeps the error stream it finds. */
    fun install() {
        val original = System.err
        System.setErr(object : PrintStream(original, true) {
            override fun println(line: String?) {
                lines?.add(line.toString())
                captured.get()?.let { warnings -> WARNING.find(line.toString().replace(ANSI, ""))?.let { warnings += it.groupValues[1] } }
                super.println(line)
            }
        })
        val output = System.out
        System.setOut(object : PrintStream(output, true) {
            override fun println(line: String?) {
                lines?.add(line.toString())
                super.println(line)
            }
        })
    }

    /** Every line any thread logs or writes to the error stream during [run]. */
    fun errors(run: () -> Unit): List<String> {
        val lines = CopyOnWriteArrayList<String>()
        this.lines = lines
        try {
            run()
        } finally {
            this.lines = null
        }
        return lines
    }

    /** The lines of warnings this thread logs during [run] that contain [part]. */
    fun warnings(part: String = "", run: () -> Unit): List<String> {
        val previous = captured.get()
        val warnings = ArrayList<String>()
        captured.set(warnings)
        try {
            run()
        } finally {
            if (previous == null) captured.remove() else captured.set(previous.apply { this += warnings })
        }
        return warnings.filter { part in it }
    }
}
