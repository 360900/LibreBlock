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

package org.libreblock.gui.rendering.entities.model.code

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The entity models of synchronized registry entries, such as animal variants and paintings.
 * A reconfiguration replaces those registries at any time, also while an attach loads its models: they are read only while no packet is handled. The models of new entries are added to the loaded ones, those of entries that are gone are freed.
 */
class SyncedEntityModels(private val loader: ModelLoader) {
    private val context get() = loader.context

    /** Reads the models of some registries; [names] are those it has now */
    private class Source(val read: (Registries) -> Map<ResourceLocation, BlockEntityModel>) {
        @Volatile
        var names: Set<ResourceLocation> = emptySet()
    }

    /** One load of the models of [session]: a packet of another session, or one from before a detach, never meets the sources of this one. */
    private class Load(val session: PlaySession) {
        val sources = CopyOnWriteArrayList<Source>()

        /** Models of registries that changed during the attach, until it commits; on the render thread. */
        var pending: Map<Source, Map<ResourceLocation, BlockEntityModel>> = emptyMap()
    }

    @Volatile
    private var load: Load? = null

    @Synchronized
    private fun load(session: PlaySession) = load?.takeIf { it.session === session } ?: Load(session).also { load = it }

    /** Registers the models that [read] has for the session being loaded. */
    fun register(read: (Registries) -> Map<ResourceLocation, BlockEntityModel>) {
        val session = context.requireSession()
        val source = Source(read)
        load(session).sources += source
        val models = session.ticker.exclusive { read(session.registries).also { source.names = it.keys.toSet() } }
        for ((name, model) in models) EntityModels.register(loader, name, model, synced = true)
    }

    /** The registries of [session] were replaced; called in the packet that did it, so nothing changes them meanwhile. */
    fun update(session: PlaySession) {
        val load = load?.takeIf { it.session === session } ?: return
        val models = load.sources.associateWith { it.read(session.registries) }
        context.queue += {
            if (this.load === load) {
                if (context.session === session) replace(load, models) else load.pending = models
            }
        }
    }

    /** The loaded models are complete, and the session is drawn from now on; on the render thread. */
    fun commit() {
        val load = load ?: return
        replace(load, load.pending)
        load.pending = emptyMap()
    }

    private fun replace(load: Load, models: Map<Source, Map<ResourceLocation, BlockEntityModel>>) {
        if (models.isEmpty()) return
        val previous = models.keys.flatMapTo(HashSet()) { it.names }
        for ((source, read) in models) source.names = read.keys.toSet()
        EntityModels.remove(loader, previous - load.sources.flatMapTo(HashSet()) { it.names })
        val added = LinkedHashMap<ResourceLocation, BlockEntityModel>()
        for (read in models.values) for ((name, model) in read) if (loader.skeletal[name] == null) added[name] = model
        EntityModels.add(loader, added)
    }

    @Synchronized
    fun unload() {
        load = null
    }
}
