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

package org.libreblock.singleplayer.process

import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE

object ProcessTestChild {
    @JvmStatic
    fun main(args: Array<String>) {
        println("ready")
        when (args.firstOrNull()) {
            "crash" -> {
                System.err.println("simulated crash")
                kotlin.system.exitProcess(7)
            }

            "hang" -> hang()
            "lock" -> FileChannel.open(Path.of(args[1]), WRITE).use { channel ->
                channel.lock().use {
                    println("locked")
                    echo()
                }
            }
            "tree" -> {
                spawnDescendant()
                echo()
            }

            else -> echo()
        }
    }

    private fun echo() {
        while (true) {
            val line = readlnOrNull() ?: return
            println("line:$line")
            if (line == "stop") {
                println("stopped")
                return
            }
        }
    }

    private fun hang() {
        while (true) Thread.sleep(1000)
    }

    private fun spawnDescendant() {
        val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val java = Path.of(System.getProperty("java.home"), "bin", if (windows) "java.exe" else "java").toString()
        val command = listOf(java, "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "hang")
        val process = ProcessBuilder(command).start()
        println("descendant:${process.pid()}")
    }
}
