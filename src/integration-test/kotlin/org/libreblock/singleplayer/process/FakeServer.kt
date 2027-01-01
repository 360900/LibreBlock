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
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldSummary
import org.libreblock.singleplayer.server.LaunchFiles
import org.libreblock.singleplayer.server.OperatorEntry
import org.libreblock.singleplayer.server.OperatorFile
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.util.json.Jackson
import java.io.IOException
import java.io.OutputStream
import java.io.PrintStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Stands in for the server process: binds the port from server.properties or the arguments, logs readiness like the server and stops on "stop"; with `--management` it also serves the management API.
 * `--upgrade=ok` or `--upgrade=fail` upgrades the world first, `--datapack-failure` ends the start like data packs that failed to load.
 * `--hang` runs out of memory before it opens the world and never ends. `--rules-unsaved` never saves the game rules, `--rules-plain` uncompressed; `--rules-mute` never answers a change of one.
 * `--hold` keeps accepted connections open, reading what the client sends, instead of closing them at once.
 * `--mute` prints nothing at all, `--silent` only leaves out the readiness; neither ever gets ready. `--ignore-stop` goes on after "stop".
 * `--session` opens the world before anything else: it holds `world/session.lock` like the server; `--linger` closes it on "stop" and goes on.
 * `--rewrite` writes `server.properties` anew without its comments, like the server; `--cut-off` leaves that and the mods' files half written.
 * `--initialize` marks level data written before the start as set up, before any `--crash`, and sets its difficulty to peaceful, like a server that changed the world.
 * `--stop-failure` logs a chunk save failure before exiting on stop, like a failed final save.
 * `--session-lock` takes the world's `session.lock` once the management API listens and ends without a notification when another process holds it.
 * `--ban-failure` ends the start like an unreadable ban file: the shutdown notifications, never `server/started`.
 * The management API keeps operators (from `ops.json`, written back after each change), forced game mode (from `server.properties`)
 * and the default game mode; `--operators=stall|malformed`, `--default-level=N|error` and
 * `--game-mode=error` make those calls misbehave. `Native:` lines log the players the server itself puts in a game mode.
 * `--signals=PORT` reports every management request to a test, which can hold the methods `--gate=METHOD,...` lists ([RpcSignals]).
 * Gating [SAVING] holds the final save after the stop request has been acknowledged.
 */
object FakeServer {
    @Volatile
    private var started = false
    @Volatile
    private var upgrading = false
    private var session: FileChannel? = null
    const val UPGRADED = "upgraded"
    const val GUEST = "00000000-0000-0000-0000-000000000002"
    const val OPERATOR = "00000000-0000-0000-0000-000000000003"

    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.toSet()
        val port = option(options, "--port")?.toInt() ?: properties()["server-port"]!!.toInt()
        val crashAfter = option(options, "--crash-after")
        val exitAfter = option(options, "--exit-after")

        if ("--rewrite" in options) {
            val properties = java.util.Properties().apply { putAll(properties()) }
            Files.newBufferedWriter(Path.of(ServerFiles.PROPERTIES)).use { properties.store(it, null) }
        }
        this.options = options
        if ("--cut-off" in options) cutOff()
        if ("--hang" in options) {
            println("java.lang.OutOfMemoryError: Java heap space")
            Thread.sleep(Long.MAX_VALUE)
        }
        if ("--session" in options) openSession()
        if ("--mute" in options) System.setOut(PrintStream(OutputStream.nullOutputStream()))
        println("[00:00:00] [main/INFO]: Loading the fake server")
        if ("--initialize" in options) initialize()
        if ("--crash" in options) {
            println("Exception in thread \"main\" java.lang.RuntimeException: fake crash")
            exitProcess(1)
        }

        if ("--level" in options) {
            Files.createDirectories(Path.of("world"))
            Files.writeString(Path.of("world/level.dat"), "fake level")
        }

        val management = options.firstOrNull { it == "--management" || it.startsWith("--management=") }?.let { management(it == "--management=reject", "--slow-save" in options, options) }

        if ("--session-lock" in options) {
            management?.awaitClient()
            val channel = FileChannel.open(Files.createDirectories(Path.of("world")).resolve(WorldFiles.SESSION_LOCK), CREATE, WRITE)
            if (channel.tryLock() == null) {
                println("[00:00:01] [main/ERROR]: The world is locked")
                exitProcess(1)
            }
            session = channel
        }
        if ("--ban-failure" in options) {
            management?.awaitClient()
            for (event in listOf("stopping", "saving", "saved")) management?.push("""{"jsonrpc":"2.0","method":"minecraft:notification/server/$event"}""")
            exitProcess(1)
        }

