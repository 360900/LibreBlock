/*
 * LibreBlock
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

package org.libreblock

import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeWorker
import de.bixilon.kutil.environment.Environment
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.file.PathUtil.toPath
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.IntegratedAssets
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.gui.rendering.system.base.RenderSystemFactory
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.window.WindowFactory
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.main.BootTasks
import org.libreblock.main.LibreBlockBoot
import org.libreblock.terminal.RunConfiguration
import org.libreblock.test.LogCapture
import org.libreblock.test.OfflineNetwork
import org.libreblock.test.TestWorker
import org.libreblock.util.KUtil
import org.libreblock.util.collections.MemoryOptions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.logging.LogOptions
import org.testng.annotations.BeforeSuite
import java.nio.file.Path


internal object LibreBlockSIT {
    private var loaded = false

    private fun setupEnv() {
        LogCapture.install()
        OfflineNetwork.install()
        LogOptions.async = false
        LogOptions.verbose = true
        RunConfiguration.APPLICATION_NAME = "LibreBlock Integration Test"

        if (Environment.isInCI()) {
            RunConfiguration::home.forceSet(Path.of("./it"))
        }
        TestWorker.separate()
        ProfileOptions.path = TestWorker.own(System.getProperty("java.io.tmpdir").toPath() / "libreblock") / "conf"
        ProfileOptions.hotReloading = false

        WindowFactory.factory = DummyWindow
        RenderSystemFactory.factory = DummyRenderSystem

        MemoryOptions.native = false // prevent excessive memory usage in tests
    }

    private fun boot() {
        val builder = TaskTreeBuilder()
        LibreBlockBoot.register(builder)
        builder -= BootTasks.PROFILES
        builder -= BootTasks.MODS
        builder -= BootTasks.CLI

        TreeWorker(builder.build()).work(LibreBlockBoot.LATCH)

        LibreBlockBoot.LATCH.dec()
        LibreBlockBoot.LATCH.await()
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
