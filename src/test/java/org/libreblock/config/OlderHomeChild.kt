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

import org.libreblock.assets.util.AssetsOptions
import org.libreblock.client.profile.ProfileService
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.SharedHomeChild.awaitEnd
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.storage.ProfileIOManager
import org.libreblock.terminal.RunConfiguration
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.system.exitProcess

/** The start and the end of a client in a process of its own, as far as they touch the settings. */
object OlderHomeChild {
    /** The process dies once the profiles are saved, and the options are not. */
    const val PROFILES_ONLY = "profiles-only"

    /** The process dies once the options are saved, and the profiles are not. */
    const val OPTIONS_ONLY = "options-only"

    /** Waits for the file [SharedHomeChild.START] between the load and the boot. */
    const val WAIT = "wait"

    /** Followed by a kind and a name: selects that profile. */
    const val SELECT = "select"

    /** Followed by a field of view: sets it at the end. */
    const val FOV = "fov"

    @JvmStatic
    fun main(args: Array<String>) {
        val home = Path.of(args[0])
        val mode = args.getOrNull(2)
        RunConfiguration.home = home
        ProfileOptions.path = home / "profiles"
        ProfileOptions.hotReloading = false
        AssetsOptions.path = home / "assets"
        PackService.folder = home / "resourcepacks"
        GameOptionsManager.enabled = true
        SaveQueue.instance.start()

        ProfileManagers.load(null) {}
        println("ready")
        if (mode == PROFILES_ONLY) {
            ProfileIOManager.flush()
            SaveQueue.instance.flush()
            Runtime.getRuntime().halt(0)
        }
        if (mode == WAIT) while (Files.notExists(home / SharedHomeChild.START)) Thread.sleep(1)
        val profiles = SelectedProfiles()
        GameOptionsManager.boot(profiles)
        if (mode == OPTIONS_ONLY) {
            SaveQueue.instance.flush()
            Runtime.getRuntime().halt(0)
        }
        GameOptionsManager.afterWindow()
        GameOptionsManager.finishStartup()
        when (mode) {
            SELECT -> {
                val manager = ProfileManagers.first { it.identifier.path == args[3] }
                ProfileService.select(manager, manager[args[4]]!!)
            }
            FOV -> {
                GameOptionsManager.options.fov.set(args[3].toInt())
                GameOptionsManager.save()
            }
        }
        SaveQueue.instance.flush() // what it wrote may change the profiles
        ProfileIOManager.flush()
        SaveQueue.instance.stop()
        exitProcess(0)
    }

    fun start(home: Path, name: String, vararg mode: String): Process {
        val java = ProcessHandle.current().info().command().orElse("java")
        val command = listOf(java, "-Xmx1200M", "-XX:+UseG1GC", "-XX:TieredStopAtLevel=1", "-cp", System.getProperty("java.class.path"), OlderHomeChild::class.java.name, home.toString(), name, *mode)
        return ProcessBuilder(command).redirectErrorStream(true).redirectOutput((home / "$name.log").toFile()).start()
    }

    fun run(home: Path, name: String, vararg mode: String): Int = start(home, name, *mode).awaitEnd()
}
