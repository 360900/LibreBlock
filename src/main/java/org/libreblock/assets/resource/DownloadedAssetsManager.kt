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

package org.libreblock.assets.resource

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The place of a pack that is downloaded. It stays empty while the download fails; [retry] fills it later.
 */
class DownloadedAssetsManager(private val source: () -> AssetsManager?) : AssetsManager {
    @Volatile
    private var current: AssetsManager? = source()

    @Volatile
    override var loaded = false
        private set

    val missing get() = loaded && current == null

    init {
        INSTANCES += this
    }

    override val image get() = current?.image
    override val properties get() = current?.properties
    override val namespaces: Set<String> get() = current?.namespaces ?: emptySet()

    @Synchronized
    override fun load(latch: AbstractLatch?) {
        current?.let { if (!it.loaded) it.load(latch) }
        loaded = true
    }

    @Synchronized
    override fun unload() {
        loaded = false
        current?.unload()
    }

    /** Asks the source again, true if the pack is here now. Downloads without holding any lock. */
    private fun fill(): Boolean {
        if (!missing) return false
        val pack = source() ?: return false
        pack.load()
        synchronized(this) {
            if (missing) {
                current = pack
                return true
            }
        }
        pack.unload()
        return false
    }

    override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")
    override fun getOrNull(path: ResourceLocation) = current?.getOrNull(path)
    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        current?.getAll(path, list)
    }

    override fun getAssetsManager(path: ResourceLocation) = current?.getAssetsManager(path)
    override fun getMetadataOrNull(path: ResourceLocation) = current?.getMetadataOrNull(path)
    override fun list(directory: String) = current?.list(directory) ?: emptyList()
    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> = current?.listAssets(prefix, suffix) ?: emptySet()

    companion object {
        private val INSTANCES: MutableSet<DownloadedAssetsManager> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val retrying = AtomicBoolean()

        /** Downloads the missing packs in the background and calls [filled] once if one arrived; does nothing while an earlier retry runs. */
        fun retry(filled: () -> Unit): Thread? {
            val missing = synchronized(INSTANCES) { INSTANCES.filter { it.missing } }
            if (missing.isEmpty() || !retrying.compareAndSet(false, true)) return null
            return Thread({
                try {
                    if (missing.count(::filledOrLogged) > 0) filled()
                } finally {
                    retrying.set(false)
                }
            }, "PackDownload").apply { isDaemon = true; start() }
        }

        private fun filledOrLogged(manager: DownloadedAssetsManager) = try {
            manager.fill()
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not open a downloaded pack: $error" }
            false
        }
    }
}
