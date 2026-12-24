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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.Atlas
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** The hotbar, health, food, air and mount of another player who is the camera. */
@Test(groups = ["gui", "hud"])
class HotbarCameraPlayerTest {

    private class Hud(val session: PlaySession) {
        val gui: GUIRenderer = GuiRenderTestUtil.create(Vec2f(960.0f, 512.0f))
        val hotbar: HotbarElement
        val other: RemotePlayerEntity
        var quads: List<RecordingGuiConsumer.Quad> = emptyList()

        init {
            gui.context.session = session
            gui.context.textures.atlases = null
            gui.context::models.forceSet(ModelLoader(gui.context))
            gui.context::tints.forceSet(TintManager(gui.context))
            gui.context.camera = Camera(gui.context)
            HudSprites.register(gui.atlas)
            gui.atlas.load()
            separate()
            hotbar = HotbarElement(gui)
            val position = Vec3d(12.0, 64.0, 11.0)
            other = RemotePlayerEntity(session, session.registries.entityType[minecraft("player")]!!, EntityData(session), position, EntityRotation.EMPTY, PlayerAdditional("other"))
            other.init()
            session.world.entities.add(null, UUID(1, 9), other)
            set("LIVING_ENTITY_HEALTH", 20.0f)
        }

        /** The tests have no HUD sprites, so each name gets its own column of one dummy texture. */
        private fun separate() {
            val names = HudSprites::class.java.getDeclaredField("SPRITES").apply { isAccessible = true }.get(HudSprites) as Map<*, *>
            val texture = DummyTexture()
            val elements = names.keys.withIndex().associate { (index, name) -> name to AtlasElement(texture, Vec2f(index, 0), Vec2f(index + 1, 1), Vec2i(9, 9), null, null) }
            Atlas::class.java.getDeclaredField("elements").apply { isAccessible = true }.set(gui.atlas[HudSprites.ATLAS]!!, elements)
        }

        fun set(field: String, value: Any) {
            val index = generateSequence(session.registries) { it.parent }.firstNotNullOf { registries -> registries.entityDataIndexMap.entries.firstOrNull { field in it.key.names }?.value }
            other.data[index] = value
        }

        fun view(entity: Entity) = session.camera::entity.forceSet(DataObserver<Entity?>(entity))

        fun draw() {
            hotbar.tick()
            val recorder = RecordingGuiConsumer()
            hotbar.forceRender(Vec2f.EMPTY, recorder, null)
            quads = recorder.quads
        }

        fun sprites(name: String): List<RecordingGuiConsumer.Quad> {
            val sprite = HudSprites[gui, "hud/$name"]!!
            return quads.filter { it.texture === sprite.texture && it.uvStart == sprite.uvStart }
        }

        fun count(name: String) = sprites(name).size

        /** Hotbar cells with a damage bar. */
        fun damaged() = (0 until 9).filter { slot -> quads.any { it.start == Vec2f(HudSpec.itemX(960, slot) + 2, HudSpec.itemY(512) + 13) && it.end.x - it.start.x == 13.0f } }
    }

    private fun hud(gamemode: Gamemodes): Hud {
        val session = createSession()
        session.player.localGamemode = gamemode
        return Hud(session).apply { view(other) }
    }

    private fun sword(session: PlaySession) = ItemStack(session.registries.item[minecraft("diamond_sword")]!!, 1, components = ItemComponents(added = mapOf(minecraft("damage") to 700, minecraft("max_damage") to 1561)))

    fun `the main hand item is in the first, selected slot with full food and synchronized armour`() {
        val hud = hud(Gamemodes.SURVIVAL)
        val player = hud.session.player
        player.items.inventory.setItem(40, sword(hud.session))
        player.items.hotbar = 4
        player.healthCondition = HealthCondition(hp = 3.0f, hunger = 6, saturation = 0.0f)
        hud.other.equipment[EquipmentSlots.MAIN_HAND] = sword(hud.session)
        hud.other.attributes.getOrCreate(MinecraftAttributes.ARMOR).base = 20.9
        hud.set("LIVING_ENTITY_HEALTH", 7.0f)
        hud.set("PLAYER_ABSORPTION_HEARTS", 4.0f)

        hud.draw()
        assertEquals(hud.damaged(), listOf(0))
        assertEquals(hud.sprites("hotbar_selection").map { it.start.x }, listOf(HudSpec.selectionX(960, 0).toFloat()))
        assertEquals(hud.count("food_full"), 10)
        assertEquals(hud.count("food_empty"), 10)
        assertEquals(hud.count("armor_full"), 10)
        assertEquals(hud.count("heart/container"), 12)
        assertEquals(hud.count("heart/full"), 3)
        assertEquals(hud.count("heart/half"), 1)
        assertEquals(hud.count("heart/absorbing_full"), 2)

        hud.view(player)
        hud.draw()
        assertEquals(hud.damaged(), listOf(4))
        assertEquals(hud.sprites("hotbar_selection").map { it.start.x }, listOf(HudSpec.selectionX(960, 4).toFloat()))
        assertEquals(hud.count("food_full"), 3)
        assertEquals(hud.count("armor_full"), 0)
    }

