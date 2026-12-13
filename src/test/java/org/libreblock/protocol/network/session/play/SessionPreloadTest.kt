/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class SessionPreloadTest {
    private val profiles = UnsafeUtil.UNSAFE.allocateInstance(SelectedProfiles::class.java) as SelectedProfiles
    private val version = Version("26.4", 778, 778, VersionTypes.RELEASE, lazy { error("unused") })
    private val registries = UnsafeUtil.UNSAFE.allocateInstance(Registries::class.java) as Registries

    private class Tracked(private val failLoad: Boolean = false) : AssetsManager {
        var loads = 0
        var unloads = 0
        override val loaded get() = loads > 0 && unloads == 0
        override fun get(path: ResourceLocation): InputStream = throw UnsupportedOperationException()
        override fun getOrNull(path: ResourceLocation): InputStream? = null
        override fun load(latch: AbstractLatch?) {
            loads++
            if (failLoad) throw IllegalStateException("broken pack")
        }

        override fun unload() {
            unloads++
        }

        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
    }

    private fun assets(tracked: Tracked) = SessionAssetsManager(AssetsManagerProperties(PackProperties(1))).apply { this += tracked }

    @Test
    fun `hands the loaded registries and assets to the session`() {
        val tracked = Tracked()
        val assets = assets(tracked)
        val preload = SessionPreload(profiles, version, { registries }, { assets }).start { it() }
        assertSame(registries, preload.registries())
        assertSame(assets, preload.assets())
        assertEquals(1, tracked.loads)
        preload.close()
        assertEquals(0, tracked.unloads)
    }

    @Test
    fun `unloads the assets no session took`() {
        val tracked = Tracked()
        val preload = SessionPreload(profiles, version, { registries }, { assets(tracked) }).start { it() }
        preload.close()
        preload.close()
        assertEquals(1, tracked.unloads)
        assertNull(preload.assets())
        assertNull(preload.registries())
    }

    @Test
    fun `closing while loading unloads once loaded`() {
        val tasks = mutableListOf<() -> Unit>()
        val tracked = Tracked()
        val preload = SessionPreload(profiles, version, { registries }, { assets(tracked) }).start { tasks += it }
        preload.close()
        assertEquals(0, tracked.unloads)
        assertNull(preload.assets())
        assertNull(preload.registries())
        tasks.forEach { it() }
        assertEquals(1, tracked.unloads)
    }

    @Test
    fun `leaves what failed to the session`() {
        val tracked = Tracked(failLoad = true)
        val preload = SessionPreload(profiles, version, { throw IllegalStateException("no registries") }, { assets(tracked) }).start { it() }
        assertNull(preload.registries())
        assertNull(preload.assets())
        assertEquals(1, tracked.unloads)
    }
}
