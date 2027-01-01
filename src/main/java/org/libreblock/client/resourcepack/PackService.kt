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
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackOptions
import org.libreblock.assets.pack.PackReloads
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackSourceProvider
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.PackState
import org.libreblock.assets.pack.ReloadHooks
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.assets.pack.TerrainPackError
import org.libreblock.assets.pack.server.DownloadProgress
import org.libreblock.assets.pack.server.PackPrompt
import org.libreblock.assets.pack.server.PackResponse
import org.libreblock.assets.pack.server.ServerPackDownload
import org.libreblock.assets.pack.server.ServerPackDownloader
import org.libreblock.assets.pack.server.ServerPackHandler
import org.libreblock.assets.pack.server.ServerPackManager
import org.libreblock.assets.pack.server.ServerPackReloads
import org.libreblock.assets.pack.server.ServerPackSource
import org.libreblock.assets.pack.server.ServerPackStatus
import org.libreblock.assets.pack.server.ServerPackUi
import org.libreblock.assets.resource.DownloadedAssetsManager
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.SettingsNotices
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.system.SystemUtil
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.div

/** The client's pack repository, options, reloads and server packs */
object PackService {
    var folder: Path = RunConfiguration.home / "resourcepacks"
    var builtInRoots: List<Path> = emptyList()

    /** Finds the packs shipped in the asset store for a resources profile, by file name */
    var store: (ResourcesProfile) -> Map<String, Path> = { emptyMap() }

    /** Reads the asset store's root `pack.mcmeta` for a resources profile: null when it has none, throws when it can not be read */
    var storeRoot: (ResourcesProfile) -> ByteArray? = { null }

    @Volatile
    private var storeProfile: ResourcesProfile? = null
    val downloads: Path get() = RunConfiguration.home / "downloads"
    val detector by lazy { PackDetector(SymlinkAllowList.read(RunConfiguration.home / SymlinkAllowList.FILE)) }

    /** Every open pack lookup (client and session assets) */
    val managers: MutableSet<PackStackAssetsManager> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    /** Runs after every successful reload, e.g. to reload translations */
    val reloadListeners: MutableList<() -> Unit> = Collections.synchronizedList(mutableListOf())

    /** The "main thread" of the server pack manager and of reloads */
    private var thread: Thread? = null
    private val executor = ProfilingSources.newSingleThreadExecutor("PackService") { Thread(it, "PackService").apply { isDaemon = true; thread = this } }

