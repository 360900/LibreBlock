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

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.entities.entities.npc.villager.data.VillagerData
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser
import org.libreblock.gui.rendering.textures.atlas.VillagerHat
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Behavior 50: the villager profession layer (type, profession and level overlays). */
object VillagerOverlays {
    /** The built-in villager types and professions (protocol/entity-metadata); others have no registered texture. */
    val TYPES = listOf("desert", "jungle", "plains", "savanna", "snow", "swamp", "taiga")
    val PROFESSIONS = listOf("armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman", "fletcher", "leatherworker", "librarian", "mason", "nitwit", "shepherd", "toolsmith", "weaponsmith")
    val LEVELS = listOf("stone", "iron", "gold", "emerald", "diamond")
    const val NONE = "none"
    const val NITWIT = "nitwit"
    const val MISSING = "missingno"

    enum class Hat { NONE, PARTIAL, FULL }

    /** One overlay texture below textures/entity and whether it uses the no-hat model. */
    data class Overlay(val texture: String, val noHat: Boolean = false) {
        /** The order bucket: the type overlay 1, the profession overlay 2, the profession level overlay 3. */
        val order get() = when {
            "/profession_level/" in texture -> 3
            "/profession/" in texture -> 2
            else -> 1
        }
    }

    /** A hat source that knows no metadata: every texture is hat none. */
    val UNKNOWN_HAT: (String) -> Hat = { Hat.NONE }

    // Values must not retain the weak lookup key or the manager that owns it.
    private val hatsByLookup = Collections.synchronizedMap(WeakHashMap<Any, ConcurrentHashMap<String, Hat>>())

    private fun AssetsManager.packManager(): PackStackAssetsManager? = when (this) {
        is PackStackAssetsManager -> this
        is SessionAssetsManager -> packs ?: packs().singleOrNull() as? PackStackAssetsManager
        else -> null
    }

    /** The metadata hat of a texture below textures/entity in [assets]; none when the texture has no readable villager section. */
    fun hat(assets: AssetsManager, texture: String): Hat {
        val png = ResourceLocation(Namespaces.MINECRAFT, "textures/entity/$texture.png")
        val hat = try {
            // data/resource-packs 31–32: a stack miss is final, even if a lower pack has a sidecar.
            val manager = assets.packManager()
            val bytes = if (manager != null) manager.metadata(png) else assets.getMetadataOrNull(png)?.use { it.readAllBytes() }
            TextureMetadataParser.parseVillagerSection(bytes).hat
        } catch (_: Exception) {
            return Hat.NONE
        }
        return when (hat) {
            VillagerHat.NONE -> Hat.NONE
            VillagerHat.PARTIAL -> Hat.PARTIAL
            VillagerHat.FULL -> Hat.FULL
        }
    }

    /** The cached hat source of [assets] (behavior 50: hats come from the adult type and profession texture metadata). */
    fun hats(assets: AssetsManager): (String) -> Hat = { texture ->
        // Reload replaces the stack even for the same selection (data/resource-packs 35, 37).
        val cache = hatsByLookup.computeIfAbsent(assets.packManager()?.revision ?: assets) { ConcurrentHashMap() }
        cache.computeIfAbsent(texture) { hat(assets, it) }
    }

    private fun ResourceLocation.known(names: List<String>) = if (namespace == Namespaces.MINECRAFT && path in names) path else MISSING

    private fun hat(name: String, texture: String, hat: (String) -> Hat) = if (name == MISSING) Hat.NONE else hat(texture)

    /** The type overlay uses the no-hat model unless the profession hat is none, or partial while the type hat is not full. */
    fun noHat(profession: Hat, type: Hat) = !(profession == Hat.NONE || (profession == Hat.PARTIAL && type != Hat.FULL))

    /** The overlays to draw in order; an unregistered type or profession draws the missing texture ([MISSING]) with hat none. */
    fun overlays(prefix: String, type: ResourceLocation?, profession: ResourceLocation?, level: Int, baby: Boolean, hat: (String) -> Hat = UNKNOWN_HAT): List<Overlay> {
        val overlays = ArrayList<Overlay>(3)
        val typeName = type?.known(TYPES)
        val professionName = profession?.takeUnless { it.namespace == Namespaces.MINECRAFT && it.path == NONE }?.known(PROFESSIONS)
        if (typeName != null) {
            val professionHat = professionName?.let { hat(it, "$prefix/profession/$it", hat) } ?: Hat.NONE
            val noHat = noHat(professionHat, hat(typeName, "$prefix/type/$typeName", hat))
            overlays += Overlay(if (baby) "$prefix/baby/$typeName" else "$prefix/type/$typeName", noHat)
        }
        if (baby || professionName == null) return overlays
        overlays += Overlay("$prefix/profession/$professionName")
        if (professionName != NITWIT) overlays += Overlay("$prefix/profession_level/${LEVELS[level.coerceIn(1, 5) - 1]}")
        return overlays
    }

    fun overlays(prefix: String, data: VillagerData?, baby: Boolean, hat: (String) -> Hat = UNKNOWN_HAT) = overlays(prefix, data?.type, data?.profession?.identifier, data?.level ?: 1, baby, hat)

    /** The registered overlay models of one villager-like body (adult, baby and their no-hat forms). */
    class Layer(val prefix: String, key: String, adult: BlockEntityModel, baby: BlockEntityModel, babyNoHat: BlockEntityModel = HumanoidMeshes.noHat(baby)) {
        private val models = HashMap<Overlay, Textured>()

        init {
            val adultNoHat = HumanoidMeshes.noHat(adult)
            for (type in TYPES + MISSING) {
                models[Overlay("$prefix/type/$type")] = textured(key, adult, "$prefix/type/$type")
                models[Overlay("$prefix/type/$type", true)] = textured("${key}_no_hat", adultNoHat, "$prefix/type/$type")
                models[Overlay("$prefix/baby/$type")] = textured("baby_$key", baby, "$prefix/baby/$type")
                models[Overlay("$prefix/baby/$type", true)] = textured("baby_${key}_no_hat", babyNoHat, "$prefix/baby/$type")
            }
            for (profession in PROFESSIONS + MISSING) models[Overlay("$prefix/profession/$profession")] = textured(key, adult, "$prefix/profession/$profession")
            for (level in LEVELS) models[Overlay("$prefix/profession_level/$level")] = Textured(key, adult, "$prefix/profession_level/$level")
        }

        private fun textured(model: String, mesh: BlockEntityModel, texture: String) = if (texture.endsWith("/$MISSING")) Textured(model, mesh, texture, MissingTexture.ID) else Textured(model, mesh, texture)

        val all: Collection<Textured> get() = models.values

        operator fun get(overlay: Overlay) = models[overlay]
    }
}
