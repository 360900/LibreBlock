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

package org.libreblock.gui.rendering.entities.renderer.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.monster.raid.Vindicator
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.camera.arm.ArmRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class ItemLayersTest {

    private fun create(): EntitiesRenderer {
        val entities = EntityRendererTestUtil.create()
        entities.session.world.time = WorldTime()
        val assets = MemoryAssetsManager().apply {
            push(minecraft("models/item/blank.json"), """{"elements":[]}""")
            push(minecraft("items/apple.json"), """{"model":{"type":"minecraft:empty"}}""")
            push(minecraft("items/bread.json"), """{"model":{"type":"minecraft:composite","models":[{"type":"minecraft:empty"},{"type":"minecraft:composite","models":[]}]}}""")
            push(minecraft("items/stick.json"), """{"model":{"type":"minecraft:model","model":"minecraft:item/blank"}}""")
            push(minecraft("items/bone.json"), """{"model":{"type":"minecraft:composite","models":[{"type":"minecraft:empty"},{"type":"minecraft:model","model":"minecraft:item/blank"}]}}""")
        }
        val context = entities.context
        context.textures.loadDefaultTextures()
        context.textures.debugTexture.renderData = DummyTextureRenderData
        context.models.item.models.apply { load(assets, entities.session.registries); bake() }
        return entities
    }

    private fun EntitiesRenderer.stack(item: String) = ItemStack(session.registries.item[minecraft(item)]!!)

    private fun EntitiesRenderer.renderer(entity: Entity): EntityRenderer<*> = renderers.create(entity)!!.apply {
        updateVisibility(EntityVisibilityLevels.VISIBLE)
        update(now())
    }

    fun `a dropped item without layers keeps only its shadow`() {
        val entities = create()
        for ((item, layers) in listOf("apple" to false, "bread" to false, "stick" to true, "bone" to true)) {
            val entity = entities.createEntity(ItemEntity)
            entity.data[ItemEntity.ITEM_DATA] = entities.stack(item)
            val renderer = entities.renderer(entity) as ItemEntityRenderer
            assertEquals(renderer.showsName, layers, item)
            assertEquals(renderer.showsLeash, layers, item)
            assertTrue(renderer.shadow.enabled, item)
            assertEquals(renderer.shadowRadius, 0.15f)
            assertEquals(renderer.shadowStrength, 0.75f)
        }
    }

    private fun Entity.set(name: String, value: Byte) {
        val index = generateSequence(session.registries) { it.parent }.firstNotNullOf { registries -> registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.value }
        data.set(index, value)
    }

    private fun <E : LivingEntity> EntitiesRenderer.arms(factory: EntityFactory<E>, item: String?, prepare: (E) -> Unit = {}): List<Any> {
        val entity = createEntity(factory)
        prepare(entity)
        if (item != null) entity.equipment[EquipmentSlots.MAIN_HAND] = stack(item)
        val renderer = renderer(entity)
        val pose = renderer.javaClass.getDeclaredField("pose").apply { isAccessible = true }.get(renderer) as ModelPose
        return listOf("right_arm", "left_arm").map { pose[it] }.flatMap { listOf(it.pitch, it.yaw, it.roll) }
    }

    fun `mobs with an item without layers stand as with empty hands`() {
        val entities = create()
        fun <E : LivingEntity> check(factory: EntityFactory<E>, prepare: (E) -> Unit = {}) {
            val empty = entities.arms(factory, null, prepare)
            assertEquals(entities.arms(factory, "apple", prepare), empty)
            assertNotEquals(entities.arms(factory, "stick", prepare), empty)
        }
        check(CopperGolem)
        check(Vex) {
            it.set("VEX_FLAGS", 0x01)
            assertTrue(it.isAttacking)
        }
        check(Vindicator) {
            it.set("MOB_FLAGS", 0x04)
            assertTrue(it.isAggressive)
        }
    }

    fun `only layers count for a held item`() {
        val entities = create()
        val renderer = entities.renderer(entities.createEntity(Vex))
        for ((item, layers) in listOf("apple" to false, "bread" to false, "stick" to true, "bone" to true)) assertEquals(HeldItems.hasLayers(renderer, entities.stack(item), Arms.RIGHT), layers, item)
        assertFalse(HeldItems.hasLayers(renderer, null, Arms.LEFT))
    }

    fun `the own hand with a stack without layers draws neither item nor arm`() {
        val entities = create()
        val context = entities.context
        val player = entities.session.player
        val method = ArmRenderer::class.java.declaredMethods.single { it.name.startsWith("drawHand") }.apply { isAccessible = true }
        val renderer = ArmRenderer(context)
        val system = context.system as DummyRenderSystem
        var draws = 0
        system.onDraw = { draws++ }
        try {
            for (item in listOf("apple", "stick")) {
                player.hands.shown[Hands.MAIN.ordinal] = entities.stack(item)
                method.invoke(renderer, player, Hands.MAIN, MMat4f()._0, Mat4f.EMPTY._0, 0.0f, LightLevel.MAX.raw)
            }
        } finally {
            system.onDraw = null
        }
        assertEquals(draws, 0)
    }
}
