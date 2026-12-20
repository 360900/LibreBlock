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

package org.libreblock.gui.rendering.entities.portrait

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.camera.view.person.ThirdPersonView
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** other/gaps-14 statement 20: a portrait's tags come from its own render state under the normal name rules. */
@Test(groups = ["entities", "rendering"])
class PortraitNameTagTest {

    private fun EntitiesRenderer.portrait(entity: Entity): EntityRenderer<*> {
        val renderer = renderers.create(entity)!!
        renderer.portrait = EntityPortrait.Pose(0.0f, 0.0f, 0.0f)
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.update(now())
        return renderer
    }

    fun `a mount with a visible custom name shows its name without a world renderer`() {
        val entities = EntityRendererTestUtil.create()
        val horse = entities.createEntity(Horse)
        horse.data[Entity.CUSTOM_NAME_DATA] = ChatComponent.of("Pepper")
        horse.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = true
        assertNull(horse.renderer)

        val renderer = entities.portrait(horse)
        assertEquals(renderer.name.text?.message, "Pepper")
    }

    fun `the local player as the camera entity shows no tag in its portrait even with its own name shown in the world`() {
        val entities = EntityRendererTestUtil.create()
        val player = entities.session.player
        entities.session.camera.entity = player
        entities.context.camera.view::view.forceSet(DataObserver(ThirdPersonView(entities.context.camera, true)))
        entities.profile.features.name.local = true

        val renderer = entities.renderers.create(player)!!
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.name.extract()
        assertNotNull(renderer.name.text)

        renderer.portrait = EntityPortrait.Pose(0.0f, 0.0f, 0.0f)
        renderer.name.extract()
        assertNull(renderer.name.text)
    }

    fun `portrait offhand compass adds the left hand context to its seed`() {
        val entities = EntityRendererTestUtil.create()
        val session = entities.session
        session.world.time = WorldTime()
        val zombie = entities.createEntity(Zombie).apply { _id = 1 }
        val compass = minecraft("compass")
        zombie.equipment[EquipmentSlots.OFF_HAND] = ItemStack(session.registries.item[compass]!!)
        val assets = MemoryAssetsManager().apply {
            push(minecraft("items/compass.json"), """
                {"model":{"type":"minecraft:range_dispatch","property":"minecraft:compass","target":"none",
                "entries":[{"threshold":0.5,"model":{"type":"minecraft:empty"}}]}}
            """.trimIndent())
        }
        val context = entities.context
        context.textures.loadDefaultTextures()
        val missing = context.textures.debugTexture.apply { renderData = DummyTextureRenderData }
        context.models.item.models.apply { load(assets, session.registries); bake() }
        val quads = EntityPortrait(entities, zombie).quads(EntityPortrait.Pose(0.0f, 0.0f, 0.0f))
        assertTrue(quads.any { it.texture == missing }, "seed 2 selects the fallback; seed 1 selects the empty model")
    }
}
