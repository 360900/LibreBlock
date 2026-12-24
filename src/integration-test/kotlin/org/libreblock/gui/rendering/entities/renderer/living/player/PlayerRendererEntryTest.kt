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

package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.ObserveUtil.observer
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.base.texture.skin.SkinLookup
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlin.time.TimeSource

@Test(groups = ["entities", "rendering"])
class PlayerRendererEntryTest {
    private val querySkin = PlayerRenderer::class.java.getDeclaredMethod("querySkin").apply { isAccessible = true }
    private val lookup = PlayerRenderer::class.java.getDeclaredField("lookup").apply { isAccessible = true }
    private val observers = DataObserver::class.java.getDeclaredField("observers").apply { isAccessible = true }

    private fun PlayerAdditional.observerCount() = observers[this::properties.observer].unsafeCast<List<*>>().size

    fun `renderer stops observing the previous list entry`() {
        val renderer = create().create(RemotePlayerEntity).unsafeCast<PlayerRenderer<RemotePlayerEntity>>()
        val textures = renderer.renderer.context.textures
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        textures::skins.forceSet(skins)
        val entity = renderer.entity
        val uuid = UUID(5L, 6L)
        entity.session.world.entities.add(null, uuid, entity)
        val tabList = entity.session.tabList

        val first = PlayerAdditional("John", properties = PlayerProperties())
        tabList.uuid[uuid] = first
        entity.forgetListEntry()
        querySkin(renderer)
        assertEquals(first.observerCount(), 1)

        val second = PlayerAdditional("John", properties = PlayerProperties())
        tabList.uuid[uuid] = second
        entity.forgetListEntry()
        querySkin(renderer)
        assertEquals(first.observerCount(), 0)
        assertEquals(second.observerCount(), 1)

        val current = lookup[renderer]
        assertNotNull(current)
        first.properties = null
        assertSame(lookup[renderer], current)
        second.properties = null
        assertNull(lookup[renderer])
    }

    /** The list entry outlives the renderers of a player: every respawn and every return into view creates a new one. */
    fun `an unloaded renderer stops observing the list entry`() {
        val renderer = create().create(RemotePlayerEntity).unsafeCast<PlayerRenderer<RemotePlayerEntity>>()
        val textures = renderer.renderer.context.textures
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        textures::skins.forceSet(skins)
        val entity = renderer.entity
        val uuid = UUID(7L, 8L)
        entity.session.world.entities.add(null, uuid, entity)
        val entry = PlayerAdditional("John", properties = PlayerProperties())
        entity.session.tabList.uuid[uuid] = entry
        entity.forgetListEntry()
        querySkin(renderer)
        assertEquals(entry.observerCount(), 1)

        renderer.unload()
        assertEquals(entry.observerCount(), 0)
    }

    /** A detached camera entity is drawn, from its first frame on and also when its skin changes the model. */
    fun `a body model is visible in the frame that creates it`() {
        val renderer = create().create(RemotePlayerEntity).unsafeCast<PlayerRenderer<RemotePlayerEntity>>()
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }[renderer.renderer.context.models.skeletal].unsafeCast<MutableMap<ResourceLocation, BakedSkeletalModel>>()
        for (name in arrayOf(PlayerRenderer.CODE_WIDE, PlayerRenderer.CODE_SLIM)) {
            baked[name] = BakedSkeletalModel(Mesh::class.java.allocate(), BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap())
        }
        PlayerRenderer::class.java.getDeclaredField("entry").apply { isAccessible = true }[renderer] = renderer.entity.resolveAdditional()

        fun frame(model: SkinModel) {
            val texture = object : DynamicTexture(model) { override val shaderId = 0 }
            lookup[renderer] = SkinLookup(null, CompletableFuture.completedFuture(PlayerSkin(texture, null, null, model, true)), false)
            renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
            renderer.update(TimeSource.Monotonic.markNow(), Duration.ZERO)
        }

        frame(SkinModel.WIDE)
        val wide = renderer.model!!
        assertTrue(wide.isVisible(), "the first frame draws no body")

        frame(SkinModel.SLIM)
        assertNotSame(renderer.model, wide)
        assertTrue(renderer.model!!.isVisible(), "the frame of a model change draws no body")

        renderer.updateVisibility(EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE)
        assertFalse(renderer.model!!.isVisible())
    }
}
