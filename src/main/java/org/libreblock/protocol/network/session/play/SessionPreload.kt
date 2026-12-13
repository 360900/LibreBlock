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
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.versions.Version
import java.util.concurrent.CompletableFuture

/**
 * A session's registries and assets, loaded while its connection can not start yet (a singleplayer server is still starting). [PlaySession.connect]
 * takes them instead of loading them; what failed, was not ready for [version] and [profiles] or was [close]d it loads itself as without.
 */
class SessionPreload(
    val profiles: SelectedProfiles,
    val version: Version,
    private val loadRegistries: () -> Registries = { version.load(profiles.resources, SimpleLatch(0)) },
    private val loadAssets: () -> SessionAssetsManager = { AssetsLoader.create(profiles.resources, version) },
) : AutoCloseable {
    private val registries = CompletableFuture<Registries>()
    private val assets = CompletableFuture<SessionAssetsManager>()
    @Volatile
    private var closed = false
    private var taken = false

    fun start(run: (() -> Unit) -> Unit = { Thread(it, "session-preload").apply { isDaemon = true }.start() }): SessionPreload {
        run { complete(registries, loadRegistries) }
        run {
            complete(assets) {
                val assets = loadAssets()
                try {
                    assets.load(null)
                } catch (error: Throwable) {
                    ignoreAll { assets.unload() }
                    throw error
                }
                assets
            }
        }
        return this
    }

    private fun <T> complete(future: CompletableFuture<T>, load: () -> T) {
        try {
            future.complete(load())
        } catch (error: Throwable) {
            future.completeExceptionally(error)
        }
    }

    /** The loaded registries; null once closed or when loading them failed. */
    fun registries(): Registries? = if (closed) null else runCatching { registries.join() }.getOrNull()

    /** The loaded assets, now owned by the caller; null once closed or when loading them failed. */
    fun assets(): SessionAssetsManager? {
        if (closed) return null
        val assets = runCatching { assets.join() }.getOrNull() ?: return null
        synchronized(this) {
            if (closed) return null
            taken = true
        }
        return assets
    }

    /** Unloads the assets no session took, once they are loaded. */
    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
            if (taken) return
        }
        assets.thenAccept { ignoreAll { it.unload() } }
    }
}
