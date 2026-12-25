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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.TimeoutException

/** The registries are plain maps the packet thread clears and fills again, so an attach reads them only between two packets. */
@Test(groups = ["rendering"])
class SyncedEntityModelsTest {

    private fun Registries.replace(vararg names: String) {
        SyncedRegistryCollector().apply {
            addEntries(minecraft("cow_variant"), names.map { minecraft(it) to mapOf("asset_id" to "minecraft:entity/test/$it") })
        }.finish(this, TagManager(), KnownPackRepository.EMPTY, emptySet(), strict = false)
    }

    fun `an attach waits for the packet that replaces the registries`() {
        val context = EntityRendererTestUtil.createContext()
        val session = context.requireSession()
        val registries = Registries(version = IT.VERSION)
        session::registries.forceSet(registries)
        registries.replace("old")

        val replacing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        // not in the common pool: with two processors its only worker would be kept from the registration
        val packet = CompletableFuture.runAsync({
            session.ticker.exclusive {
                replacing.countDown()
                check(resume.await(30, SECONDS))
                registries.replace("first", "second")
            }
        }) { Thread(it, "Packet").start() }
        val read = CopyOnWriteArrayList<ResourceLocation>()
        try {
            check(replacing.await(30, SECONDS))
            val register = CompletableFuture.runAsync {
                context.models.synced.register {
                    read += it.cowVariants.map { variant -> variant.identifier }
                    emptyMap()
                }
            }
            assertThrows(TimeoutException::class.java) { register.get(300, MILLISECONDS) }
            assertEquals(read, emptyList<ResourceLocation>())
            resume.countDown()
            register.get(30, SECONDS)
        } finally {
            resume.countDown()
            packet.get(30, SECONDS)
        }
        assertEquals(read, listOf(minecraft("first"), minecraft("second")))
    }
}
