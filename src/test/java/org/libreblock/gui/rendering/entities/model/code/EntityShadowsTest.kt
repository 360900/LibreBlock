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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.animal.SnifferRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.CamelRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.EquineRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.LlamaRenderer
import org.libreblock.gui.rendering.entities.renderer.vehicle.BoatRenderer
import org.libreblock.gui.rendering.entities.renderer.vehicle.MinecartRenderer
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Shadow radii of rendering/entity-models behavior 4 and the constants table, and the invisible base model of behavior 14. */
class EntityShadowsTest {

    private fun base(type: String) = EntityShadows.LIVING[minecraft(type)]
    private fun final(type: String) = EntityShadows.FINAL[minecraft(type)]
    private fun adult(type: String, scale: Float = 1.0f) = EntityShadows.living(minecraft(type), scale, 1.0f, false)

    @Test
    fun ghastHappyGhastAndElderGuardian() {
        assertEquals(1.5f, base("ghast"))
        assertEquals(2.0f, base("happy_ghast"))
        assertEquals(1.0f, EntityShadows.living(minecraft("happy_ghast"), 1.0f, 0.5f, false))
        assertEquals(1.2f, base("elder_guardian"))
        assertEquals(0.5f, base("guardian"))
    }

    @Test
    fun enderDragonRadiusIsNeverScaled() {
        assertEquals(0.5f, final("ender_dragon"))
        assertNull(base("ender_dragon"))
    }

    @Test
    fun monsterRadii() {
        assertEquals(1.1f, base("sniffer"))
        assertEquals(SnifferRenderer.SHADOW, base("sniffer"))
        assertEquals(0.3f, base("vex"))
        assertEquals(0.8f, base("spider"))
        assertEquals(0.56f, base("cave_spider"))
        assertEquals(0.3f, base("silverfish"))
        assertEquals(0.3f, base("endermite"))
    }

    @Test
    fun humanoidAndGolemRadii() {
        assertEquals(0.5f, base("villager"))
        for (illager in listOf("evoker", "illusioner", "pillager", "vindicator")) assertEquals(0.5f, base(illager))
        assertEquals(0.5f, base("piglin"))
        assertEquals(0.7f, base("iron_golem"))
        assertEquals(0.5f, base("snow_golem"))
        assertEquals(1.0f, base("wither"))
        assertEquals(3.0f, base("giant"))
        assertEquals(0.0f, base("armor_stand"))
        assertEquals(0.5f, base("player"))
    }

    @Test
    fun animalRadii() {
        assertEquals(0.9f, base("panda"))
        assertEquals(0.9f, base("polar_bear"))
        assertEquals(0.7f, base("sheep"))
        assertEquals(0.7f, base("mooshroom"))
        assertEquals(0.3f, adult("cod"))
        assertEquals(0.4f, adult("salmon"))
        assertEquals(0.15f, adult("tropical_fish"))
        assertEquals(EquineRenderer.SHADOW, base("horse"))
        assertEquals(CamelRenderer.SHADOW, base("camel"))
        assertEquals(LlamaRenderer.SHADOW, base("llama"))
    }

    @Test
    fun babyStriderVillagerAndTurtleFactors() {
        assertEquals(0.125f, EntityShadows.living(minecraft("strider"), 1.0f, 0.5f, true))
        assertEquals(0.125f, EntityShadows.living(minecraft("villager"), 1.0f, 0.5f, true))
        assertEquals(0.5f, adult("strider"))
        assertEquals(0.5f, adult("villager"))
        assertEquals(0.25f, EntityShadows.living(minecraft("wandering_trader"), 1.0f, 0.5f, true))
        assertEquals(0.7f * 0.5f * 0.83f, EntityShadows.living(minecraft("turtle"), 1.0f, 0.5f, true), 1e-6f)
    }

    @Test
    fun livingScaleAgeScaleAndClamp() {
        assertEquals(0.5f, EntityShadows.living(minecraft("zombie"), 2.0f, 0.5f, false))
        assertEquals(1.0f, EntityShadows.living(minecraft("player"), 2.0f, 0.5f, false, mob = false))
        assertEquals(32.0f, adult("giant", 16.0f))
    }

    @Test
    fun distanceAndStrengthFactors() {
        assertFalse(EntityRenderLogic.shadowDrawn(16.0 * 16.0, 1.0f))
        assertTrue(EntityRenderLogic.shadowDrawn(8.0 * 8.0, 1.0f))
        assertEquals(0.75f, EntityRenderLogic.shadowStrengthFactor(8.0 * 8.0, 1.0f))
        assertEquals(0.5625f, EntityRenderLogic.shadowStrengthFactor(8.0 * 8.0, 0.75f))
        assertFalse(EntityRenderLogic.shadowDrawn(8.0 * 8.0, 0.0f))
    }

    @Test
    fun replacedRadii() {
        assertEquals(0.5f, EntityRenderLogic.cubeShadowRadius(2))
        assertEquals(1.0f, EntityRenderLogic.cubeShadowRadius(4))
        assertEquals(0.3f, EntityRenderLogic.pufferfishShadowRadius(2), 1e-6f)
    }

    @Test
    fun nonLivingRadii() {
        assertEquals(BoatRenderer.SHADOW, final("oak_boat"))
        assertEquals(0.8f, final("bamboo_chest_raft"))
        assertEquals(MinecartRenderer.SHADOW, final("furnace_minecart"))
        assertEquals(0.5f, final("falling_block"))
        assertEquals(0.5f, final("end_crystal"))
        assertEquals(0.15f, final("item"))
        assertNull(final("painting"))
    }

    @Test
    fun invisibleBodyIsOutlinedOnlyWhileGlowing() {
        assertEquals(ModelDrawFeature.Mode.DRAW, EntityRenderLogic.baseMode(invisible = false, ghost = false, glowing = false))
        assertNull(EntityRenderLogic.baseMode(invisible = true, ghost = false, glowing = false))
        assertEquals(ModelDrawFeature.Mode.OUTLINE, EntityRenderLogic.baseMode(invisible = true, ghost = false, glowing = true))
        assertEquals(ModelDrawFeature.Mode.DRAW, EntityRenderLogic.baseMode(invisible = true, ghost = true, glowing = true))
        assertEquals(654311423, EntityRenderLogic.INVISIBLE_TINT)
        assertEquals(0xFFFFFF, EntityRenderLogic.INVISIBLE_TINT and 0xFFFFFF)
    }

    @Test
    fun ghostBodyIsDrawnAtAlpha38() {
        assertEquals(1.0f, EntityRenderLogic.baseAlpha(ghost = false))
        assertEquals(38 / 255.0f, EntityRenderLogic.baseAlpha(ghost = true))
    }

    @Test
    fun translucentEntityDrawsUseTheTranslucentBlend() {
        for (settings in listOf(SkeletalInstance.TRANSLUCENT, PlayerModel.GHOST)) {
            assertTrue(settings.blending)
            assertEquals(BlendingFunctions.SOURCE_ALPHA, settings.sourceRGB)
            assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, settings.destinationRGB)
            assertEquals(BlendingFunctions.ONE, settings.sourceAlpha)
            assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, settings.destinationAlpha)
        }
        assertFalse(SkeletalInstance.TRANSLUCENT.faceCulling)
        assertTrue(PlayerModel.GHOST.faceCulling)
    }
}
