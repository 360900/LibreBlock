/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.model.code

import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.renderer.decoration.PaintingRenderer
import java.util.concurrent.ConcurrentHashMap

/** The code-built models of one session, whose registries name their own variants. What still computes some when the session is detached fills this one, not that of the next session. */
class SessionModels {
    /** The textured meshes by registered name, for drawing outside the skeletal pipeline such as a GUI portrait. */
    val definitions: MutableMap<ResourceLocation, BlockEntityModel> = ConcurrentHashMap()

    /** The names of [definitions] that stay whatever the registries are replaced by */
    val fixed: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
    private val paintings = ConcurrentHashMap<Motif, PaintingRenderer.Model>()

    fun painting(motif: Motif): PaintingRenderer.Model = paintings.computeIfAbsent(motif, PaintingRenderer::model)

    /** The models of [motifs], which are all there are now. */
    fun paintings(motifs: Set<Motif>): List<PaintingRenderer.Model> {
        paintings.keys.retainAll(motifs)
        return motifs.map(::painting)
    }
}
