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

package org.libreblock.gui.rendering.models.loader

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.textures.TextureUtil.sprite
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

/** What a model asks for and does not find: undefined [slots] as written, [textures] in no atlas, and [references] that end nowhere, slot to target. */
data class ModelTextureProblems(val slots: SortedSet<String>, val textures: SortedSet<String>, val references: SortedMap<String, String>) {

    private operator fun plus(other: ModelTextureProblems) = ModelTextureProblems((slots + other.slots).toSortedSet(), (textures + other.textures).toSortedSet(), references)

    companion object {

        /** Checks the particle texture and the built face or layer [names] of [model]; without [atlases] every texture counts as found. */
        fun of(model: BlockModel, names: Collection<String>, atlases: TextureAtlasRegistry?) = of(model, names) { atlases == null || atlases.model(it) != null }

        fun of(model: BlockModel, names: Collection<String>, exists: (ResourceLocation) -> Boolean): ModelTextureProblems {
            val slots = sortedSetOf<String>()
            val textures = sortedSetOf<String>()
            for (name in names + BlockModel.PARTICLE) {
                if (name.isEmpty()) continue
                val id = model.resolve(name)?.sprite()
                if (id == null) slots += name else if (id != MissingTexture.ID && !exists(id)) textures += id.toString()
            }
            val references = TreeMap<String, String>()
            for ((slot, target) in model.textures.orEmpty()) {
                if (target is String && model.resolve(slot) == null) references[slot] = "#$target"
            }
            return ModelTextureProblems(slots, textures, references)
        }

        fun messages(problems: Collection<Map<ResourceLocation, ModelTextureProblems>>): List<String> {
            val merged = TreeMap<String, ModelTextureProblems>()
            for (map in problems) for ((id, problem) in map) merged.merge(id.toString(), problem) { a, b -> a + b }
            val messages = ArrayList<String>()
            for ((id, problem) in merged) {
                if (problem.references.isNotEmpty()) messages += "Unresolved texture references in model $id: ${problem.references.entries.joinToString { "${it.key} = ${it.value}" }}"
                if (problem.slots.isNotEmpty()) messages += "Undefined texture slots in model $id: ${problem.slots.joinToString()}"
                if (problem.textures.isNotEmpty()) messages += "Missing textures in model $id: ${problem.textures.joinToString()}"
            }
            return messages
        }

        fun log(vararg problems: Map<ResourceLocation, ModelTextureProblems>) {
            for (message in messages(problems.asList())) Log.log(LogMessageType.LOADING, LogLevels.WARN) { message }
        }
    }
}
