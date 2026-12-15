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

package org.libreblock.client.resourcepack

import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackDetector
import org.libreblock.assets.pack.PackOptions
import org.libreblock.assets.pack.PackReloads
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackSourceProvider
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.ReloadHooks
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.assets.pack.server.DownloadProgress
import org.libreblock.assets.pack.server.PackPrompt
import org.libreblock.assets.pack.server.ServerPackDownload
import org.libreblock.assets.pack.server.ServerPackDownloader
import org.libreblock.assets.pack.server.ServerPackHandler
import org.libreblock.assets.pack.server.ServerPackManager
import org.libreblock.assets.pack.server.ServerPackReloads
import org.libreblock.assets.pack.server.ServerPackSource
import org.libreblock.assets.pack.server.ServerPackStatus
import org.libreblock.assets.pack.server.ServerPackUi
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.system.SystemUtil
import de.bixilon.kutil.observer.list.ObservedList
import java.util.concurrent.CopyOnWriteArrayList
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.io.path.div

/** Snapshot of an option list, safe against concurrent UI mutations of the profile's observed list. */
private fun optionSnapshot(list: MutableList<String>): List<String> {
    val backing = (list as? ObservedList<String>)?.unsafe ?: list
    if (backing is CopyOnWriteArrayList<String>) return backing.toArray(emptyArray<String>()).toList()
    return synchronized(backing) { backing.toList() }
}

/** The client's pack repository, options, reloads and server packs */
object PackService {
    var folder: Path = RunConfiguration.home / "resourcepacks"
    var builtInRoots: List<Path> = emptyList()
    val downloads: Path get() = RunConfiguration.home / "downloads"
    val detector by lazy { PackDetector(SymlinkAllowList.read(RunConfiguration.home / SymlinkAllowList.FILE)) }

    /** Every open pack lookup (client and session assets) */
    val managers: MutableSet<PackStackAssetsManager> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    /** Runs after every successful reload, e.g. to reload translations */
    val reloadListeners: MutableList<() -> Unit> = Collections.synchronizedList(mutableListOf())

