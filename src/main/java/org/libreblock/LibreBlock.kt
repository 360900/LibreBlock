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

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool.async
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeTask
import de.bixilon.kutil.concurrent.worker.tree.TreeWorker
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.reflection.ReflectionUtil.forceInit
import de.bixilon.kutil.shutdown.AbstractShutdownReason
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.assets.IntegratedAssets
import org.libreblock.client.Client
import org.libreblock.config.StaticConfiguration
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.eros.Eros
import org.libreblock.gui.eros.ErosOptions
import org.libreblock.gui.eros.crash.CrashReportState
import org.libreblock.gui.eros.crash.ErosCrashReport.Companion.crash
import org.libreblock.gui.eros.dialog.StartingDialog
import org.libreblock.gui.eros.util.JavaFXInitializer
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.main.BootTasks
import org.libreblock.main.LibreBlockBoot
import org.libreblock.modding.event.events.FinishBootEvent
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.modding.loader.phase.DefaultModPhases
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.CommandLineArguments
import org.libreblock.updater.LibreBlockUpdater
import org.libreblock.util.KUtil
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.system.DesktopAPI
import org.libreblock.util.system.SystemUtil
import kotlin.system.exitProcess


object LibreBlock {
    val GROUP_ID = catchAll { LibreBlock::class.java.packageName } ?: "org.libreblock"
    const val APP_ID = "org.libreblock.LibreBlock" // desktop entry, flatpak, appstream


    private fun preBoot(args: Array<String>) {
        val assets = SimpleLatch(1)
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { IntegratedAssets.DEFAULT.load(); assets.dec() }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { Jackson.init(); LibreBlockPropertiesLoader.init() }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { KUtil.initBootClasses() }
        CommandLineArguments.parse(args)
        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "Starting LibreBlock..." }
        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "We are running on ${PlatformInfo.OS.name.lowercase()} with an ${PlatformInfo.ARCHITECTURE.name.lowercase()} cpu. Java version is ${Runtime.version()}!" }

        if (!LibreBlock::class.java.desiredAssertionStatus()) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Java assertions are disabled! This might lead to a performance improvement, but errors might not be detected!" }
        }

        val latch = SimpleLatch(1)
        assets.await()
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { LibreBlockPropertiesLoader.load(); latch.dec() }

        KUtil.init()

        latch.await()
        DefaultModPhases.PRE.load()
        DefaultModPhases.PRE.await()

        if (PlatformInfo.OS == OSTypes.MAC) {
            checkMacOS()
        }
    }

    private fun boot() {
        val builder = TaskTreeBuilder()

        LibreBlockBoot.register(builder)

        builder += TreeTask(identifier = BootTasks.LANGUAGE_FILES, dependencies = arrayOf(BootTasks.PROFILES), executor = this::loadLanguageFiles)

        if (!ErosOptions.disabled) {
            javafx(builder)
        }
        if (ErosOptions.disabled && !RenderingOptions.disabled) {
            // eros is disabled, but rendering not, force initialize the desktop, because eros won't
            DefaultThreadPool += { SystemUtil.api = DesktopAPI() }
        }

        try {
            TreeWorker(builder.build(), forcePool = true).work(LibreBlockBoot.LATCH)
        } catch (error: Throwable) {
            error.printStackTrace()
            error.crash()
        }

        LibreBlockBoot.LATCH.dec() // initial count
        LibreBlockBoot.LATCH.await()
    }

    private fun postBoot() {
        if (CrashReportState.crashed) return

        KUtil.initPlayClasses()
        GlobalEventMaster.fire(FinishBootEvent())
        DefaultThreadPool += { DefaultModPhases.POST.load(); Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) { "Mod loading completed!" } }
        checkForUpdates()

        if (ErosOptions.disabled) {
            if (titleScreen()) {
                Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "Eros is disabled, starting the in-game title screen!" }
            } else if (RenderingOptions.disabled) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Eros is disabled, no gui will show up! Use the cli to connect to servers!" }
            }
        }

        if (titleScreen()) {
            Client().start()
        } else {
            CommandLineArguments.connect.connect()
        }
    }

    private fun titleScreen() = ErosOptions.disabled && !RenderingOptions.disabled && !CommandLineArguments.connect.requested

    private fun javafx(taskWorker: TaskTreeBuilder) {
        taskWorker += TreeTask(identifier = BootTasks.JAVAFX, executor = { JavaFXInitializer.start(); async(ThreadPool.Priorities.HIGHER) { javafx.scene.text.Font.getDefault() } })

        taskWorker += TreeTask(identifier = BootTasks.STARTUP_PROGRESS, executor = { StartingDialog(LibreBlockBoot.LATCH).show() }, dependencies = arrayOf(BootTasks.LANGUAGE_FILES, BootTasks.JAVAFX))
        taskWorker += TreeTask(identifier = BootTasks.EROS, dependencies = arrayOf(BootTasks.JAVAFX, BootTasks.PROFILES, BootTasks.MODS, BootTasks.VERSIONS, BootTasks.LANGUAGE_FILES), executor = { DefaultThreadPool += { Eros.preload() } })

        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { Eros::class.java.forceInit() }
    }

    private fun initLog() {
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { Log.init() }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { FormattingCodes }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { ChatColors }
    }

    private fun _main(args: Array<String>) {
        val start = now()
        initLog()


        if (StaticConfiguration.DEBUG_MODE) {
            // Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Pre booting..." }
        }
        preBoot(args)

        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Booting..." }
        boot()

        val delta = now() - start
        Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "LibreBlock boot sequence finished in ${delta.format()}!" }

        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Post booting..." }
        postBoot()
    }

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            _main(args)
        } catch (error: Throwable) {
            error.printStackTrace()
            exitProcess(1) // no shutdown manager, not sure what went wrong
        }
    }

    private fun loadLanguageFiles(latch: AbstractLatch?) {
        ErosProfileManager.selected.general::language.observe(this, true) { IntegratedLanguage.load(it) }
    }

    private fun checkMacOS() {
        if (!RunConfiguration.X_START_ON_FIRST_THREAD_SET || !(!RenderingOptions.disabled || !ErosOptions.disabled)) return
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "You are using macOS. To use rendering you must not set the jvm argument §9-XstartOnFirstThread§r. Please remove it!" }
        ShutdownManager.shutdown(reason = AbstractShutdownReason.CRASH)
    }

    private fun enableUpdates() {
        val profile = OtherProfileManager.selected.updater
        if (ErosOptions.disabled) {
            if (!profile.ask) return
            Log.log(LogMessageType.OTHER, LogLevels.INFO) { "Automated update checking was §aenabled§r. To disable it, check the config file." }
            profile.ask = false
            profile.check = true
            return
        }
        // gui enabled, eros will show the prompt there
    }

    fun checkForUpdates() {
        if (LibreBlockUpdater.disabled) return
        if (!LibreBlockProperties.canUpdate()) return
        if (!OtherProfileManager.selected.updater.check) return
        DefaultIOPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.LOW) {
            enableUpdates()
            if (!OtherProfileManager.selected.updater.check) return@ThreadPoolRunnable
            val update = LibreBlockUpdater.check() ?: return@ThreadPoolRunnable
            Log.log(LogMessageType.OTHER, LogLevels.INFO) { "A new update is available: ${update.name} (${update.id}). Type \"update\" or click in the gui to update." }
        }
    }
}
