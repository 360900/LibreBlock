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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.ObserveUtil.observer
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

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
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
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
}
