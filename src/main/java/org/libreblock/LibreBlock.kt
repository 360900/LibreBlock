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

import org.libreblock.config.PrivateFiles
import org.libreblock.config.options.GameOptionsManager
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeTask
import de.bixilon.kutil.concurrent.worker.tree.TreeWorker
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.shutdown.AbstractShutdownReason
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.minecraft.index.IndexPacks
import org.libreblock.assets.pack.PackSources
import org.libreblock.client.Client
import org.libreblock.client.ClientOptions
import org.libreblock.client.ShutdownWatchdog
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashActivity
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.crash.NativeLibraries
import org.libreblock.client.crash.ProcessEnd
import org.libreblock.client.crash.Restart
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.SaveQueue
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.accounts.Account
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.social.SocialManager
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.eros.Eros
import org.libreblock.gui.eros.crash.CrashReportState
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.main.BootTasks
import org.libreblock.main.LibreBlockBoot
import org.libreblock.main.StartupWork
import org.libreblock.modding.event.events.FinishBootEvent
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.modding.loader.phase.DefaultModPhases
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.CommandLineArguments
import org.libreblock.updater.LibreBlockUpdater
import org.libreblock.util.KUtil
import org.libreblock.util.collections.MemoryOptions
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.ArgumentSecrets
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.system.DesktopAPI
import org.libreblock.util.system.SoftHeapLimit
import org.libreblock.util.system.SystemUtil
import kotlin.system.exitProcess


object LibreBlock {
    val GROUP_ID = catchAll { LibreBlock::class.java.packageName } ?: "org.libreblock"
    const val APP_ID = "org.libreblock.LibreBlock" // desktop entry, flatpak, appstream


