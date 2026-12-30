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

package org.libreblock.protocol.network.session.play

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.protocol.versions.Version
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * A session's registries, assets and language, loaded while its connection can not start yet (a singleplayer server is still starting) or before there is one (a menu is open). [PlaySession.connect]
 * takes them instead of loading them; what failed, was not ready for [version] and [profiles] or was [close]d it loads itself as without.
 */
class SessionPreload(
    val profiles: SelectedProfiles,
    val version: Version,
    private val loadRegistries: () -> Registries = { version.load(profiles.resources, SimpleLatch(0)) },
    private val loadAssets: () -> SessionAssetsManager = {
        val packs = PackService.state(profiles.resources) // before they are opened: a change meanwhile makes the assets out of date
        AssetsLoader.create(profiles.resources, version).also { it.packState = packs }
    },
    private val loadAtlases: (SessionPreload.(SessionAssetsManager) -> EarlyAtlases)? = null,
    private val loadLanguage: (String, SessionAssetsManager) -> Translator = LanguageUtil::loadSession,
    private val usable: (SessionAssetsManager) -> Boolean = { current(it, profiles) },
) : AutoCloseable {
    private val registries = CompletableFuture<Registries>()
    private val assets = CompletableFuture<SessionAssetsManager>()
    private var language: CompletableFuture<EarlyLanguage>? = CompletableFuture()
    private var atlases: CompletableFuture<EarlyAtlases>? = if (loadAtlases == null) null else CompletableFuture()
    @Volatile
    private var closed = false
    private var taken = false

    /** The assets were out of date, so what is made from them is as well */
    @Volatile
    private var rejected = false

    /** Nobody will take what is made from the assets */
    val unwanted get() = closed || rejected

    /** Held while the atlases are built */
    private val building = ReentrantLock()

    fun start(run: (() -> Unit) -> Unit = { Thread(it, "session-preload").apply { isDaemon = true }.start() }): SessionPreload {
        // may be taken before the assets are here
        val atlases = atlases
        val language = language!!
        run { complete(registries, load = loadRegistries) }
        run {
            complete(assets, always = true) {
                val assets = loadAssets()
                try {
                    if (!closed) assets.load(null) // closed: only unloaded
                } catch (error: Throwable) {
                    ignoreAll { assets.unload() }
                    throw error
                }
                assets
            }
            if (loadAtlases != null && atlases != null) building.withLock { complete(atlases) { loadAtlases(assets.join()) } }
        }
        run {
            val assets = runCatching { assets.join() }
            complete(language) {
                val assets = assets.getOrThrow()
                val revision = assets.packRevision // before the load: a reload meanwhile makes it stale
                val code = languageCode(profiles)
                EarlyLanguage(code, revision, loadLanguage(code, assets))
            }
        }
        return this
    }

    /** Completes [future] with what [load] makes, or cancels it when nobody will take that any more */
    private fun <T> complete(future: CompletableFuture<T>, always: Boolean = false, load: () -> T) {
        try {
            if (!always && unwanted) {
                future.cancel(false)
                return
            }
            future.complete(load())
        } catch (error: Throwable) {
            future.completeExceptionally(error)
        }
    }

    /** The loaded registries; null once closed or when loading them failed. */
    fun registries(): Registries? = if (closed) null else runCatching { registries.join() }.getOrNull()

    /** The loaded assets, now owned by the caller; null once closed, when loading them failed or when they are out of date. */
    fun assets(): SessionAssetsManager? {
        if (closed) return null
        val assets = runCatching { assets.join() }.getOrNull() ?: return null
        val usable = usable(assets)
        synchronized(this) {
            if (closed) return null
            taken = true
        }
        if (usable) return assets
        synchronized(this) {
            rejected = true
            dropMade()
        }
        ignoreAll { assets.unload() }
        return null
    }

    /** Whether the loaded assets lack something, as after a failed download; false while they load, which tries to get it. */
    val incomplete get() = runCatching { assets.getNow(null) }.getOrNull()?.incomplete == true

    internal val hasAtlases @Synchronized get() = atlases != null

    /** The atlases of the assets once, waiting for them while they are built; null when there are none, the caller builds its own then. */
    fun takeAtlases(): EarlyAtlases? {
        val atlases = synchronized(this) { atlases.also { atlases = null } } ?: return null
        return runCatching { atlases.join() }.getOrNull()
    }

    /** The atlases as long as nobody took them, for a look only; null as well once they are out of date. */
    internal fun earlyAtlases(): Future<EarlyAtlases>? {
        val atlases = synchronized(this) { atlases } ?: return null
        if (unwanted) return null
        if (!atlases.isDone || atlases.isCompletedExceptionally) return atlases
        val assets = assets.join() // done, the atlases are made from them
        return atlases.takeIf { it.join().current(assets) && assets.packState?.let(PackService::isCurrent) != false }
    }

    /** Waits for the atlases: why they can not be built from the packs, null when they are fine, nobody wants them any more or the packs are not the reason. */
    internal fun packFailure(): Throwable? {
        val atlases = synchronized(this) { atlases } ?: return null
        val error = runCatching { atlases.join() }.exceptionOrNull() as? CompletionException ?: return null
        if (unwanted || assets.isCompletedExceptionally) return null
        return error.cause?.takeIf { it is Exception && it !is InterruptedException || it is PackMemoryError }
    }

    /** The language [code] of [assets], once; null if it is another one, out of date or broken, which loading it again reports. */
    internal fun takeLanguage(code: String, assets: SessionAssetsManager): Translator? {
        val loading = synchronized(this) { language.also { language = null } } ?: return null
        val language = runCatching { loading.join() }.getOrNull() ?: return null
        return language.translator.takeIf { language.code == code && language.revision === assets.packRevision && it.preReload == assets.preReload }
    }

    private class EarlyLanguage(val code: String, val revision: Any, val translator: Translator)

    /** Nobody waits for or keeps the atlases and the language from here on. */
    private fun dropMade() {
        atlases = null
        language = null
    }

    /** Unloads the assets no session took, once they are loaded, and leaves out what is not made yet. */
    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
            dropMade()
            if (taken) return
        }
        assets.thenAccept { ignoreAll { it.unload() } }
    }

    /** Waits until a build of the atlases that [close] made needless gave up; it notices that at the next image. */
    internal fun awaitBuild() {
        if (building.tryLock(BUILD_LIMIT, TimeUnit.SECONDS)) building.unlock()
    }

    companion object {
        private const val BUILD_LIMIT = 5L

        /** The language a session with [profiles] starts with. */
        fun languageCode(profiles: SelectedProfiles) = profiles.session.language ?: profiles.eros.general.language

        /** A pack reload skips assets that still load. */
        private fun current(assets: SessionAssetsManager, profiles: SelectedProfiles) = assets.packState.let { it == null || it == PackService.state(profiles.resources) }
    }
}
