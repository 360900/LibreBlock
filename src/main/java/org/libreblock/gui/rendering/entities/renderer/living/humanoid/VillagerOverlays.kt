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

package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import org.libreblock.data.entities.entities.npc.villager.data.VillagerData
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured

/** Behavior 50: the villager profession layer (type, profession and level overlays). */
object VillagerOverlays {
    /** The built-in villager types and professions (protocol/entity-metadata); others have no registered texture. */
    val TYPES = listOf("desert", "jungle", "plains", "savanna", "snow", "swamp", "taiga")
    val PROFESSIONS = listOf("armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman", "fletcher", "leatherworker", "librarian", "mason", "nitwit", "shepherd", "toolsmith", "weaponsmith")
    val LEVELS = listOf("stone", "iron", "gold", "emerald", "diamond")
    const val NONE = "none"
    const val NITWIT = "nitwit"

    enum class Hat { NONE, PARTIAL, FULL }

    /** One overlay texture below textures/entity and whether it uses the no-hat model. */
    data class Overlay(val texture: String, val noHat: Boolean = false)

    /** The texture metadata hat of an adult type or profession texture; the metadata is not read, so every texture is hat none. */
    val UNKNOWN_HAT: (String) -> Hat = { Hat.NONE }

    private fun ResourceLocation?.known(names: List<String>) = this?.takeIf { it.namespace == Namespaces.MINECRAFT && it.path in names }?.path

    /** The type overlay uses the no-hat model unless the profession hat is none, or partial while the type hat is not full. */
    fun noHat(profession: Hat, type: Hat) = !(profession == Hat.NONE || (profession == Hat.PARTIAL && type != Hat.FULL))

    /** The overlays to draw in order; unregistered types and professions draw nothing (their texture would be the missing texture). */
    fun overlays(prefix: String, type: ResourceLocation?, profession: ResourceLocation?, level: Int, baby: Boolean, hat: (String) -> Hat = UNKNOWN_HAT): List<Overlay> {
        val overlays = ArrayList<Overlay>(3)
        val typeName = type.known(TYPES)
        val professionName = profession.known(PROFESSIONS)
        if (typeName != null) {
            val professionHat = professionName?.let { hat("$prefix/profession/$it") } ?: Hat.NONE
            val noHat = noHat(professionHat, hat("$prefix/type/$typeName"))
            overlays += Overlay(if (baby) "$prefix/baby/$typeName" else "$prefix/type/$typeName", noHat)
        }
        if (baby || professionName == null) return overlays
        overlays += Overlay("$prefix/profession/$professionName")
        if (professionName != NITWIT) overlays += Overlay("$prefix/profession_level/${LEVELS[level.coerceIn(1, 5) - 1]}")
        return overlays
    }

    fun overlays(prefix: String, data: VillagerData?, baby: Boolean) = overlays(prefix, data?.type, data?.profession?.identifier, data?.level ?: 1, baby)

    /** The registered overlay models of one villager-like body (adult, baby and their no-hat forms). */
    class Layer(val prefix: String, key: String, adult: BlockEntityModel, baby: BlockEntityModel) {
        private val models = HashMap<Overlay, Textured>()

        init {
            val adultNoHat = HumanoidMeshes.noHat(adult)
            val babyNoHat = HumanoidMeshes.noHat(baby)
            for (type in TYPES) {
                models[Overlay("$prefix/type/$type")] = Textured(key, adult, "$prefix/type/$type")
                models[Overlay("$prefix/type/$type", true)] = Textured("${key}_no_hat", adultNoHat, "$prefix/type/$type")
                models[Overlay("$prefix/baby/$type")] = Textured("baby_$key", baby, "$prefix/baby/$type")
                models[Overlay("$prefix/baby/$type", true)] = Textured("baby_${key}_no_hat", babyNoHat, "$prefix/baby/$type")
            }
            for (profession in PROFESSIONS) models[Overlay("$prefix/profession/$profession")] = Textured(key, adult, "$prefix/profession/$profession")
            for (level in LEVELS) models[Overlay("$prefix/profession_level/$level")] = Textured(key, adult, "$prefix/profession_level/$level")
        }

        val all: Collection<Textured> get() = models.values

        operator fun get(overlay: Overlay) = models[overlay]
    }
}
