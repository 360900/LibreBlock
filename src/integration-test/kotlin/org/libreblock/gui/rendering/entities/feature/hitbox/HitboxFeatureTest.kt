/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.hitbox

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.renderer.decoration.FishingBobberRenderer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import kotlin.time.Duration
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.*
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds

@Test(groups = ["entities", "rendering"])
class HitboxFeatureTest {
    private val MESH = MeshedFeature::class.java.getFieldOrNull("mesh")!!.field

    val HitboxFeature.mesh: Mesh?
        get() {
            enqueueUnload()
            renderer.renderer.queue.work()
            return MESH[this]
        }

    private fun create(entity: EntityFactory<*>, width: Float = 1.0f, height: Float = 1.0f): HitboxFeature {
        val renderer = create().create(entity, width, height)
        renderer::hitbox.forceSet(null) // remove
        renderer.entity.draw()
        renderer.renderer.context::input.forceSet(InputManager(renderer.renderer.context))
        renderer.renderer.features.hitbox.init() // register listeners

        return HitboxFeature(renderer)
    }

    fun `create simple hitbox`() {
        val hitbox = create(RemotePlayerEntity)
        hitbox.update(0.0.seconds)
        assertNotNull(hitbox.mesh)
    }

    @Test(enabled = false) // the hitbox is not unloaded anymore if the entity goes dark
    fun `unload if entity is invisible`() {
        val hitbox = create(RemotePlayerEntity)
        hitbox.update(0.0.seconds)
        hitbox.renderer.entity.setInvisible(true)
        hitbox.update(0.0.seconds)
        assertNull(hitbox.mesh)
    }

    fun `entity is invisible but invisibles are shown`() {
        val hitbox = create(RemotePlayerEntity)
        hitbox.update(0.0.seconds)
        hitbox.renderer.entity.setInvisible(true)
        hitbox.renderer.renderer.profile.features.hitbox.showInvisible = true
        hitbox.update(0.0.seconds)
        assertNotNull(hitbox.mesh)
    }

    fun `profile disabled`() {
        val hitbox = create(RemotePlayerEntity)
        hitbox.renderer.renderer.profile.features.hitbox.enabled = false
        hitbox.update(0.0.seconds)
        assertNull(hitbox.mesh)
    }

    fun `don't update hitbox if unchanged`() {
        val hitbox = create(RemotePlayerEntity)
        hitbox.update(1.0.seconds)
        val mesh = hitbox.mesh
        hitbox.update(1.0.seconds)
        assertSame(mesh, hitbox.mesh)
    }

    fun `update hitbox if entity moved`() {
        val hitbox = create(RemotePlayerEntity)
        hitbox.update(0.0.seconds)
        val mesh = hitbox.mesh
        hitbox.renderer.entity.physics.forceMove(Vec3d(0.5))
        hitbox.renderer.entity.draw()
        hitbox.update(1.0.seconds)
        assertNotSame(mesh, hitbox.mesh)
    }

    /** Another player's view arrow follows its head yaw, not its body yaw. */
    fun `view arrow of another player follows its head`() {
        val hitbox = create(RemotePlayerEntity)
        val player = hitbox.renderer.entity as PlayerEntity
        hitbox.update(0.0.seconds)
        val mesh = hitbox.mesh
        player.setHeadRotation(90.0f)
        player.oldHeadYaw = 90.0f
        player.draw()
        hitbox.update(1.0.seconds)
        assertNotSame(mesh, hitbox.mesh)
        assertEquals(HitboxFeature::class.java.getDeclaredField("rotation").apply { isAccessible = true }.get(hitbox), EntityRotation(90.0f, player.renderInfo.rotation.pitch))
    }

    fun `update hitbox of a still player after a scale change`() {
        val hitbox = create(RemotePlayerEntity)
        val player = hitbox.renderer.entity as PlayerEntity
        hitbox.update(0.0.seconds)
        val mesh = hitbox.mesh
        val height = player.physics.aabb!!.let { it.max.y - it.min.y }
        player.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        player.tick()
        assertEquals(player.physics.aabb!!.let { it.max.y - it.min.y }, height * 2.0, 1.0E-6)
        player.draw()
        hitbox.update(1.0.seconds)
        assertNotSame(mesh, hitbox.mesh)
    }

    fun `a display's flat box still gets a hitbox`() {
        val hitbox = create(TextDisplayEntity, 0.0f, 0.0f)
        val entity = hitbox.renderer.entity
        assertEquals(entity.physics.aabb, AABB(entity.physics.position, entity.physics.position))
        hitbox.update(0.0.seconds)
        assertNotNull(hitbox.mesh)
    }

    fun `a marker armor stand's flat box still gets a hitbox`() {
        val hitbox = create(ArmorStand)
        val stand = hitbox.renderer.entity as ArmorStand
        stand.data[ArmorStand.FLAGS_DATA] = 0x10
        assertTrue(stand.isMarker)
        assertEquals(stand.physics.aabb, AABB(stand.physics.position, stand.physics.position))
        stand.draw()
        hitbox.update(0.0.seconds)
        assertNotNull(hitbox.mesh)
    }

    // TODO: velocity, correct size, direction, (eye height), lazy
    // TODO: visibility, interpolation

    /** Hitboxes are gizmos and clip at the near plane, the fishing line is a world line that does not; both share one line program, so each draw sets it. */
    fun `hitbox, fishing line and hitbox each set near-plane clipping`() {
        val hitbox = create(RemotePlayerEntity)
        val entities = hitbox.renderer.renderer
        entities.context::thread.forceSet(Thread.currentThread())
        entities.context::window.forceSet(DummyWindow(entities.context))
        hitbox.update(0.0.seconds)
        assertNotNull(hitbox.mesh)
        hitbox.prepare()

        val bobber = entities.session.registries.entityType[minecraft("fishing_bobber")]!!.build(entities.session, Vec3d(1.0, 64.0, 0.0), EntityRotation.EMPTY, null, null) as FishingBobber
        bobber.init()
        val line = FishingBobberRenderer(entities, bobber).features.filterIsInstance<FishingBobberRenderer.LineFeature>().single()
        line.points = listOf(Vec3d(0.0, 64.0, 0.0), Vec3d(1.0, 64.0, 0.0))
        line.update(Duration.ZERO)
        line.prepare()

        val shader = entities.features.hitbox.shader
        val native = shader.native as DummyNativeShader
        hitbox.draw()
        assertEquals(native.booleans["uClip"], true)
        line.draw()
        assertEquals(native.booleans["uClip"], false)
        assertFalse(shader.clip)
        hitbox.draw()
        assertEquals(native.booleans["uClip"], true)
        assertTrue(shader.clip)
    }
}