    private fun vanillaRoot(profile: ResourcesProfile?) = try {
        profile?.let(storeRoot) ?: PackSources.ownVanillaRoot()
    } catch (error: Exception) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read the vanilla pack.mcmeta: $error" }
        null
    }

    private fun vanilla(profile: ResourcesProfile?) = PackSources.vanilla(PackMetadata.vanilla(vanillaRoot(profile), PackSources.VANILLA_METADATA)) { throw IllegalStateException("The vanilla pack is opened by its assets manager") }
    val server = ServerPackSource().also { it.protocol = { session?.connection?.serverProtocol ?: ProtocolDefinition.PROTOCOL_VERSION } }
    val repository = PackRepository(listOf(
        PackSourceProvider { consumer -> storeProfile.let { PackSources.builtIn(vanilla(it), builtInRoots, detector, it?.let(store) ?: emptyMap()) }.discover(consumer) },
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

    /** See [ReloadHooks.freeMemory] */
    var freeMemory: () -> Boolean = { false }

    /** See [ReloadHooks.awaitOverlay] */
    var awaitOverlay: () -> Unit = {}

    /** Shows the loading overlay for a reload, see [ReloadHooks.started] */
    var overlay: (recovery: Boolean) -> () -> Unit = { {} }
    var headers: () -> Map<String, String> = { emptyMap() }

    /** Runs a pack apply apart from any session preparation */
    var fence: (() -> Unit) -> Unit = { it() }

    /** The client a running pack task was submitted for; pack thread only. */
    private var owner: ServerPackUi? = null

    private val downloader = ServerPackDownloader(downloads, { headers() }, { progress() })

    /** See [ReloadHooks.listeners] */
    var listeners = 0

    /** Runs on the pack thread after a successful reload */
    var reloaded: () -> Unit = {}

    /** Pack reloads that opened packs so far */
    private val reloadCount = AtomicInteger()

    private val pendingReload = AtomicReference<Any>()

    val reloads: PackReloads = PackReloads(repository, object : ReloadHooks {
        // A reload a pack task was queued for by a client that is gone does nothing (data/resource-packs 40-42).
        override fun active() = Thread.currentThread() !== thread || owner === ui
        override fun awaitOverlay() = this@PackService.awaitOverlay()
        override fun started(recovery: Boolean) = overlay(recovery).also { if (!recovery) pendingReload.set(null) }

        override fun listeners() = this@PackService.listeners

        override fun apply(packs: List<Pack>) = fence {
            reloadCount.incrementAndGet()
            val managers = managers.toList().filter { it.loaded }
            for (manager in managers) reloads.steps.task { manager.reload(packs) }
            for (listener in reloadListeners.toList()) listener()
        }

        override fun reloading(manual: Boolean, packs: List<Pack>, recovery: Throwable?) = ClientCrashes.reloadStarted(if (manual) "manual" else "unknown", packs.map(Pack::id), recovery)

        override fun succeeded() {
            ClientCrashes.reloadFinished()
            manager.reloadSucceeded()
            this@PackService.reloaded()
        }

        override fun crash(error: Throwable) = ClientCrashes.reloadFailed(error)
        override fun freeMemory() = this@PackService.freeMemory()
        override fun outOfMemory(error: OutOfMemoryError) = ClientCrashes.forward(error)
        override fun recoverServerPacks() = manager.recover()
        override fun serverRecoveryFailed() = manager.recoveryFailed()

        override fun clearOptions() {
            profile?.let(::clearOptions)
        }

        override fun saveOptions() = synchronized(repository) {
            options?.let {
                it.commit(repository)
                GameOptionsManager.save()
            } ?: Unit
        }

        override fun abort() = this@PackService.abort()

        override fun toast(title: String, message: String?) = this@PackService.toast(title, message)
    })

    val manager: ServerPackManager = ServerPackManager(downloader, ServerPackReloads(server) { reloads.reload() }) { task -> run(task) }
    val handler: ServerPackHandler = ServerPackHandler(manager, object : ServerPackUi {
        override fun prompt(prompt: PackPrompt) {
            if (leaving == null) ui.prompt(prompt)
        }

        override fun closePrompt() = ui.closePrompt()
        override fun disconnect(reason: String) = ui.disconnect(reason)
        override fun saveStatus(status: ServerPackStatus?) = ui.saveStatus(status)
        override fun dismissProgress() = ui.dismissProgress()
    })

    /** Queues a pack reload; requests made before it starts join it. A [manual] one also retries failed downloads, whose packs show with another reload. */
    fun reload(manual: Boolean = false) {
        if (manual) DownloadedAssetsManager.retry { reload() }
        val request = Any()
        if (!pendingReload.compareAndSet(null, request)) return
        run { try { reloads.reload(manual = manual) } finally { pendingReload.compareAndSet(request, null) } }
    }

    /** The terrain of packs does not fit into the memory. Nothing happens if others were loaded since, or a reload waits that brings them or tries these again. */
    fun terrainFailed(error: TerrainPackError) = run {
        if (error.current && pendingReload.get() == null) reloads.terrainFailure(error, error.ids ?: repository.selectedIds)
    }

    /** Runs [task] on the pack thread for the client installed now */
    fun run(task: () -> Unit) {
        val owner = ui
        executor.execute {
            this.owner = owner
            try {
                task()
            } catch (error: Throwable) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { error }
            }
        }
    }

    /** Runs [task] on the pack thread once the queued reloads and the packs a left server had are done with */
    fun settled(task: () -> Unit) = run {
        manager.flush()
        task()
    }

    /** The connection the server pack manager is bound to */
    @Volatile
    var session: PlaySession? = null
        private set

    /** The bound connection while it is gone but its leave still waits for the pack thread */
    @Volatile
    private var leaving: PlaySession? = null

    /** Between [bind] and [end]: the next connection may bind while the previous one ends. Nothing in it waits. */
    private val switch = Any()

    /** Binds the server pack manager to a connection (on connect) */
    fun bind(session: PlaySession) {
        if (this.session === session) return
        synchronized(switch) {
            this.session = session
            leaving = null
        }
        headers = { ServerPackDownload.headers(session.account.username, session.account.uuid, session.version.name, session.version.name) }
        val statuses = PackStatuses(session.connection)
        handler.connect({ id, response -> statuses.send(ResourcepackC2SP(id, ResourcepackC2SP.ResourcePackStates.of(response.ordinal))) }, ServerPackStatus.of(session.server?.resourcePackPolicy?.accept), realms = session.server?.isRealm == true)
    }

    /** Leaving: packs are kept only for a transfer during play */
    fun leave(session: PlaySession, keep: Boolean) {
        end(session)
        run {
            if (this.session !== session) return@run
            this.session = null
            headers = { emptyMap() }
            try {
                handler.leave(keep)
            } finally {
                leaving = null
            }
            if (!keep) server.world = false
        }
    }

    /** What shows and loads for [session] ends now: the pack thread may still apply packs for long. */
    private fun end(session: PlaySession) {
        synchronized(switch) {
            if (this.session !== session) return
            leaving = session
            manager.fence()
            ui.dropConnection()
        }
    }

    /** A reconfiguration ends the answers for the packs sent before it and takes the question screen: its packs are neither accepted nor declined, and only asked for again when the server sends them. */
    fun dropPrompt(session: PlaySession) {
        synchronized(switch) {
            if (this.session !== session) return
            manager.beginPhase()
        }
        run {
            if (this.session === session) handler.dropPrompt()
        }
    }

    /** Packets of a connection that is no longer bound are dropped (data/resource-packs 52-54) */
    fun push(session: PlaySession, id: UUID, url: String, hash: String, required: Boolean, text: Any?) {
        val phase = manager.currentPhase
        if (this.session === session && ServerPackDownload.validUrl(url) == null) return manager.reply(phase, id, PackResponse.INVALID_URL) // nothing of it is for the pack thread, which may be busy
        run {
            if (this.session === session) handler.push(id, url, hash, required, text, phase)
        }
    }

    fun pop(session: PlaySession, id: UUID?) = run {
        if (this.session === session) handler.pop(id)
    }

    /** A queued screen only opens for a question still pending in the connected phase. */
    internal fun shows(prompt: PackPrompt) =
        leaving == null && handler.prompt === prompt && prompt.requests.last().phase == manager.currentPhase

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

    /** Startup: refreshes once and applies the options lists */
    @Synchronized
    fun init(profile: ResourcesProfile) {
        if (this.profile != null) return
        storeProfile = profile
        try {
            ServerPackDownload.vacuum(downloads)
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not clean $downloads: $error" }
        }
        repository.refresh()
        profile.assets.let { PackOptions(it.selectedPacks, it.incompatiblePacks) }.apply(repository) {
            val name = it.removePrefix(PackSources.FOLDER_PREFIX)
            if (Files.exists(folder.resolve(name))) SettingsNotices += SettingsNotices.Notice(SettingsNotices.PACK, name)
        }
        // Published last: a failed discovery leaves startup to retry.
        this.profile = profile
    }

    fun selected(profile: ResourcesProfile): List<Pack> {
        init(profile)
        return repository.selected
    }

    /** The packs of a session that starts now; reads file times, so not on the render thread */
    fun state(profile: ResourcesProfile): PackState {
        val reloads = reloadCount.get()
        return PackState.of(reloads, selected(profile))
    }

    /** Whether no reload opened packs since [state]; for any thread, it looks at no file */
    fun isCurrent(state: PackState) = state.reloads == reloadCount.get()

    private fun clearOptions(profile: ResourcesProfile) = synchronized(repository) {
        profile.assets.selectedPacks.clear()
        profile.assets.incompatiblePacks.clear()
        GameOptionsManager.save()
    }

    /** The startup asset load: it publishes, recovers or clears only while [owner] holds and nothing it opened has changed since (data/resource-packs 23, 35, 40). */
    internal class Startup(private val resources: ResourcesProfile, private val owner: () -> Boolean = { true }) {
        private var packs: List<Pack> = emptyList()
        private var serverPacks: List<Pack> = emptyList()
        private var ids: List<String> = emptyList()
        private var incompatible: List<String> = emptyList()
        private var defaults: PackRepository? = null
        private var recovering = false

        // The UI edits these lists concurrently; iterating copies them first.
        private fun List<String>.snapshot() = iterator().asSequence().toList()

        private fun current() = owner() && session == null && !manager.activationPending && synchronized(repository) { unchanged() }

        private fun unchanged() = profile === resources && repository.selected === packs && server.packs === serverPacks &&
            resources.assets.selectedPacks.snapshot() == ids && resources.assets.incompatiblePacks.snapshot() == incompatible

        /** The selection to open; the first discovery and option normalization run here, on the worker. */
        fun prepare(): List<Pack>? {
            if (!owner()) return null
            init(resources)
            synchronized(repository) {
                packs = repository.selected
                serverPacks = server.packs
                ids = resources.assets.selectedPacks.snapshot()
                incompatible = resources.assets.incompatiblePacks.snapshot()
            }
            if (!current()) return null
            ClientCrashes.reloadStarted("initial", packs.map(Pack::id))
            return packs
        }

        /** A selected pack could not be opened: the required packs of a fresh discovery, kept off the repository until [commit]. */
        fun recover(): List<Pack>? {
            if (!current()) return null
            recovering = true
            manager.recover()
            val refreshed = repository.refreshedDefaults()
            if (!current()) return null
            defaults = refreshed
            return refreshed.selected
        }

        /** On the render thread, before the environment is installed; false once another owner took over. */
        fun commit(): Boolean = synchronized(repository) {
            if (!current()) return false
            if (recovering) {
                defaults?.let(repository::adopt) ?: repository.select(emptyList())
                clearOptions(resources)
            }
            reloads.loaded(repository.selectedIds)
            true
        }

        fun finish(success: Boolean) {
            if (success) ClientCrashes.reloadFinished()
            if (!recovering) return
            if (success) {
                manager.reloadSucceeded()
            } else {
                manager.recoveryFailed()
                abort()
            }
            toast(PackReloads.LOAD_FAIL, null)
        }
    }

    /** Saves the selection to the options; reloads when others are loaded. The options do not tell that: fresh ones list no pack, and a selection can wait since an earlier pack screen. */
    fun commit() {
        val outdated = synchronized(repository) {
            options?.commit(repository) ?: return
            GameOptionsManager.save()
            reloads.outdated
        }
        if (outdated) reload()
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
                GameOptionsManager.save()
                changed
            }
            if (changed) reload()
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
