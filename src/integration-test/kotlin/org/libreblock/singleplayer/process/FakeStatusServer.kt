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

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInput
import java.io.DataInputStream
import java.io.DataOutput
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import kotlin.concurrent.thread
import kotlin.system.exitProcess

object FakeStatusServer {
    @JvmStatic
    fun main(args: Array<String>) {
        val port = args[0].toInt()
        val protocol = args[1].toInt()
        val motd = args[2]
        val options = args.drop(3).toSet()
        val echo = "--echo" in options
        val unsupportedAbove = option(options, "--unsupported-above")
        val crashAfter = option(options, "--crash-after")
        val exitAfter = option(options, "--exit-after")
        val silent = "--silent" in options

        if ("--crash" in options) {
            println("panicked at fake")
            exitProcess(1)
        }

        if ("--level" in options) {
            Files.createDirectories(Path.of("world"))
            Files.writeString(Path.of("world/level.dat"), "fake level")
        }

        val socket = try {
            ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
        } catch (error: IOException) {
            System.err.println("Address already in use: ${error.message}")
            exitProcess(1)
        }

        println("Started server; listening on 127.0.0.1:$port")

        thread(isDaemon = true) {
            while (true) {
                val client = socket.accept()
                thread(isDaemon = true) { answer(client, protocol, motd, echo, unsupportedAbove, silent) }
            }
        }

        if (crashAfter != null) {
            thread(isDaemon = true) {
                Thread.sleep(crashAfter.toLong())
                println("panicked at fake")
                exitProcess(1)
            }
        }

        if (exitAfter != null) {
            thread(isDaemon = true) {
                Thread.sleep(exitAfter.toLong())
                println("Fake server exiting")
                exitProcess(0)
            }
        }

        while (true) {
            val line = readlnOrNull() ?: break
            when (line.trim()) {
                "stop" -> {
                    if ("--ignore-stop" in options) {
                        println("Ignoring stop")
                    } else {
                        println("Stopping server")
                        exitProcess(0)
                    }
                }

                "crash" -> {
                    println("panicked at fake")
                    exitProcess(1)
                }
            }
        }
        Thread.sleep(Long.MAX_VALUE)
    }

    private fun option(options: Set<String>, name: String): String? {
        return options.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
    }

    private fun answer(
        client: Socket,
        protocol: Int,
        motd: String,
        echo: Boolean,
        unsupportedAbove: String?,
        silent: Boolean,
    ) {
        client.use {
            val input = DataInputStream(client.getInputStream())
            val output = DataOutputStream(client.getOutputStream())
            val handshake = readFrame(input) ?: return
            val packet = DataInputStream(ByteArrayInputStream(handshake))
            if (readVarInt(packet) != 0) return
            val requested = readVarInt(packet)
            readString(packet)
            packet.readUnsignedShort()
            if (readVarInt(packet) != 1) return

            val request = readFrame(input) ?: return
            if (readVarInt(DataInputStream(ByteArrayInputStream(request))) != 0) return
            if (silent) return

            val unsupported = unsupportedAbove != null && requested > unsupportedAbove.toInt()
            val version = when {
                unsupported -> -1
                echo -> requested
                else -> protocol
            }
            val description = if (unsupported) "Your client version is not supported by ViaProxy!" else motd
            val json = """{"version":{"name":"fake","protocol":$version},"description":${quote(description)},"players":{"max":1,"online":0}}"""
            val payload = ByteArrayOutputStream()
            DataOutputStream(payload).use {
                writeVarInt(it, 0)
                writeString(it, json)
            }
            writeFrame(output, payload.toByteArray())
            output.flush()
        }
    }

    private fun readFrame(input: DataInput): ByteArray? {
        return try {
            val length = readVarInt(input)
            require(length in 1..MAX_PACKET) { "Invalid frame length $length" }
            ByteArray(length).also(input::readFully)
        } catch (_: IOException) {
            null
        }
    }

    private fun writeFrame(output: DataOutput, payload: ByteArray) {
        writeVarInt(output, payload.size)
        output.write(payload)
    }

    private fun readString(input: DataInput): String {
        val length = readVarInt(input)
        require(length in 0..MAX_PACKET) { "Invalid string length $length" }
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return String(bytes, UTF_8)
    }

    private fun writeString(output: DataOutput, value: String) {
        val bytes = value.toByteArray(UTF_8)
        writeVarInt(output, bytes.size)
        output.write(bytes)
    }

    private fun readVarInt(input: DataInput): Int {
        var value = 0
        var shift = 0
        while (true) {
            val byte = input.readUnsignedByte()
            value = value or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return value
            shift += 7
            if (shift >= 35) throw EOFException("VarInt is too big")
        }
    }

    private fun writeVarInt(output: DataOutput, value: Int) {
        var current = value
        do {
            var byte = current and 0x7F
            current = current ushr 7
            if (current != 0) byte = byte or 0x80
            output.write(byte)
        } while (current != 0)
    }

    private fun quote(value: String): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(char)
            }
        }
        append('"')
    }

    private const val MAX_PACKET = 2 * 1024 * 1024
}
