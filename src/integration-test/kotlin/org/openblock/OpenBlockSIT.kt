/*
 * OpenBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock

import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeWorker
import de.bixilon.kutil.environment.Environment
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.file.PathUtil.toPath
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.openblock.assets.IntegratedAssets
import org.openblock.config.profile.ProfileOptions
import org.openblock.gui.rendering.system.base.RenderSystemFactory
import org.openblock.gui.rendering.system.dummy.DummyRenderSystem
import org.openblock.gui.rendering.system.window.WindowFactory
import org.openblock.gui.rendering.system.window.dummy.DummyWindow
import org.openblock.main.BootTasks
import org.openblock.main.OpenBlockBoot
import org.openblock.terminal.RunConfiguration
import org.openblock.util.KUtil
import org.openblock.util.collections.MemoryOptions
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType
import org.openblock.util.logging.LogOptions
import org.testng.annotations.BeforeSuite
import java.nio.file.Path


internal object OpenBlockSIT {
    private var loaded = false

    private fun setupEnv() {
        LogOptions.async = false
        LogOptions.verbose = true
        RunConfiguration.APPLICATION_NAME = "OpenBlock Integration Test"

        if (Environment.isInCI()) {
            RunConfiguration::home.forceSet(Path.of("./it"))
        }
        ProfileOptions.path = System.getProperty("java.io.tmpdir").toPath() / "openblock" / "conf"
        ProfileOptions.hotReloading = false

        WindowFactory.factory = DummyWindow
        RenderSystemFactory.factory = DummyRenderSystem

        MemoryOptions.native = false // prevent excessive memory usage in tests
    }

    private fun boot() {
        val builder = TaskTreeBuilder()
        OpenBlockBoot.register(builder)
        builder -= BootTasks.PROFILES
        builder -= BootTasks.LAN_SERVERS
        builder -= BootTasks.MODS
        builder -= BootTasks.CLI

        TreeWorker(builder.build()).work(OpenBlockBoot.LATCH)

        OpenBlockBoot.LATCH.dec()
        OpenBlockBoot.LATCH.await()
    }


    @BeforeSuite
    fun setup() {
        if (loaded) return
        setupEnv()
        Log.init()

        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "This is java version ${System.getProperty("java.version")}" }
        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "Setting up integration tests...." }

        IntegratedAssets.DEFAULT.load()
        KUtil.init()

        boot()



        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "Integration tests setup successfully!" }
        loaded = true
    }
}