    /** The "main thread" of the server pack manager and of reloads */
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "PackService").apply { isDaemon = true } }

    private val VANILLA = PackSources.vanilla { throw IllegalStateException("The vanilla pack is opened by its assets manager") }
    val server = ServerPackSource()
    val repository = PackRepository(listOf(
        PackSourceProvider { consumer -> PackSources.builtIn(VANILLA, builtInRoots, detector).discover(consumer) },
        server,
        PackSourceProvider { consumer -> PackSources.folder(folder, detector).discover(consumer) },
    ))

    @Volatile
    private var profile: ResourcesProfile? = null
    private val options get() = profile?.assets?.let { PackOptions(it.selectedPacks, it.incompatiblePacks) }

    val NOOP_UI: ServerPackUi = object : ServerPackUi {
        override fun prompt(prompt: PackPrompt) = Unit
        override fun closePrompt() = Unit
        override fun disconnect(reason: String) = Unit
    }
    @Volatile
    var ui: ServerPackUi = NOOP_UI
    var progress: () -> DownloadProgress = { LogProgress }

    /** Shows a system toast of a title key and an optional message key (data/resource-packs rules 40 to 42) */
    var toast: (String, String?) -> Unit = ::logToast

    /** Leaves any world and opens the title screen (failed recovery) */
    var abort: () -> Unit = {}

    /** Shows the loading overlay for a reload, see [ReloadHooks.started] */
    var overlay: (recovery: Boolean) -> () -> Unit = { {} }
    var headers: () -> Map<String, String> = { emptyMap() }

    /** Changes on every bind or leave; download progress and batches of an older binding are ignored. */
    @Volatile
    var bindingGeneration: Long = 0L
        private set

    private class ClientToken(val owner: ClientPacks, val generation: Long) {
        @Volatile
        var active = true
    }

    @Volatile
    private var clientToken: ClientToken? = null
    private var clientGeneration = 0L
    private class ReloadBinding(val client: ClientToken?, val generation: Long)
    private val reloadContext = ThreadLocal<ReloadBinding?>()
    private val submittedContext = ThreadLocal<ReloadBinding?>()

    @Synchronized
    fun registerClient(owner: ClientPacks): Long {
        val generation = ++clientGeneration
        clientToken = ClientToken(owner, generation)
        return generation
    }

    @Synchronized
    fun deactivateClient(owner: ClientPacks, generation: Long) {
        val token = clientToken
        if (token != null && token.owner === owner && token.generation == generation) token.active = false
    }

    @Synchronized
    fun unregisterClient(owner: ClientPacks, generation: Long) {
        val token = clientToken
        if (token != null && token.owner === owner && token.generation == generation) {
            token.active = false
            clientToken = null
            clientGeneration++
        }
    }

    fun isCurrentClient(owner: ClientPacks, generation: Long): Boolean = clientToken.let { it != null && it.active && it.owner === owner && it.generation == generation }

    private fun bindingChanged(): Long = synchronized(this) { ++bindingGeneration }

    /** Fences queued progress, batch callbacks and packet work at client teardown without waiting for the pack thread. */
    fun fenceClient() {
        bindingChanged()
        downloader.cancel()
        manager.fence()
    }

    private fun reloadActive(): Boolean {
        val binding = reloadContext.get() ?: return true
        val token = clientToken
        if (token != null && token.owner.isQuitting()) return false
        if (binding.client == null) return token == null && binding.generation == clientGeneration
        return token != null && token.active && binding.client === token && binding.generation == clientGeneration && binding.generation == token.generation
    }

    private val downloader = ServerPackDownloader(downloads, { headers() }, { progress() })

    val reloads: PackReloads = PackReloads(repository, object : ReloadHooks {
        override fun begin() {
            reloadContext.set(submittedContext.get() ?: ReloadBinding(clientToken, clientGeneration))
        }

        override fun end() {
            reloadContext.remove()
        }

        override fun active(): Boolean = reloadActive()

        override fun started(recovery: Boolean): () -> Unit = if (!active()) ({}) else overlay(recovery)

        override fun apply(packs: List<Pack>) {
            if (!active()) return
            for (manager in managers.toList()) {
                if (!active()) return
                if (manager.loaded) manager.reload(packs)
            }
            for (listener in reloadListeners.toList()) {
                if (!active()) break
                listener()
            }
        }

        override fun succeeded() {
            if (active()) manager.reloadSucceeded()
        }

        override fun recoverServerPacks() {
            if (active()) manager.recover()
        }

        override fun serverRecoveryFailed() {
            if (active()) manager.recoveryFailed()
        }

        override fun clearOptions() {
            if (!active()) return
            profile?.let { clearOptions(it) }
        }

        override fun abort() {
            if (active()) this@PackService.abort()
        }

        override fun toast(title: String, message: String?) {
            if (active()) this@PackService.toast(title, message)
        }

        override fun crash(error: Throwable) {
            if (active()) throw error
        }
    })

    val manager: ServerPackManager = ServerPackManager(downloader, ServerPackReloads(server) { reloads.reload() }) { task -> run(task) }
    val handler: ServerPackHandler = ServerPackHandler(manager, object : ServerPackUi {
        override fun prompt(prompt: PackPrompt) = ui.prompt(prompt)
        override fun closePrompt() = ui.closePrompt()
        override fun disconnect(reason: String) = ui.disconnect(reason)
        override fun saveStatus(status: ServerPackStatus?) = ui.saveStatus(status)
        override fun dismissProgress() = ui.dismissProgress()
    })

    fun run(task: () -> Unit) {
        val submitted = submittedContext.get() ?: ReloadBinding(clientToken, clientGeneration)
        executor.execute {
            val previous = submittedContext.get()
            submittedContext.set(submitted)
            try {
                task()
            } catch (error: Throwable) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { error }
            } finally {
                if (previous == null) submittedContext.remove() else submittedContext.set(previous)
            }
        }
    }

    @Volatile
    private var session: PlaySession? = null

    /** Binds the server pack manager to a connection (on connect) */
    fun bind(session: PlaySession) {
        if (this.session === session) return
        if (session.closed || session.state.disconnected) return
        bindingChanged()
        downloader.cancel()
        this.session = session
        headers = { ServerPackDownload.headers(session.account.username, session.account.uuid, session.version.name, session.version.name) }
        handler.connect({ id, response ->
            try {
                session.connection.send(ResourcepackC2SP(id, ResourcepackC2SP.ResourcePackStates.of(response.ordinal)))
            } catch (error: Throwable) {
                Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "Can not send server pack response: $error" }
            }
        }, ServerPackStatus.of(session.server?.resourcePackPolicy?.accept))
    }

    /** Leaving: packs are kept only for a transfer during play */
    fun leave(session: PlaySession, keep: Boolean) = run {
        if (this.session !== session) return@run
        bindingChanged()
        downloader.cancel()
        this.session = null
        headers = { emptyMap() }
        handler.leave(keep)
        if (!keep) server.world = false
    }

    private fun isOpen(session: PlaySession) = this.session === session && !session.closed && !session.state.disconnected

    fun push(session: PlaySession, id: java.util.UUID, url: String, hash: String, required: Boolean, text: Any?) = run {
        if (!isOpen(session)) return@run
        handler.push(id, url, hash, required, text)
    }

    fun pop(session: PlaySession, id: java.util.UUID?) = run {
        if (!isOpen(session)) return@run
        handler.pop(id)
    }

    /** Answers the prompt only while it is still the live prompt of the bound connection. */
    fun answerPrompt(prompt: PackPrompt, accept: Boolean) = run {
        if (handler.prompt !== prompt) return@run
        if (accept) handler.accept() else handler.decline()
    }

    /** Opening a singleplayer world: applies its resource pack with the world source; [done] gets whether it was applied */
    fun pushWorld(file: Path, done: (Boolean) -> Unit) = run {
        server.world = true
        handler.pushWorld(file, done)
    }

    /** Leaving the opening of a singleplayer world before it was joined: removes its resource pack */
    fun dropWorld() = run {
        if (session != null) return@run
        handler.leave(false)
        server.world = false
    }

    internal class StartupSnapshot(
        val bound: ResourcesProfile?,
        val packs: List<Pack>,
        val selected: List<String>,
        val incompatible: List<String>,
    )

    private class InitStage(
        val resources: ResourcesProfile,
        val previousAvailable: Map<String, Pack>,
        val previousSelected: List<Pack>,
        val previousSelectedOptions: List<String>,
        val previousIncompatibleOptions: List<String>,
        val staged: PackRepository,
        val selected: List<String>,
        val incompatible: List<String>,
    )

    private fun syncOptions(list: MutableList<String>, target: List<String>) {
        if (optionSnapshot(list) == target) return
        for (entry in optionSnapshot(list)) if (entry !in target) list.remove(entry)
        if (optionSnapshot(list) != target) {
            list.removeAll(optionSnapshot(list))
            list.addAll(target)
        }
    }

    private fun clearOptionsList(list: MutableList<String>) {
        val current = optionSnapshot(list)
        if (current.isNotEmpty()) list.removeAll(current)
    }

    private fun stageInit(profile: ResourcesProfile): InitStage = synchronized(repository) {
        val previousAvailable = repository.available
        val previousSelected = repository.selected
        val previousSelectedOptions = optionSnapshot(profile.assets.selectedPacks)
        val previousIncompatibleOptions = optionSnapshot(profile.assets.incompatiblePacks)
        val staged = repository.stageRefresh()
        val selected = previousSelectedOptions.toMutableList()
        val incompatible = previousIncompatibleOptions.toMutableList()
        PackOptions(selected, incompatible).apply(staged)
        InitStage(profile, previousAvailable, previousSelected, previousSelectedOptions, previousIncompatibleOptions, staged, selected.toList(), incompatible.toList())
    }

    private fun publishInit(stage: InitStage): StartupSnapshot? {
        return synchronized(repository) {
            if (profile != null) return@synchronized null
            if (repository.available !== stage.previousAvailable || repository.selected !== stage.previousSelected) return@synchronized null
            if (optionSnapshot(stage.resources.assets.selectedPacks) != stage.previousSelectedOptions) return@synchronized null
            if (optionSnapshot(stage.resources.assets.incompatiblePacks) != stage.previousIncompatibleOptions) return@synchronized null
            profile = stage.resources
            repository.adopt(stage.staged)
            syncOptions(stage.resources.assets.selectedPacks, stage.selected)
            syncOptions(stage.resources.assets.incompatiblePacks, stage.incompatible)
            StartupSnapshot(stage.resources, stage.staged.selected, stage.selected, stage.incompatible)
        }
    }

    private fun rollbackInit(stage: InitStage, published: StartupSnapshot) {
        synchronized(repository) {
            if (profile !== stage.resources || repository.selected !== published.packs) return
            if (optionSnapshot(stage.resources.assets.selectedPacks) != published.selected) return
            if (optionSnapshot(stage.resources.assets.incompatiblePacks) != published.incompatible) return
            profile = null
            repository.restore(stage.previousAvailable, stage.previousSelected)
            syncOptions(stage.resources.assets.selectedPacks, stage.previousSelectedOptions)
            syncOptions(stage.resources.assets.incompatiblePacks, stage.previousIncompatibleOptions)
        }
    }

    private fun vacuum() {
        try {
            ServerPackDownload.vacuum(downloads)
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not clean $downloads: $error" }
        }
    }

    /** Startup: refreshes once and applies the options lists */
    fun init(profile: ResourcesProfile) {
        synchronized(PackService) {
            if (this.profile != null) return
            val stage = stageInit(profile)
            publishInit(stage) ?: return
            vacuum()
        }
    }

    fun selected(profile: ResourcesProfile): List<Pack> {
        init(profile)
        return repository.selected
    }

    private fun clearOptions(profile: ResourcesProfile) = synchronized(repository) {
        clearOptionsList(profile.assets.selectedPacks)
        clearOptionsList(profile.assets.incompatiblePacks)
        GameOptionsManager.save()
    }

    /** The worker opens this selection. Only its owner can publish the result (data/resource-packs 23, 35, 40). */
    internal class Startup(private val resources: ResourcesProfile, private val owner: () -> Boolean = { true }) {
        private var selection = snapshotSelection()
        private val serverPacks = server.packs
        @Volatile
        private var defaults: PackRepository? = null
        @Volatile
        private var recovering = false
        @Volatile
        private var recoveryFailure = false

        private fun snapshotSelection(): StartupSnapshot = synchronized(repository) {
            StartupSnapshot(profile, repository.selected, optionSnapshot(resources.assets.selectedPacks), optionSnapshot(resources.assets.incompatiblePacks))
        }

        private fun stateMatches(snapshot: StartupSnapshot): Boolean = synchronized(repository) {
            stateMatchesLocked(snapshot)
        }

        private fun stateMatchesLocked(snapshot: StartupSnapshot): Boolean {
            val bound = profile
            return bound === snapshot.bound && (snapshot.bound == null || bound === resources) &&
                repository.selected === snapshot.packs &&
                optionSnapshot(resources.assets.selectedPacks) == snapshot.selected &&
                optionSnapshot(resources.assets.incompatiblePacks) == snapshot.incompatible
        }

        private fun sharedOwned() = session == null && server.packs === serverPacks && !manager.activationPending

        private fun current() = owner() && sharedOwned() && stateMatches(selection)

        /** Capture an existing selection at dispatch, but keep first discovery and option normalization on the worker. */
        fun prepare(): List<Pack>? {
            if (!current()) return null
            if (selection.bound == null) {
                val stage = synchronized(PackService) {
                    if (profile != null) null else stageInit(resources)
                } ?: return null
                if (!owner() || !sharedOwned() || !stateMatches(selection)) return null
                val published = synchronized(PackService) { publishInit(stage) } ?: return null
                if (!owner() || !sharedOwned() || !stateMatches(published)) {
                    synchronized(PackService) { rollbackInit(stage, published) }
                    return null
                }
                selection = published
                vacuum()
            }
            return selection.packs
        }

        /** Keep the startup overlay. An ordinary reload waits for it and would also reload session assets. */
        fun recover(): List<Pack>? {
            if (!current()) return null
            recovering = true
            try {
                manager.recover()
                if (!current()) return null
                val refreshed = repository.refreshedDefaults()
                if (!current()) return null
                defaults = refreshed
                return refreshed.selected
            } catch (error: Throwable) {
                recoveryFailure = true
                throw error
            }
        }

        fun markRecoveryFailed() {
            if (recovering) recoveryFailure = true
        }

        fun commit(): Boolean {
            if (!owner()) return false
            return synchronized(repository) {
                if (!sharedOwned() || !stateMatchesLocked(selection)) return false
                val refreshed = defaults
                val failed = recoveryFailure
                when {
                    refreshed != null -> {
                        repository.adopt(refreshed)
                        clearOptions(resources)
                    }

                    failed -> {
                        repository.select(emptyList())
                        clearOptions(resources)
                    }
                }
                true
            }
        }

        fun finish(success: Boolean) {
            if (defaults == null && !recoveryFailure) return
            if (success) {
                manager.reloadSucceeded()
            } else {
                manager.recoveryFailed()
                abort()
            }
            toast(PackReloads.LOAD_FAIL, null)
        }
    }

    /** Saves the selection to the options; reloads when the selected ids changed */
    fun commit(): Boolean {
        val changed = synchronized(repository) {
            val changed = options?.commit(repository) ?: return false
            GameOptionsManager.save()
            changed
        }
        if (changed) run { reloads.reload() }
        return changed
    }

    fun refresh() = repository.refresh()

    /** The high contrast option; switching it adds or removes the pack at the very top and saves */
    var highContrast: Boolean
        get() = profile?.assets?.highContrast ?: false
        set(value) {
            val changed = synchronized(repository) {
                val current = profile ?: return@synchronized false
                if (current.assets.highContrast == value) return@synchronized false
                val changed = options!!.setHighContrast(repository, value)
                current.assets.highContrast = value
                changed
            }
            if (changed) run { reloads.reload() }
        }

    fun openFolder() {
        Files.createDirectories(folder)
        SystemUtil.api?.openFile(folder.toAbsolutePath().normalize().toFile())
    }

    object LogProgress : DownloadProgress {
        override fun title(key: String, vararg args: Any) {
            Log.log(LogMessageType.ASSETS, LogLevels.INFO) { "$key ${args.joinToString()}" }
        }
    }

    fun logToast(title: String, message: String?) = Log.log(LogMessageType.ASSETS, LogLevels.WARN) { listOfNotNull(title, message).joinToString(": ") }
}
