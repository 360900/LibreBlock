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
import kotlin.math.PI
import kotlin.time.Duration
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.CampfireBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.monster.raid.Evoker
import org.libreblock.data.entities.entities.monster.raid.Illusioner
import org.libreblock.data.entities.entities.monster.raid.Pillager
import org.libreblock.data.entities.entities.monster.raid.Vindicator
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.arm.ArmRenderer
import org.libreblock.gui.rendering.camera.arm.HandTransforms
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.feature.DrawableEntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.models.item.BakedItemModel
import org.libreblock.gui.rendering.models.item.ItemModelNode
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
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
            push(minecraft("items/crossbow.json"), """{"model":{"type":"minecraft:select","property":"minecraft:charge_type","cases":[{"when":"arrow","model":{"type":"minecraft:model","model":"minecraft:item/blank"}}],"fallback":{"type":"minecraft:empty"}}}""")
            push(minecraft("items/bone.json"), """{"model":{"type":"minecraft:composite","models":[{"type":"minecraft:empty"},{"type":"minecraft:model","model":"minecraft:item/blank"}]}}""")
            push(minecraft("items/diamond.json"), """{"model":{"type":"minecraft:model","model":"minecraft:item/shared"}}""")
            push(minecraft("models/item/shared.json"), """{"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"north":{"texture":"#side"}}}]}""")
        }
        val context = entities.context
        context.textures.loadDefaultTextures()
        context.textures.debugTexture.apply {
            renderData = DummyTextureRenderData
            transparency = TextureTransparencies.OPAQUE
        }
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

    private fun Entity.set(name: String, value: Any) {
        val index = generateSequence(session.registries) { it.parent }.firstNotNullOf { registries -> registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.value }
        data.set(index, value)
    }

    private fun <E : LivingEntity> EntitiesRenderer.pose(factory: EntityFactory<E>, stack: ItemStack?, prepare: (E) -> Unit = {}): ModelPose {
        val entity = createEntity(factory)
        prepare(entity)
        if (stack != null) entity.equipment[EquipmentSlots.MAIN_HAND] = stack
        val renderer = renderer(entity)
        return renderer.javaClass.getDeclaredField("pose").apply { isAccessible = true }.get(renderer) as ModelPose
    }

    private fun ModelPose.arms() = listOf("right_arm", "left_arm").map { this[it] }.flatMap { listOf(it.pitch, it.yaw, it.roll) }

    private fun <E : LivingEntity> EntitiesRenderer.arms(factory: EntityFactory<E>, item: String?, prepare: (E) -> Unit = {}): List<Any> = pose(factory, item?.let { stack(it) }, prepare).arms()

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

    fun `first person eating uses the active countdown after the stack refreshes`() {
        val context = EntityRendererTestUtil.createContext()
        val player = context.requireSession().player
        val apple = player.session.registries.item[minecraft("apple")]!!
        fun food(seconds: Float) = ItemStack(apple, components = ItemComponents(mapOf(
            minecraft("consumable") to mapOf("consume_seconds" to seconds, "animation" to "eat"),
        )))
        val first = food(1.6f)
        val replacement = food(3.0f)
        player.items.inventory[Hands.MAIN] = first
        player.itemUse.start(Hands.MAIN, first, 32)
        repeat(13) { player.itemUse.decrementRemaining() }
        player.items.inventory[Hands.MAIN] = replacement
        player.itemUse.refreshOrStop(player.items.inventory[Hands.MAIN])

        val actual = MMat4f()
        val pose = ArmRenderer::class.java.declaredMethods.single { it.name.startsWith("pose-") }.apply { isAccessible = true }
        pose.invoke(ArmRenderer(context), player, Hands.MAIN, replacement, actual._0, 1.0f, null, 0.0f, 0.2f, 0.5f)

        val expected = MMat4f().apply { HandTransforms.eat(this, 1.0f, 19.5f, 60, 0.2f) }
        for (row in 0..2) for (column in 0..3) assertEquals(actual[row, column], expected[row, column], 1.0e-5f)
    }

    fun `a pillager holds a crossbow with and without layers`() {
        val entities = create()
        val item = entities.session.registries.item[minecraft("crossbow")]!!
        val loaded = ItemStack(item, components = ItemComponents(mapOf(minecraft("charged_projectiles") to listOf(mapOf("item" to entities.session.registries.item.getId(entities.session.registries.item[minecraft("arrow")]!!))))))
        fun assertAngles(pose: ModelPose, rightYaw: Float, leftYaw: Float, rightPitch: Float, leftPitch: Float) {
            val head = pose["head"]
            val (right, left) = listOf(pose["right_arm"], pose["left_arm"])
            for ((actual, expected) in listOf(right.yaw to head.yaw + rightYaw, left.yaw to head.yaw + leftYaw, right.pitch to head.pitch + rightPitch, left.pitch to head.pitch + leftPitch)) assertEquals(actual, expected, 1.0e-5f)
        }
        val hold = entities.pose(Pillager, loaded)
        assertAngles(hold, -0.3f, 0.6f, -PI.toFloat() / 2 + 0.1f, -1.5f)
        assertTrue(hold["right_arm"].visible && hold["left_arm"].visible)
        assertFalse(hold["arms"].visible)
        assertEquals(entities.pose(Pillager, loaded) { it.set("MOB_FLAGS", 0x04.toByte()) }.arms(), hold.arms())
        assertEquals(entities.pose(Pillager, ItemStack(item)).arms(), hold.arms())
        val aggressive: (Pillager) -> Unit = { it.set("MOB_FLAGS", 0x04.toByte()) }
        assertEquals(entities.pose(Pillager, entities.stack("apple"), aggressive).arms(), entities.pose(Pillager, null, aggressive).arms())
        assertNotEquals(entities.pose(Pillager, entities.stack("stick"), aggressive).arms(), entities.pose(Pillager, null, aggressive).arms())

        val charge = entities.pose(Pillager, loaded) { it.set("PILLAGER_IS_CHARGING_CROSSBOW", true) }
        assertEquals(charge["right_arm"].yaw, -0.8f, 1.0e-5f)
        assertEquals(charge["right_arm"].pitch, -0.97079635f, 1.0e-5f)
        assertEquals(charge["left_arm"].yaw, 0.4f, 1.0e-5f)
    }

    fun `spellcasters pose alike with and without layers in the hand`() {
        val entities = create()
        for (item in listOf(null, "apple", "stick")) {
            for (factory in listOf(Evoker, Illusioner)) {
                val idle = entities.pose(factory, item?.let { entities.stack(it) })
                assertTrue(idle["arms"].visible)
                assertFalse(idle["right_arm"].visible)
                val casting = entities.pose(factory, item?.let { entities.stack(it) }) { it.set("SPELLCASTER_ILLAGER_SPELL", 1.toByte()) }
                assertFalse(casting["arms"].visible)
                assertEquals(listOf(casting["right_arm"].roll, casting["left_arm"].roll, casting["right_arm"].yaw, casting["left_arm"].yaw), listOf(3.0f * PI.toFloat() / 4.0f, -3.0f * PI.toFloat() / 4.0f, 0.0f, 0.0f))
            }
            val bow = entities.pose(Illusioner, item?.let { entities.stack(it) }) { it.set("MOB_FLAGS", 0x04.toByte()) }
            assertEquals(bow["right_arm"].yaw, bow["head"].yaw - 0.1f, 1.0e-5f)
            assertEquals(bow["left_arm"].yaw, bow["head"].yaw - 0.4f, 1.0e-5f)
            assertEquals(bow["left_arm"].roll, PI.toFloat() / 2.0f, 1.0e-5f)
        }
    }

    /** The number of vertex buffers [draw] uploads, none of them empty. */
    private fun EntitiesRenderer.uploads(draw: () -> Unit): Int {
        val system = context.system as DummyRenderSystem
        var uploads = 0
        system.onUpload = { buffer ->
            assertTrue(buffer.data.isNotEmpty(), "empty vertex buffer")
            uploads++
        }
        try {
            draw()
        } finally {
            system.onUpload = null
        }
        return uploads
    }

    private class Shelf(context: RenderContext, entity: BlockEntity) : MeshBlockEntityRenderer<BlockEntity>(entity, context) {
        override fun draw(system: BlockEntityRenderSystem) = Unit
        fun resolve(stack: ItemStack) = item("item", stack, DisplayPositions.FIXED)
    }

    fun `identical block entity items upload one mesh`() {
        val entities = create()
        val context = entities.context
        val state = entities.session.registries.block[minecraft("campfire")]!!.states.default
        val first = Shelf(context, CampfireBlockEntity(entities.session, BlockPosition(1, 0, 0), state))
        val second = Shelf(context, CampfireBlockEntity(entities.session, BlockPosition(2, 0, 0), state))
        try {
            val uploaded = entities.uploads {
                val one = first.resolve(entities.stack("diamond"))!!
                val two = second.resolve(entities.stack("diamond"))!!
                assertSame(two.mesh.buffer, one.mesh.buffer)
            }
            assertEquals(uploaded, 1)
        } finally {
            first.unload()
            second.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `identical fixed campfire items resolve their model once per frame`() {
        val entities = create()
        val context = entities.context
        val state = entities.session.registries.block[minecraft("campfire")]!!.states.default
        val first = Shelf(context, CampfireBlockEntity(entities.session, BlockPosition(1, 0, 0), state))
        val second = Shelf(context, CampfireBlockEntity(entities.session, BlockPosition(2, 0, 0), state))
        val node = context.models.item.models.definition(minecraft("diamond"))!!.model as ItemModelNode.Model
        val baked = node.baked!!
        val geometry = baked.geometry
        var resolutions = 0
        node.baked = BakedItemModel(baked.display, baked.guiLight, baked.particle, baked.id) {
            resolutions++
            geometry
        }
        try {
            first.resolve(entities.stack("diamond"))
            second.resolve(entities.stack("diamond"))
            assertEquals(resolutions, 1)

            BlockEntityRenderSystem.of(context).beginFrame()
            second.resolve(entities.stack("diamond"))
            assertEquals(resolutions, 2)
        } finally {
            first.unload()
            second.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `nothing is built for a blank layer`() {
        val entities = create()
        val campfire = entities.session.registries.block[minecraft("campfire")]!!.states.default
        val shelf = Shelf(entities.context, CampfireBlockEntity(entities.session, BlockPosition(0, 0, 0), campfire))
        for (item in listOf("apple", "stick", "bone")) {
            val stack = entities.stack(item)
            assertEquals(entities.uploads { assertNull(shelf.resolve(stack)) }, 0, "block entity $item")
            assertEquals(entities.uploads {
                val entity = entities.createEntity(ItemEntity)
                entity.data[ItemEntity.ITEM_DATA] = stack
                val feature = ItemFeature(entities.renderer(entity), stack, DisplayPositions.GROUND)
                repeat(2) { feature.update(Duration.ZERO); feature.prepare() }
                assertEquals(feature.hasLayers, item != "apple")
            }, 0, "item entity $item")
            assertEquals(entities.uploads {
                val frame = entities.createEntity(ItemFrame)
                frame.set("ITEM_FRAME_ITEM", stack)
                val renderer = entities.renderer(frame)
                val feature = ItemFrameRenderer::class.java.getDeclaredField("frameFeature").apply { isAccessible = true }.get(renderer) as DrawableEntityRenderFeature
                feature.draw()
            }, 0, "frame $item")
        }
    }

    fun `a head slot draws nothing for a blank layer`() {
        val entities = create()
        for (item in listOf("apple", "stick", "bone")) assertEquals(entities.uploads {
            val entity = entities.createEntity(Vindicator)
            entity.equipment[EquipmentSlots.HEAD] = entities.stack(item)
            val renderer = entities.renderer(entity)
            for (feature in renderer.features) if (feature is ItemFeature) feature.prepare()
        }, 0, item)
    }

    fun `a model of end cubes only uploads no empty buffer`() {
        val entities = create()
        val builder = BlockMeshBuilder(entities.context)
        builder.addEndCube(MMat4f().unsafe, EndCubeEffect.PORTAL)
        assertEquals(entities.uploads {
            val mesh = builder.bakeOrNull()!!
            mesh.load()
            mesh.draw()
            mesh.unload()
        }, 0)
    }
}
