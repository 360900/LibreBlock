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

package org.libreblock.config

import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.options.GameOptions
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.container.creative.SavedHotbars
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.system.exitProcess

/** A client in a process of its own that saves again and again into the home it shares with others. */
object SharedHomeChild {
    const val START = "start"
    const val HOLD = "hold"
    const val COUNT = "count"

    /** Saves in the background like the client, until the end or until it is killed. */
    const val QUEUED = "queued-"
    const val SHARED = "Shared"
    const val PAUSED = "paused"
    const val QUEUED_SAVES = 5
    // The client's logger wraps stdout; the parent needs unprefixed save progress.
    private val signals = System.out

    class Accounts : StorageProfileManager<AccountProfile>() {
        override val type get() = AccountProfile
        override val latestVersion get() = 2
    }

    fun options(home: Path) = GameOptions(home / "options.txt")

    /** Keeps the lock until the process is killed. */
    private fun hold(home: Path) = FolderLock.hold(home) {
        println("ready")
        Thread.sleep(Long.MAX_VALUE)
    }

    /** Counts in a file, which loses numbers when two do it at a time. */
    private fun count(home: Path, times: Int) {
        val file = home / COUNT
        println("ready")
        while (Files.notExists(home / START)) Thread.sleep(1)
        repeat(times) { FolderLock.hold(home) { file.writeText("${file.readText().toInt() + 1}") } }
    }

    fun hotbar(number: Int) = List(SavedHotbars.SLOTS) { if (it == 0) mapOf<String, Any>("id" to "minecraft:stone", "count" to number) else emptyMap() }

    /** Changes values only this client changes, named [name], and [SHARED] ones the other one changes too. Every line "saved" tells the number that is on the disk for sure. */
    private fun queued(home: Path, name: String, times: Int, pauseAfter: Int?) {
        val first = name == "a"
        ProfileOptions.path = home / "profiles"
        ProfileOptions.hotReloading = false
        val queue = SaveQueue.instance.start()
        val servers = ServerList(home).apply { load() }
        val accounts = Accounts().apply { load() }
        val options = options(home).apply { load() }
        val hotbars = SavedHotbars(home / "hotbar.nbt").apply { raw(0) }
        println("ready")
        while (Files.notExists(home / START)) Thread.sleep(1)
        var paused = false
        for (number in 1..times) {
            servers.add(ServerData("$name$number", "$name$number"), false)
            servers[SHARED]!!.let { if (first) it.acceptedCodeOfConduct = number else it.icon = byteArrayOf(number.toByte()) }
            servers.save()
            accounts.selected.entries["$name$number"] = OfflineAccount("$name$number", null)
            accounts.save(accounts.selected)
            (if (first) options.renderDistance else options.simulationDistance).set(5 + number % 5)
            (if (first) options.chatDelay else options.notificationDisplayTime).set(1.0 + number % 40 / 10.0)
            options.fov.set((if (first) 30 else 70) + number % 40)
            options.save()
            hotbars.set(if (first) 1 else 2, hotbar(number))
            hotbars.set(0, hotbar(number + if (first) 1000 else 2000))
            if (number % 20 == 0 && queue.flush()) {
                signals.println("saved $number")
                if (number == pauseAfter) {
                    // Keeps the worker busy after its save, with no lock, while the saves that follow wait in the queue.
                    val reached = CountDownLatch(1)
                    queue.save(home / "blocked", ByteArray(0), done = {
                        reached.countDown()
                        Thread.sleep(Long.MAX_VALUE)
                    }, write = {})
                    check(reached.await(30, TimeUnit.SECONDS)) { "the save queue did not stop" }
                    paused = true
                }
            }
            if (paused && pauseAfter != null && number == pauseAfter + QUEUED_SAVES) {
                signals.println(PAUSED)
                Thread.sleep(Long.MAX_VALUE)
            }
            Thread.sleep(1)
        }
        queue.stop()
        signals.println("saved $times")
        exitProcess(0)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val home = Path.of(args[0])
        val name = args[1]
        if (name == HOLD) return hold(home)
        if (name.startsWith(COUNT)) return count(home, args[2].toInt())
        if (name.startsWith(QUEUED)) return queued(home, name.removePrefix(QUEUED), args[2].toInt(), args.getOrNull(3)?.toInt())
        ProfileOptions.path = home / "profiles"
        ProfileOptions.hotReloading = false
        val servers = ServerList(home).apply { load() }
        val accounts = Accounts().apply { load() }
        val options = options(home).apply { load() }
        println("ready")
        while (Files.notExists(home / START)) Thread.sleep(1)
        for (number in 0 until args[2].toInt()) {
            servers.add(ServerData("$name$number", "$name$number"), false)
            servers.save()
            accounts.selected.entries["$name$number"] = OfflineAccount("$name$number", null)
            accounts.save(accounts.selected)
            (if (name == "a") options.gamma else options.glintSpeed).let { it.set(it.value + 0.01) }
            options.save()
        }
        exitProcess(0)
    }

    fun start(home: Path, name: String, count: Int, pauseAfter: Int? = null): Process {
        val java = ProcessHandle.current().info().command().orElse("java")
        val command = mutableListOf(java, "-Xmx256M", "-cp", System.getProperty("java.class.path"), SharedHomeChild::class.java.name, home.toString(), name, "$count")
        if (pauseAfter != null) command += pauseAfter.toString()
        return ProcessBuilder(command).redirectErrorStream(true).redirectOutput((home / "$name.log").toFile()).start()
    }

    fun awaitReady(home: Path, name: String, child: Process) {
        val log = home / "$name.log"
        await(child, "$name to be ready") { "ready" in log.readText() }
    }

    fun await(child: Process, description: String, seconds: Long = 30, ready: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (!ready()) {
            if (!child.isAlive) {
                check(ready()) { "Child ${child.pid()} exited (${child.exitValue()}) while waiting for $description" }
                return
            }
            check(System.nanoTime() < deadline) { "Timed out waiting for $description from child ${child.pid()}" }
            Thread.sleep(5)
        }
    }

    fun Process.awaitEnd(): Int {
        if (!waitFor(60, TimeUnit.SECONDS)) {
            stopChild()
            error("Child ${pid()} did not finish")
        }
        return exitValue()
    }

    fun Process.stopChild() {
        if (isAlive) check(destroyForcibly().waitFor(5, TimeUnit.SECONDS)) { "Child ${pid()} did not stop" }
    }
}
