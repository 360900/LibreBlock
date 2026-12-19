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

import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Stands in for the server process: binds the port from server.properties or the arguments, logs readiness like the server and stops on "stop"; with `--management` it also serves the management API.
 * `--upgrade=ok` or `--upgrade=fail` upgrades the world first, `--datapack-failure` ends the start like data packs that failed to load.
 * `--hold` keeps accepted connections open, reading what the client sends, instead of closing them at once.
 */
object FakeServer {
    @Volatile
    private var started = false
    const val GUEST = "00000000-0000-0000-0000-000000000002"
    const val OPERATOR = "00000000-0000-0000-0000-000000000003"

    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.toSet()
        val port = option(options, "--port")?.toInt() ?: properties()["server-port"]!!.toInt()
        val crashAfter = option(options, "--crash-after")
        val exitAfter = option(options, "--exit-after")

        println("[00:00:00] [main/INFO]: Loading the fake server")
        if ("--crash" in options) {
            println("Exception in thread \"main\" java.lang.RuntimeException: fake crash")
            exitProcess(1)
        }

        if ("--level" in options) {
            Files.createDirectories(Path.of("world"))
            Files.writeString(Path.of("world/level.dat"), "fake level")
        }

        val management = options.firstOrNull { it == "--management" || it.startsWith("--management=") }?.let { management(it == "--management=reject", "--slow-save" in options, options) }

        option(options, "--upgrade")?.let { upgrade(management, it == "fail") }
        if ("--datapack-failure" in options) {
            println("[00:00:01] [ServerMain/WARN]: Failed to load datapacks, can't proceed with server load. You can either fix your datapacks or reset to vanilla with --safeMode")
            exitProcess(1)
        }

        val socket = try {
            ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
        } catch (error: IOException) {
            println("[00:00:01] [Server thread/WARN]: The exception was: java.net.BindException: Address already in use")
            exitProcess(1)
        }
        val hold = "--hold" in options
        thread(isDaemon = true) {
            while (true) {
                val connection = socket.accept()
                if (!hold) {
                    connection.close()
                    continue
                }
                thread(isDaemon = true) { connection.use { it.getInputStream().readAllBytes() } }
            }
        }

        if ("--silent" !in options) {
            println("[00:00:01] [Server thread/INFO]: Done (0.100s)! For help, type \"help\"")
            started = true
            management?.push("""{"jsonrpc":"2.0","method":"minecraft:notification/server/started"}""")
        }

        crashAfter?.let {
            thread(isDaemon = true) {
                Thread.sleep(it.toLong())
                println("[00:00:02] [Server thread/FATAL]: fake crash")
                exitProcess(1)
            }
        }
        exitAfter?.let {
            thread(isDaemon = true) {
                Thread.sleep(it.toLong())
                println("[00:00:02] [Server thread/INFO]: Fake server exiting")
                exitProcess(0)
            }
        }

