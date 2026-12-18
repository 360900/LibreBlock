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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.SpawnerEntity
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.registries.entities.FireImmunity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.flame.FlameRegister
import org.libreblock.gui.rendering.entities.renderer.DummyEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.particle.types.ItemPickupParticle
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** rendering/entity-flames: the gate, display-only fire, spawner display mobs, pickup animations and render offsets. */
@Test(groups = ["entities"])
class EntityFlamesWorldTest {

    private fun PlaySession.spawn(name: String, fireImmune: Boolean = false): Entity {
        var type = registries.entityType[minecraft(name)]!!
        if (fireImmune) type = type.copy(fireImmunity = FireImmunity.IMMUNE)
        return type.build(this, Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!.apply { init() }
    }

    private fun Entity.onFire() {
        data[Entity.FLAGS_DATA] = (data.get(Entity.FLAGS_DATA, 0x00) or 0x01).toByte()
    }

    private fun quads(entity: Entity): Int {
        val box = EntityFlames.box(entity)
        return EntityFlames.count(EntityFlames.height(box.x, box.y))
    }

    fun `invisible burning zombie gets the full flame`() {
        val zombie = createSession().spawn("zombie")
        zombie.onFire()
        zombie.setInvisible(true)
        assertTrue(EntityLight.flame(zombie))
        assertEquals(EntityFlames.count(EntityFlames.height(0.6f, 1.95f)), 6)
    }

    fun `invisible entity is still run and only submits its flame`() {
        val entities = EntityRendererTestUtil.create()
        val zombie = entities.session.spawn("zombie")
        val renderer = DummyEntityRenderer(entities, zombie)
        assertTrue(renderer.flame in renderer.features)
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        assertFalse(renderer.isHidden())
        zombie.setInvisible(true)
        assertTrue(renderer.isVisible())
        assertTrue(renderer.isHidden())
        assertFalse(EntityRendererTestUtil.create().create(RemotePlayerEntity).apply { entity.setInvisible(true) }.isHidden())
    }

    fun `invisibility is tested against the local player while spectating a mob`() {
        val entities = EntityRendererTestUtil.create()
        val zombie = entities.session.spawn("zombie")
        val renderer = DummyEntityRenderer(entities, zombie)
        zombie.setInvisible(true)
        entities.session.player.testEntryGamemode(Gamemodes.SPECTATOR)
        entities.session.camera.entity = entities.session.spawn("pig")
        assertFalse(renderer.isHidden())
    }

    fun `spectator and falling block get no flame`() {
        val session = createSession()
        val player = session.player
        player.burningTime = 100
        assertTrue(EntityLight.flame(player))
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        assertFalse(EntityLight.flame(player))

        val block = session.spawn("falling_block")
        block.onFire()
        assertFalse(EntityLight.flame(block))
    }

    fun `display-only fire follows the shared bit and fire immunity`() {
        val session = createSession()
        val zombie = session.spawn("zombie")
        zombie.onFire()
        assertTrue(EntityLight.flame(zombie))
        val piglin = session.spawn("zombified_piglin", fireImmune = true)
        piglin.onFire()
        assertFalse(EntityLight.flame(piglin))
    }

    fun `item display has no quads`() {
        val display = createSession().spawn("item_display")
        display.onFire()
        assertEquals(EntityFlames.box(display), Vec2f.EMPTY)
        assertEquals(quads(display), 0)
    }

    fun `spawner display mob burns from its spawn data fire`() {
        val burning = mapOf<String, Any>("id" to "minecraft:zombie", "Fire" to 100.toShort())
        assertEquals(SpawnerEntity.fire(burning), 100)
        val zombie = createSession().spawn("zombie")
        zombie.burningTime = SpawnerEntity.fire(burning)!!
        assertTrue(EntityLight.flame(zombie))

        assertNull(SpawnerEntity.fire(mapOf<String, Any>("id" to "minecraft:zombie", "HasVisualFire" to 1.toByte())))
        assertNull(SpawnerEntity.fire(mapOf<String, Any>("id" to "minecraft:zombie", "Fire" to (-1).toShort())))
        assertFalse(EntityLight.flame(createSession().spawn("zombie")))
    }

    fun `pickup animation keeps the fire flag of its start`() {
        val session = createSession()
        val item = session.spawn("item")
        item.onFire()
        val burning = ItemPickupParticle(session, item, session.player)
        assertTrue(burning.burning)
        item.data[Entity.FLAGS_DATA] = 0.toByte()
        assertTrue(burning.burning)
        assertFalse(ItemPickupParticle(session, item, session.player).burning)
    }

    fun `flames of one frame are batched in submission order with their own tint`() {
        val renderer = EntityRendererTestUtil.create()
        val register = renderer.features.flame
        FlameRegister::class.java.getDeclaredField("sprites").apply { isAccessible = true }.set(register, listOf(DummyTexture(), DummyTexture()))
        register.update()
        register.submit(MMat4f().apply { translateAssign(1.0f, 0.0f, 0.0f) }.unsafe, RGBColor(0x112233), 1)
        register.submit(MMat4f().apply { translateAssign(5.0f, 0.0f, 0.0f) }.unsafe, RGBColor(0x445566), 2)
        register.commit(EntityDrawer(renderer))
        val mesh = FlameRegister::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(register) as Mesh
        val data = (mesh.buffer as DummyVertexBuffer).data
        val stride = FlameRegister.FlameMeshStruct.floats
        assertEquals(12 * stride, data.size)
        assertEquals(0.5f, data[0], 1.0E-5f)
        assertEquals(4.5f, data[4 * stride], 1.0E-5f)
        assertEquals(0x112233, data[5].toRawBits())
        assertEquals(0x445566, data[4 * stride + 5].toRawBits())
    }

    fun `crouching player flame origin is lowered by the crouch offset`() {
        val renderer = EntityRendererTestUtil.create().create(RemotePlayerEntity) as AvatarRenderer<*>
        assertEquals(renderer.renderOffset, Vec3f.EMPTY)
        renderer.state.crouching = true
        assertEquals(renderer.renderOffset, Vec3f(0.0f, -0.125f, 0.0f))
        assertEquals(renderer.shadowOffset, Vec3f.EMPTY)
    }
}
