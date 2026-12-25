/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.storage

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.config.profile.test.TestProfile
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.annotations.Test

@Test(groups = ["profiles"], singleThreaded = true)
class ProfileIOManagerTest {

    fun `the thread waits until something changes instead of looking every 50 ms`() {
        val observe = ProfileIOManager::class.java.getDeclaredMethod("observe").apply { isAccessible = true }
        val notify = ProfileIOManager::class.java.getDeclaredField("notify").apply { isAccessible = true }.get(ProfileIOManager) as AbstractLatch
        val thread = Thread { observe.invoke(ProfileIOManager) }.apply { isDaemon = true; start() }
        val end = System.nanoTime() + 5_000_000_000L
        while (thread.state != Thread.State.WAITING && System.nanoTime() < end) Thread.sleep(1)
        assertEquals(thread.state, Thread.State.WAITING)
        notify.countUp()
        thread.join(5000)
        assertFalse(thread.isAlive)
    }

    companion object {
        private val SAVE = ProfileIOManager::class.java.getFieldOrNull("save")!!

        fun ProfileIOManager.isSaveQueued(storage: FileStorage): Boolean {
            val queue = SAVE.get(ProfileIOManager).unsafeCast<MutableSet<FileStorage>>()
            storage.invalid = false
            return queue.remove(storage)
        }

        fun TestProfile.isSaveQueued(): Boolean {
            return ProfileIOManager.isSaveQueued(this.storage.unsafeCast())
        }
    }
}