        while (true) {
            val line = readlnOrNull() ?: break
            if (line.trim() != "stop") {
                println("Console: $line")
                continue
            }
            if ("--ignore-stop" in options) {
                println("Ignoring stop")
                continue
            }
            println("[00:00:03] [Server thread/INFO]: Stopping the server")
            exitProcess(0)
        }
        Thread.sleep(Long.MAX_VALUE)
    }

    private fun upgrade(management: FakeManagement?, fail: Boolean) {
        management?.awaitClient()
        fun notify(name: String, param: String? = null) = management?.push("{\"jsonrpc\":\"2.0\",\"method\":\"minecraft:notification/world/$name\"${param?.let { ",\"params\":[$it]" } ?: ""}}")
        println("[00:00:01] [ServerMain/INFO]: Starting upgrade for world \"world\"")
        notify("upgrade_started")
        notify("upgrade_progress", "0.25")
        if (fail) {
            notify("upgrade_failed", "\"Failed to fix files\"")
            Thread.sleep(200)
            exitProcess(1)
        }
        notify("upgrade_finished")
        println("[00:00:01] [ServerMain/INFO]: Upgrade done for world \"world\"")
    }

    private fun management(reject: Boolean, slowSave: Boolean, options: Set<String>): FakeManagement {
        val properties = properties()
        val port = properties["management-server-port"]!!.toInt()
        println("[00:00:01] [main/INFO]: Starting json RPC server on 127.0.0.1:$port")
        val guestLevel = when (val value = option(options, "--guest-level")) {
            null -> """"permissionLevel":2,"""
            "none" -> ""
            else -> """"permissionLevel":$value,"""
        }
        val guestOperator = """{"player":{"id":"$GUEST","name":"Guest"},$guestLevel"bypassesPlayerLimit":false}"""
        val operatorLevel = option(options, "--operator-level") ?: "4"
        val existingOperator = """{"player":{"id":"$OPERATOR","name":"Operator"},"permissionLevel":$operatorLevel,"bypassesPlayerLimit":false}"""
        val operators = buildList {
            if ("--existing-operator" in options) add(existingOperator)
            if ("--guest-access" in options) add(guestOperator)
        }.joinToString(",", "[", "]")
        val players = buildList {
            add("""{"id":"${ResolvableProfile.offline("Player")}","name":"Player"}""")
            add("""{"id":"$GUEST","name":"Guest"}""")
            if ("--existing-operator" in options) add("""{"id":"$OPERATOR","name":"Operator"}""")
        }.joinToString(",", "[", "]")
        val management = FakeManagement(port, if (reject) "other" else properties["management-server-secret"]!!) { method, id, output ->
            fun answer(result: String) = FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"result":$result}""")
            when (method) {
                "minecraft:server/status" -> answer("""{"started":$started,"version":{"name":"26.4","protocol":778}}""")
                "minecraft:serversettings/difficulty/set" -> answer("\"hard\"")
                "minecraft:serversettings/force_game_mode" -> answer(if ("--forced" in options) "true" else "false")
                "minecraft:serversettings/force_game_mode/set" -> answer(if ("--forced" in options) "true" else "false")
                "minecraft:serversettings/operator_user_permission_level" -> answer("4")
                "minecraft:serversettings/view_distance/set" -> answer("12")
                "minecraft:operators" -> answer(operators)
                "minecraft:operators/add" -> answer(operators)
                "minecraft:operators/remove" -> answer("[]")
                "minecraft:players" -> answer(players)
                "minecraft:players/kick" -> answer("""[{"id":"$GUEST","name":"Guest"}]""")
                "minecraft:gamerules" -> answer("""[{"key":"minecraft:keep_inventory","type":"boolean","value":true}]""")
                "minecraft:gamerules/update" -> if ("--rule-error" in options) FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"error":{"code":-32603,"message":"Internal error"}}""") else answer("""{"key":"minecraft:keep_inventory","type":"boolean","value":true}""")
                "minecraft:server/save" -> {
                    answer("true")
                    if ("--join-on-save" in options) FakeManagement.send(output, """{"jsonrpc":"2.0","method":"minecraft:notification/players/joined","params":[{"id":"$GUEST","name":"Guest"}]}""")
                    if (slowSave) {
                        FakeManagement.send(output, """{"jsonrpc":"2.0","method":"minecraft:notification/server/saving"}""")
                        thread(isDaemon = true) {
                            Thread.sleep(1000)
                            FakeManagement.send(output, """{"jsonrpc":"2.0","method":"minecraft:notification/server/saved"}""")
                        }
                    }
                }
                "minecraft:server/stop" -> {
                    answer("true")
                    for (event in listOf("stopping", "saving", "saved")) FakeManagement.send(output, """{"jsonrpc":"2.0","method":"minecraft:notification/server/$event"}""")
                    println("[00:00:03] [Server thread/INFO]: Stopping the server")
                    exitProcess(0)
                }

                else -> FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"error":{"code":-32601,"message":"Method not found"}}""")
            }
        }
        println("[00:00:01] [main/INFO]: Json-RPC Management connection listening on 127.0.0.1:$port")
        return management
    }

    private fun properties(): Map<String, String> {
        val properties = java.util.Properties()
        Files.newBufferedReader(Path.of("server.properties")).use { properties.load(it) }
        return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
    }

    private fun option(options: Set<String>, name: String): String? {
        return options.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
    }
}