        option(options, "--upgrade")?.let { upgrade(management, it == "fail", it == "hold") }
        option(options, "--startup-delay")?.let {
            management?.awaitClient()
            Thread.sleep(it.toLong())
        }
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
            if (line.startsWith("emit ")) {
                println(line.removePrefix("emit "))
                continue
            }
            if (line.trim() != "stop") {
                println("Console: $line")
                consoleLine(line)
                continue
            }
            if ("--linger" in options) {
                session?.close()
                continue
            }
            if ("--ignore-stop" in options) {
                println("Ignoring stop")
                continue
            }
            if ("--stop-failure" in options) println("[00:00:03] [Server thread/ERROR]: Failed to save chunk 9,-4")
            println("[00:00:03] [Server thread/INFO]: Stopping the server")
            exitProcess(0)
        }
        Thread.sleep(Long.MAX_VALUE)
    }

    private val rules = ConcurrentHashMap<String, Any>()

    @Synchronized
    private fun saveRules() {
        if (rules.isEmpty() || "--rules-unsaved" in options) return
        val file = Path.of("world").resolve(WorldRecreation.GAME_RULES)
        Files.createDirectories(file.parent)
        val data = rules.mapValues { (_, value) -> if (value is Boolean) (if (value) 1 else 0).toByte() else value }
        val bytes = OutByteBuffer().apply { writeNBT(mapOf("DataVersion" to WorldSummary.DATA_VERSION, "data" to data), false, true) }.toArray()
        if ("--rules-plain" in options) Files.write(file, bytes) else GZIPOutputStream(Files.newOutputStream(file)).use { it.write(bytes) }
    }

    private fun cutOff() {
        Files.write(Path.of(ServerFiles.PROPERTIES), ByteArray(0))
        val config = Files.createDirectories(Path.of(LaunchFiles.CONFIG))
        Files.write(config.resolve("mod.properties"), ByteArray(0))
        Files.write(config.resolve("other.properties"), ByteArray(0))
        Files.write(Files.createDirectories(Path.of(LaunchFiles.MOD_CACHE)).resolve("mod.jar"), ByteArray(10))
    }

    /** The marker is written once the lock is held. */
    private fun openSession() {
        val channel = FileChannel.open(Files.createDirectories(Path.of("world")).resolve(WorldFiles.SESSION_LOCK), CREATE, WRITE)
        checkNotNull(channel.tryLock())
        channel.write(ByteBuffer.wrap("\u2603".encodeToByteArray()))
        session = channel
    }

    private fun initialize() {
        val save = Path.of("world")
        if (!Files.exists(save.resolve(WorldFiles.LEVEL))) return
        val data = LinkedHashMap<String, Any>()
        for ((key, value) in WorldFiles.read(save.resolve(WorldFiles.LEVEL))["Data"] as Map<*, *>) data[key.toString()] = value!!
        data["initialized"] = 1.toByte()
        data["difficulty_settings"] = (data["difficulty_settings"] as Map<*, *>) + ("difficulty" to "peaceful")
        check(WorldFiles.replace(save, mapOf("Data" to data)))
        println("[00:00:00] [main/INFO]: Initialized the world")
    }

    /** The server exists only after the upgrade: until then nothing reads the console and the API refuses every method. With [hold] it goes on once the file [UPGRADED] exists. */
    private fun upgrade(management: FakeManagement?, fail: Boolean, hold: Boolean) {
        upgrading = true
        management?.awaitClient()
        fun notify(name: String, param: String? = null) = management?.push("{\"jsonrpc\":\"2.0\",\"method\":\"minecraft:notification/world/$name\"${param?.let { ",\"params\":[$it]" } ?: ""}}")
        println("[00:00:01] [ServerMain/INFO]: Starting upgrade for world \"world\"")
        notify("upgrade_started")
        notify("upgrade_progress", "0.25")
        if (hold) {
            println("[00:00:01] [ServerMain/INFO]: Upgrading progress: 25%")
            while (!Files.exists(Path.of(UPGRADED))) Thread.sleep(10)
        }
        if (fail) {
            notify("upgrade_failed", "\"Failed to fix files\"")
            Thread.sleep(200)
            exitProcess(1)
        }
        notify("upgrade_finished")
        println("[00:00:01] [ServerMain/INFO]: Upgrade done for world \"world\"")
        upgrading = false
    }

    /** An operator entry as the fake keeps it; a null level is left out of answers, like a malformed reply. */
    private data class Op(val name: String, val level: Int?, val bypass: Boolean)

    private val lock = Any()
    private val operators = LinkedHashMap<String, Op>()
    private val names = LinkedHashMap<String, String>()
    @Volatile
    private var forced = false
    @Volatile
    private var gameMode = "survival"
    private var defaultLevel = 4
    private var options = emptySet<String>()

    /** `op` and `deop` change the state as the server would; every line is logged. */
    private fun consoleLine(line: String) {
        val words = line.trim().split(' ')
        synchronized(lock) {
            val id = words.getOrNull(1)?.let { name -> names.entries.find { it.value == name }?.key ?: operators.entries.find { it.value.name == name }?.key }
            when {
                words.size == 2 && words[0] == "op" && id != null -> {
                    operators[id] = Op(words[1], defaultLevel, operators[id]?.bypass ?: false)
                    saveOperators()
                }
                words.size == 3 && words[0] == "gamerule" -> rules[words[1]] = words[2].toBooleanStrictOrNull() ?: words[2].toInt()
                words[0] == "save-all" -> saveRules()
                words.size == 2 && words[0] == "deop" && id != null -> operators.remove(id).also { saveOperators() }
            }
        }
    }

    private fun saveOperators() {
        Files.writeString(Path.of(ServerFiles.OPERATORS), OperatorFile.write(operators.map { (id, op) -> OperatorEntry(UUID.fromString(id), op.name, op.level ?: 0, op.bypass) }))
    }

    private fun operatorsJson() = operators.entries.joinToString(",", "[", "]") { (id, op) ->
        val level = if (op.level == null) "" else "\"permissionLevel\":${op.level},"
        """{"player":{"id":"$id","name":"${op.name}"},$level"bypassesPlayerLimit":${op.bypass}}"""
    }

    private fun native() = names.values.forEach { println("Native: gamemode $gameMode $it") }

    private fun management(reject: Boolean, slowSave: Boolean, options: Set<String>): FakeManagement {
        val properties = properties()
        val port = properties["management-server-port"]!!.toInt()
        println("[00:00:01] [main/INFO]: Starting json RPC server on 127.0.0.1:$port")
        forced = properties["force-gamemode"].equals("true", true)
        gameMode = properties["gamemode"] ?: "survival"
        option(options, "--default-level")?.toIntOrNull()?.let { defaultLevel = it }
        names[ResolvableProfile.offline("Player").toString()] = "Player"
        names[GUEST] = "Guest"
        if ("--existing-operator" in options) names[OPERATOR] = "Operator"
        val saved = try { OperatorFile.read(Files.readString(Path.of(ServerFiles.OPERATORS))) } catch (_: IOException) { emptyList() }
        for (entry in saved) operators[entry.uuid.toString()] = Op(entry.name, entry.level, entry.bypassesPlayerLimit)
        val guestLevel = when (val value = option(options, "--guest-level")) {
            null -> 2
            "none" -> null
            else -> value.toInt()
        }
        if ("--existing-operator" in options) operators[OPERATOR] = Op("Operator", option(options, "--operator-level")?.toInt() ?: 4, false)
        if ("--guest-access" in options) operators[GUEST] = Op("Guest", guestLevel, "--guest-bypass" in options)
        saveOperators()
        val signals = option(options, "--signals")?.let { Signals(it.toInt()) }
        val gated = option(options, "--gate")?.split(',')?.toSet() ?: emptySet()
        val handle: (String, Long, String?, OutputStream) -> Unit = { method, id, params, output ->
            fun answer(result: String) = FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"result":$result}""")
            fun error(code: Int, message: String) = FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"error":{"code":$code,"message":"$message"}}""")
            val node = params?.let { Jackson.MAPPER.readTree(it) }
            synchronized(lock) {
                when (method) {
                    "minecraft:server/status" -> if ("--disconnect-before-ready" in options) FakeManagement.disconnect(output) else {
                        answer("""{"started":$started,"version":{"name":"26.4","protocol":778}}""")
                    }
                    "minecraft:serversettings/difficulty/set" -> answer("\"hard\"")
                    "minecraft:serversettings/game_mode" -> answer("\"$gameMode\"")
                    "minecraft:serversettings/game_mode/set" -> if (option(options, "--game-mode") == "error") error(-32603, "Internal error") else {
                        gameMode = node!!["mode"].asText()
                        if (forced) native()
                        answer("\"$gameMode\"")
                    }
                    "minecraft:serversettings/operator_user_permission_level" -> if (option(options, "--default-level") == "error") error(-32603, "Internal error") else answer(defaultLevel.toString())
                    "minecraft:serversettings/view_distance/set" -> answer("12")
                    "minecraft:operators" -> when (option(options, "--operators")) {
                        "stall" -> Unit
                        "malformed" -> answer("\"none\"")
                        else -> answer(operatorsJson())
                    }
                    "minecraft:operators/add" -> {
                        for (entry in node!!["add"]) {
                            val id = entry["player"]["id"].asText()
                            val existing = operators[id]
                            operators[id] = Op(entry["player"]["name"]?.asText() ?: names[id] ?: id, entry["permissionLevel"]?.intValue() ?: defaultLevel, entry["bypassesPlayerLimit"]?.booleanValue() ?: existing?.bypass ?: false)
                        }
                        saveOperators()
                        answer(operatorsJson())
                    }
                    "minecraft:operators/remove" -> {
                        for (entry in node!!["remove"]) operators.remove(entry["id"].asText())
                        saveOperators()
                        answer(operatorsJson())
                    }
                    "minecraft:players" -> answer(names.entries.joinToString(",", "[", "]") { (id, name) -> """{"id":"$id","name":"$name"}""" })
                    "minecraft:players/kick" -> answer("""[{"id":"$GUEST","name":"Guest"}]""")
                    "minecraft:gamerules" -> answer("""[{"key":"minecraft:keep_inventory","type":"boolean","value":true}]""")
                    "minecraft:gamerules/update" -> if ("--rule-error" in options) error(-32603, "Internal error") else if ("--rules-mute" !in options) {
                        val rule = node!!["gamerule"]
                        rules[rule["key"].asText()] = rule["value"].let { if (it.isBoolean) it.booleanValue() else it.intValue() }
                        answer("""{"key":"minecraft:keep_inventory","type":"boolean","value":true}""")
                    }
                    "minecraft:server/save" -> {
                        saveRules()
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
                    "minecraft:server/stop" -> if ("--refuse-early" in options && !started) error(-32600, "Invalid Request") else {
                        answer("true")
                        for (event in listOf("stopping", "saving", "saved")) {
                            val notification = "minecraft:notification/server/$event"
                            // The client may be gone; the server saves and ends all the same.
                            runCatching { FakeManagement.send(output, """{"jsonrpc":"2.0","method":"$notification"}""") }
                            if (notification == SAVING && SAVING in gated && signals != null) {
                                signals.request(SAVING)
                                signals.await(SAVING)
                            }
                            if (event != "stopping") option(options, "--stop-delay")?.let { Thread.sleep(it.toLong()) }
                        }
                        if ("--stop-failure" in options) println("[00:00:03] [Server thread/ERROR]: Failed to save chunk 9,-4")
                        println("[00:00:03] [Server thread/INFO]: Stopping the server")
                        exitProcess(0)
                    }

                    else -> error(-32601, "Method not found")
                }
            }
        }
        val management = FakeManagement(port, if (reject) "other" else properties["management-server-secret"]!!) { method, id, params, output ->
            signals?.request(method)
            if (upgrading) FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"error":{"code":-32600,"message":"Invalid Request"}}""") else if (signals != null && method in gated) {
                thread(isDaemon = true) {
                    signals.await(method)
                    handle(method, id, params, output)
                }
            } else {
                handle(method, id, params, output)
            }
        }
        println("[00:00:01] [main/INFO]: Json-RPC Management connection listening on 127.0.0.1:$port")
        return management
    }

    /**
     * `--signals=PORT`: names every management request to the test on that port, one line each, before answering it. A request
     * whose method `--gate` lists is answered only after the test sends `release METHOD`; the other requests go on meanwhile.
     */
    private class Signals(port: Int) {
        private val socket = Socket(InetAddress.getLoopbackAddress(), port)
        private val output = socket.getOutputStream()
        private val releases = ConcurrentHashMap<String, Semaphore>()

        init {
            thread(isDaemon = true) {
                socket.getInputStream().bufferedReader().forEachLine { if (it.startsWith(RELEASE)) permits(it.removePrefix(RELEASE)).release() }
            }
        }

        private fun permits(method: String) = releases.computeIfAbsent(method) { Semaphore(0) }

        fun request(method: String) = synchronized(output) {
            output.write("$method\n".encodeToByteArray())
            output.flush()
        }

        fun await(method: String) = permits(method).acquire()
    }

    const val RELEASE = "release "
    const val SAVING = "minecraft:notification/server/saving"

    private fun properties(): Map<String, String> {
        val properties = java.util.Properties()
        Files.newBufferedReader(Path.of("server.properties")).use { properties.load(it) }
        return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
    }

    private fun option(options: Set<String>, name: String): String? {
        return options.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
    }
}