    private fun preBoot(args: Array<String>) {
        val assets = StartupWork { IntegratedAssets.DEFAULT.load() }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { Jackson.init(); LibreBlockPropertiesLoader.init() }
        CommandLineArguments.parse(args)
        parsed = true
        ProfileOptions.create()?.let {
            Log.log(LogMessageType.GENERAL, LogLevels.FATAL) { it }
            ClientCrashes.refuse(CrashActivity.UNWRITABLE, -1, it)
        }
        SaveQueue.init()
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.LOW) { PrivateFiles.close(RunConfiguration.home, RunConfiguration.home.resolve("singleplayer").resolve("worlds")) }
        GameOptionsManager.enabled = true
        ShutdownWatchdog.enabled = true
        ClientCrashes.enabled = true
        SocialManager.CLIENT.fetch = Account::fetchBlockList
        ClientCrashes.prepare()
        NativeLibraries.load(!RenderingOptions.disabled, MemoryOptions.native)
        ProcessEnd.prepare()
        // after the native libraries: the system information it loads needs JNA
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { KUtil.initBootClasses() }
        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "Starting LibreBlock..." }
        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "We are running on ${PlatformInfo.OS.name.lowercase()} with an ${PlatformInfo.ARCHITECTURE.name.lowercase()} cpu. Java version is ${Runtime.version()}!" }

        if (!LibreBlock::class.java.desiredAssertionStatus()) {
            Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Java assertions are disabled! This might lead to a performance improvement, but errors might not be detected!" }
        }

        assets.await()
        val properties = StartupWork { LibreBlockPropertiesLoader.load() }

        KUtil.init()

        properties.await()
        DefaultModPhases.PRE.load()
        DefaultModPhases.PRE.await()

        if (PlatformInfo.OS == OSTypes.MAC) {
            checkMacOS()
        }
    }

    private fun boot() {
        stage = "Bootstrap"
        CrashReport.recordVersion()
        val builder = TaskTreeBuilder()

        LibreBlockBoot.register(builder)

        builder += TreeTask(identifier = BootTasks.LANGUAGE_FILES, dependencies = arrayOf(BootTasks.PROFILES), executor = this::loadLanguageFiles)
        builder += TreeTask(
            identifier = BootTasks.CLIENT,
            dependencies = arrayOf(
                BootTasks.VERSIONS,
                BootTasks.PROFILES,
                BootTasks.ASSETS_PROPERTIES,
                BootTasks.DEFAULT_REGISTRIES,
                BootTasks.KEYS,
                BootTasks.ASSETS_OVERRIDE,
                BootTasks.LANGUAGE_FILES,
            ),
            executor = { startClient() },
        )

        if (!RenderingOptions.disabled) {
            DefaultThreadPool += { SystemUtil.api = DesktopAPI() }
        }

        try {
            TreeWorker(builder.build(), forcePool = true).work(LibreBlockBoot.LATCH)
        } catch (error: Throwable) {
            failStartup(error)
        }

        LibreBlockBoot.LATCH.dec() // initial count
        LibreBlockBoot.LATCH.await()
    }

    private fun startClient() {
        if (!titleScreen()) return
        stage = "Initializing game"
        if (Restart.restarted) CommandLineArguments.connect.select()
        Client.obtain(boot = LibreBlockBoot.LATCH)
        Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "Starting the in-game title screen!" }
    }

    private fun postBoot() {
        if (CrashReportState.crashed) return

        KUtil.initPlayClasses()
        GlobalEventMaster.fire(FinishBootEvent())
        DefaultThreadPool += { DefaultModPhases.POST.load(); Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) { "Mod loading completed!" } }
        checkForUpdates()

        if (CommandLineArguments.connect.requested) {
            CommandLineArguments.join()
        } else if (titleScreen() && Client.active == null) {
            stage = "Initializing game"
            Client.obtain()
        }
    }

    private fun titleScreen() = !RenderingOptions.disabled && !(ClientOptions.skipTitle && CommandLineArguments.connect.requested)

    private fun initLog() {
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { Log.init() }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { FormattingCodes }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { ChatColors }
    }

    private fun _main(args: Array<String>) {
        val start = now()
        initLog()
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { SoftHeapLimit.start() }

        preBoot(args)
        PackService.builtInRoots = listOfNotNull(PackSources.ownRoot())
        PackService.store = IndexPacks::files
        PackService.storeRoot = IndexPacks::root

        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Booting..." }
        boot()

        val delta = now() - start
        Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "LibreBlock boot sequence finished in ${delta.format()}!" }

        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Post booting..." }
        postBoot()
    }

    /** The startup stage reached, the title of a startup report. */
    @Volatile private var stage = "Pre-bootstrap"
    @Volatile private var parsed = false

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            Restart.begin(args.toList())
            ArgumentSecrets.register(args.toList())
            _main(args)
        } catch (error: Throwable) {
            failStartup(error)
        }
    }

    private fun failStartup(error: Throwable): Nothing {
        ClientCrashes.release() // memory may be what failed
        if (!parsed) catchAll { Eros.disabled = CommandLineArguments.headless(Restart.arguments!!) }
        ClientCrashes.warnWindowFailure(error)?.let { ClientCrashes.refuse(CrashActivity.NO_WINDOW, 0, it) }
        ClientCrashes.startup(stage, error)
    }

    private fun loadLanguageFiles(latch: AbstractLatch?) {
        ErosProfileManager.selected.general::language.observe(this, true) { IntegratedLanguage.load(it) }
    }

    private fun checkMacOS() {
        if (!RunConfiguration.X_START_ON_FIRST_THREAD_SET || RenderingOptions.disabled) return
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "You are using macOS. To use rendering you must not set the jvm argument §9-XstartOnFirstThread§r. Please remove it!" }
        ShutdownManager.shutdown(reason = AbstractShutdownReason.CRASH)
    }

    private fun enableUpdates() {
        val profile = OtherProfileManager.selected.updater
        if (!profile.ask) return
        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "Automated update checking was §aenabled§r. To disable it, check the config file." }
        profile.ask = false
        profile.check = true
    }

    fun checkForUpdates() {
        if (LibreBlockUpdater.disabled) return
        if (!LibreBlockProperties.canUpdate()) return
        if (!OtherProfileManager.selected.updater.check) return
        DefaultIOPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.LOW) {
            enableUpdates()
            if (!OtherProfileManager.selected.updater.check) return@ThreadPoolRunnable
            val update = LibreBlockUpdater.check() ?: return@ThreadPoolRunnable
            if (!LibreBlockUpdater.announces(update, OtherProfileManager.selected.updater)) return@ThreadPoolRunnable
            Log.log(LogMessageType.OTHER, LogLevels.INFO) { "A new update is available: ${update.name} (${update.id}). Type \"update\" or click in the gui to update." }
        }
    }
}