    fun `the off hand is opposite the main arm of the viewed player`() {
        val hud = hud(Gamemodes.CREATIVE)
        hud.other.equipment[EquipmentSlots.OFF_HAND] = sword(hud.session)
        hud.set("PLAYER_SKIN_MAIN_HAND", 1.toByte())
        hud.draw()
        assertEquals(hud.count("hotbar_offhand_left"), 1)
        hud.set("PLAYER_SKIN_MAIN_HAND", 0.toByte())
        hud.draw()
        assertEquals(hud.count("hotbar_offhand_right"), 1)
        assertEquals(hud.count("hotbar_offhand_left"), 0)
    }

    fun `heart and food looks follow the freeze time and effects of the viewed player`() {
        val hud = hud(Gamemodes.ADVENTURE)
        val effects = hud.session.registries.statusEffect
        for (effect in listOf("poison", "hunger")) hud.session.player.effects += StatusEffectInstance(effects[minecraft(effect)]!!, 0, 100.ticks)
        hud.draw()
        assertEquals(hud.count("heart/full"), 10)
        assertEquals(hud.count("food_full"), 10)

        hud.set("ENTITY_TICKS_FROZEN", 140)
        hud.draw()
        assertEquals(hud.count("heart/frozen_full"), 10)

        for (effect in listOf("poison", "hunger")) hud.other.effects += StatusEffectInstance(effects[minecraft(effect)]!!, 0, 100.ticks)
        hud.draw()
        assertEquals(hud.count("heart/poisoned_full"), 10)
        assertEquals(hud.count("food_full_hunger"), 10)
    }

    fun `air is the synchronized air of the viewed player`() {
        val hud = hud(Gamemodes.SURVIVAL)
        hud.draw()
        assertEquals(hud.count("air"), 0)
        hud.set("ENTITY_AIR_SUPPLY", 150)
        hud.draw()
        assertEquals(hud.count("air"), 5)
        hud.view(hud.session.player)
        hud.draw()
        assertEquals(hud.count("air"), 0)
    }

    private fun Hud.mount() {
        val horse = session.registries.entityType[minecraft("horse")]!!.build(session, Vec3d(12.0, 63.0, 11.0), EntityRotation.EMPTY, null, UUID(1, 10))!!
        horse.init()
        session.world.entities.add(null, UUID(1, 10), horse)
        other.attachment.vehicle = horse
    }

    fun `a spectator sees only the mount hearts`() {
        val hud = hud(Gamemodes.SPECTATOR)
        hud.other.equipment[EquipmentSlots.MAIN_HAND] = sword(hud.session)
        hud.draw()
        assertEquals(hud.count("heart/vehicle_container"), 0)
        hud.mount()
        hud.draw()
        assertTrue(hud.count("heart/vehicle_container") > 0)
        for (name in listOf("hotbar", "hotbar_selection", "heart/container", "food_empty", "armor_empty")) assertEquals(hud.count(name), 0, name)
        assertEquals(hud.damaged(), emptyList<Int>())
    }

    fun `creative shows hotbar and mount hearts, survival replaces the food by them`() {
        val creative = hud(Gamemodes.CREATIVE).apply { mount(); draw() }
        assertTrue(creative.count("heart/vehicle_container") > 0)
        assertEquals(creative.count("hotbar"), 1)
        for (name in listOf("heart/container", "food_empty")) assertEquals(creative.count(name), 0, name)

        val survival = hud(Gamemodes.SURVIVAL).apply { mount(); draw() }
        assertTrue(survival.count("heart/vehicle_container") > 0)
        assertEquals(survival.count("heart/container"), 10)
        assertEquals(survival.count("food_empty"), 0)
    }

    fun `the heart memory is kept when the camera changes`() {
        val hud = hud(Gamemodes.SURVIVAL)
        hud.session.player.healthCondition = HealthCondition(hp = 40.0f)
        hud.view(hud.session.player)
        hud.draw()
        assertEquals(hud.count("heart/container"), 20)

        hud.set("LIVING_ENTITY_HEALTH", 10.0f)
        hud.view(hud.other)
        hud.draw()
        assertEquals(hud.count("heart/container"), 20)
        assertEquals(hud.count("heart/full"), 5)
        Thread.sleep(1100)
        hud.draw()
        assertEquals(hud.count("heart/container"), 10)
    }

    fun `a health loss after a damage event of the viewed player blinks`() {
        val hud = hud(Gamemodes.SURVIVAL)
        hud.draw()
        hud.other.onDamageEvent()
        hud.set("LIVING_ENTITY_HEALTH", 10.0f)
        val blinks = (0 until 20).count { hud.draw(); hud.count("heart/container_blinking") > 0 }
        assertTrue(blinks > 0)

        hud.set("LIVING_ENTITY_HEALTH", 8.0f)
        hud.other.damageCooldown = 0
        repeat(20) { hud.draw() }
        hud.set("LIVING_ENTITY_HEALTH", 6.0f)
        assertEquals((0 until 20).count { hud.draw(); hud.count("heart/container_blinking") > 0 }, 0)
    }
}
