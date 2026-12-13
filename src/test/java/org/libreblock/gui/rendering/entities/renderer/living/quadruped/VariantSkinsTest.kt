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
package org.libreblock.gui.rendering.entities.renderer.living.quadruped

import org.libreblock.data.registries.entities.variants.CatVariant
import org.libreblock.data.registries.entities.variants.FrogVariant
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.NautilusRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.FrogRenderer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Variant textures and meshes from the synced variant registries (data/synced-registries 5.7, rendering/entity-models 60, 61, 63, 65, 91, 118). */
class VariantSkinsTest {

    private fun variant(name: String, model: String?) = MobVariant(minecraft(name), buildMap {
        put("asset_id", "minecraft:entity/test/$name")
        put("baby_asset_id", "minecraft:entity/test/${name}_baby")
        model?.let { put("model", it) }
    })

    @Test
    fun cowModelTypeSelectsTheAdultMesh() {
        val cold = assertNotNull(FarmSkins.COW_SKINS[variant("cold", "cold")])
        assertEquals(minecraft("entity/test/cold"), cold.adult.resource)
        assertEquals(minecraft("entity/test/cold_baby"), cold.baby.resource)
        assertEquals(FarmMeshes.cow(FarmMeshes.CowType.COLD), cold.adult.mesh)
        assertEquals(FarmMeshes.babyCow(), cold.baby.mesh)
        assertEquals(FarmMeshes.cow(FarmMeshes.CowType.WARM), FarmSkins.COW_SKINS[variant("warm", "warm")]!!.adult.mesh)
        assertEquals(FarmMeshes.cow(), FarmSkins.COW_SKINS[variant("temperate", null)]!!.adult.mesh)
    }

    @Test
    fun pigAndChickenColdMeshes() {
        assertEquals(FarmMeshes.pig(cold = true), FarmSkins.PIG_SKINS[variant("cold", "cold")]!!.adult.mesh)
        assertEquals(FarmMeshes.babyPig(), FarmSkins.PIG_SKINS[variant("cold", "cold")]!!.baby.mesh)
        assertEquals(FarmMeshes.chicken(cold = true), FarmSkins.CHICKEN_SKINS[variant("cold", "cold")]!!.adult.mesh)
        assertEquals(FarmMeshes.chicken(), FarmSkins.CHICKEN_SKINS[variant("warm", "normal")]!!.adult.mesh)
    }

    @Test
    fun missingBabyAssetFallsBackToTheAdultOne() {
        val skin = assertNotNull(CatRenderer.SKINS[CatVariant(minecraft("tabby"), mapOf("asset_id" to "minecraft:entity/cat/tabby"))])
        assertEquals(minecraft("entity/cat/tabby"), skin.adult.resource)
        assertEquals(minecraft("entity/cat/tabby"), skin.baby.resource)
        assertNull(CatRenderer.SKINS[CatVariant(minecraft("broken"), emptyMap())])
    }

    @Test
    fun wolfPicksTameThenAngryThenWild() {
        fun set(suffix: String) = mapOf("wild" to "minecraft:entity/wolf/w$suffix", "tame" to "minecraft:entity/wolf/t$suffix", "angry" to "minecraft:entity/wolf/a$suffix")
        val skins = assertNotNull(WolfRenderer.SKINS[WolfVariant(minecraft("pale"), mapOf("assets" to set(""), "baby_assets" to set("_baby")))])
        assertEquals(minecraft("entity/wolf/t"), skins[WolfRenderer.skinIndex(tame = true, angry = true)][false].resource)
        assertEquals(minecraft("entity/wolf/a_baby"), skins[WolfRenderer.skinIndex(tame = false, angry = true)][true].resource)
        assertEquals(minecraft("entity/wolf/w"), skins[WolfRenderer.skinIndex(tame = false, angry = false)][false].resource)
    }

    @Test
    fun frogUsesTheVariantAssetId() {
        val skin = assertNotNull(FrogRenderer.SKINS[FrogVariant(minecraft("odd"), mapOf("asset_id" to "minecraft:entity/frog/frog_cold"))])
        assertEquals(minecraft("entity/frog/frog_cold"), skin.resource)
        assertEquals(FrogRenderer.MESH, skin.mesh)
        val replacement = FrogVariant(minecraft("odd"), mapOf("asset_id" to "minecraft:entity/frog/frog_warm"))
        assertEquals(minecraft("entity/frog/frog_warm"), FrogRenderer.SKINS[replacement]?.resource)
        assertNull(FrogRenderer.SKINS[FrogVariant(minecraft("broken"), emptyMap())])
    }

    @Test
    fun zombieNautilusWarmUsesTheCoralMesh() {
        assertEquals(NautilusRenderer.CORAL, NautilusRenderer.ZOMBIE_SKINS[variant("warm", "warm")]!!.adult.mesh)
        assertEquals(NautilusRenderer.ADULT, NautilusRenderer.ZOMBIE_SKINS[variant("temperate", null)]!!.adult.mesh)
    }
}
