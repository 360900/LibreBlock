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
 * A reconfiguration replaces those registries at any time, also while an attach loads its models: they are read only while no packet is handled, and the models of new entries are added to the loaded ones.
 */
class SyncedEntityModels(private val loader: ModelLoader) {
    private val context get() = loader.context
    private val sources = CopyOnWriteArrayList<(Registries) -> Map<ResourceLocation, BlockEntityModel>>()

    /** Models of registries that changed during the attach, until it commits; on the render thread. */
    private val pending = LinkedHashMap<ResourceLocation, BlockEntityModel>()

    /** Registers the models that [source] has for the session being loaded. */
    fun register(source: (Registries) -> Map<ResourceLocation, BlockEntityModel>) {
        val session = context.requireSession()
        sources += source
        val models = session.ticker.exclusive { source(session.registries) }
        for ((name, model) in models) EntityModels.register(loader, name, model)
    }

    /** The registries of [session] were replaced; called in the packet that did it, so nothing changes them meanwhile. */
    fun update(session: PlaySession) {
        if (context.sessionOrPreparing !== session) return
        val models = LinkedHashMap<ResourceLocation, BlockEntityModel>()
        for (source in sources) models += source(session.registries)
        context.queue += {
            if (context.session === session) add(models) else if (context.preparing === session) pending += models
        }
    }

    /** The loaded models are complete, and the session is drawn from now on; on the render thread. */
    fun commit() {
        add(pending)
        pending.clear()
    }

    private fun add(models: Map<ResourceLocation, BlockEntityModel>) = EntityModels.add(loader, models.filterKeys { loader.skeletal[it] == null })

    fun unload() {
        sources.clear()
        pending.clear()
    }
}
