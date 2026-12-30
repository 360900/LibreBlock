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
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.renderer.decoration.PaintingRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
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

    private fun name(path: String) = libreblock("entity_model/test/$path")

    private fun context(): RenderContext = EntityRendererTestUtil.createContext().apply { prepare(emptyMap(), emptyMap()) }

    private fun paintings(code: SessionModels) = SessionModels::class.java.getDeclaredField("paintings").apply { isAccessible = true }.get(code) as Map<*, *>

    private fun registries(vararg paintings: String) = Registries(version = IT.VERSION).apply { for (painting in paintings) motif.add(null, Motif(libreblock(painting), 1, 1)) }

    /** The packet found its session drawn, and the next one took its place before it read anything. */
    fun `a packet of the last session does not fill the caches of the next one`() {
        val context = context()
        val last = context.requireSession()
        last::registries.forceSet(registries("last"))
        val loader = context.models
        PaintingRenderer.FACTORY.register(loader)
        loader.unload()

        val next = SessionTestUtil.createSession()
        next::registries.forceSet(registries("next"))
        context.session = next
        PaintingRenderer.FACTORY.register(loader)
        val read = ArrayList<Registries>()
        loader.synced.register { read += it; emptyMap() }

        context.session = last
        loader.synced.update(last)
        context.session = next
        context.queue.work()
        assertEquals(read, listOf(next.registries))
        assertEquals(paintings(loader.code).keys, setOf(Motif(libreblock("next"), 1, 1)))
    }

    /** The same session can be drawn again after it was detached. */
    fun `a packet from before a detach adds nothing to the next load of its session`() {
        val context = context()
        val session = context.requireSession()
        val loader = context.models
        var names = listOf("first")
        val models = { _: Registries -> names.associate { name(it) to BlockEntityModels.CHEST_SINGLE } }
        loader.synced.register(models)
        names = listOf("late")
        loader.synced.update(session)

        loader.unload()
        names = listOf("again")
        loader.synced.register(models)
        context.queue.work()
        loader.synced.commit()
        assertEquals(loader.code.definitions.keys, setOf(name("again")))
        assertNull(loader.skeletal[name("late")])
    }

    fun `a new configuration replaces the models of the one before`() {
        val context = context()
        val session = context.requireSession()
        val loader = context.models
        var names = listOf("kept", "shared", "0")
        loader.synced.register { names.associate { name(it) to BlockEntityModels.CHEST_SINGLE } }
        EntityModels.register(loader, name("shared"), BlockEntityModels.CHEST_SINGLE)
        PaintingRenderer.FACTORY.register(loader)
        loader.skeletal.load(null)
        context.upload()
        loader.skeletal.bake(null)
        loader.skeletal.upload()
        loader.synced.commit()

        for (round in 1..20) {
            val previous = loader.skeletal[name("${round - 1}")]!!
            names = listOf("kept", "$round")
            session::registries.forceSet(registries("painting_$round"))
            loader.synced.update(session)
            context.queue.work()
            assertEquals(previous.mesh.state, MeshStates.UNLOADED)
            val painting = loader.code.painting(Motif(libreblock("painting_$round"), 1, 1)).names
            assertEquals(loader.code.definitions.keys, setOf(name("kept"), name("shared"), name("$round")) + painting)
            for (model in loader.code.definitions.keys) assertNotNull(loader.skeletal[model], model.toString())
            assertNull(loader.skeletal[name("${round - 1}")])
            assertEquals(paintings(loader.code).size, 1)
        }
    }

    /** The names of the two images only differ in the character that separates a folder. */
    fun `a painting gets the image of the new configuration`() {
        val context = context()
        val session = context.requireSession()
        val loader = context.models
        fun motif(image: String) = Motif(libreblock("blue"), 1, 1, ResourceLocation("pack", image))
        fun configure(image: String) = session::registries.forceSet(Registries(version = IT.VERSION).apply { motif.add(null, motif(image)) })
        fun name(image: String) = loader.code.painting(motif(image)).names.single()

        configure("gallery/blue")
        PaintingRenderer.FACTORY.register(loader)
        loader.skeletal.load(null)
        context.upload()
        loader.skeletal.bake(null)
        loader.skeletal.upload()
        loader.synced.commit()

        var previous = loader.skeletal[name("gallery/blue")]!!
        for (image in listOf("gallery.blue", "gallery/blue", "gallery.blue")) {
            configure(image)
            loader.synced.update(session)
            context.queue.work()
            val model = loader.skeletal[name(image)]!!
            assertNotSame(model, previous)
            assertEquals(previous.mesh.state, MeshStates.UNLOADED)
            assertEquals(model.mesh.state, MeshStates.LOADED)
            assertEquals(loader.code.definitions.keys, setOf(name(image)))
            val cell = loader.code.definitions[name(image)]!!.parts[EntityMesh.ROOT]!!.children[PaintingRenderer.cell(0, 0)]!!
            assertEquals(cell.cubes.first().texture, ResourceLocation("pack", "painting/$image"))
            previous = model
        }
    }

    fun `no two textures of a model share a name`() {
        val names = listOf(
            EntityModels.name("pig", "pig/cold"),
            EntityModels.name("pig", "pig.cold"),
            EntityModels.name("pig", ResourceLocation("pig", "cold")),
            EntityModels.name("pig", ResourceLocation("pig", "a/cold")),
            EntityModels.name("pig", ResourceLocation("pig", "a.cold")),
            EntityModels.name("pig", ResourceLocation("pig.a", "cold")),
        )
        assertEquals(names.toSet().size, names.size)
        val equipment = listOf(ResourceLocation("a.b", "c"), ResourceLocation("a", "b.c"), ResourceLocation("a", "b/c")).map { MountEquipment.name("horse", "horse_body", it) }
        assertEquals(equipment.toSet().size, equipment.size)
    }

    /** The registries change once more before the models of the attach are complete. */
    fun `a configuration during the attach replaces what the attach loaded`() {
        val context = context()
        val session = context.requireSession()
        context.session = null
        context.preparing = session
        val loader = context.models
        var names = listOf("kept", "old")
        loader.synced.register { names.associate { name(it) to BlockEntityModels.CHEST_SINGLE } }
        loader.skeletal.load(null)
        context.upload()
        loader.skeletal.bake(null)
        loader.skeletal.upload()
        names = listOf("kept", "new")
        loader.synced.update(session)
        context.queue.work()
        assertNotNull(loader.skeletal[name("old")])
        assertNull(loader.skeletal[name("new")])

        context.preparing = null
        context.session = session
        loader.synced.commit()
        assertEquals(loader.code.definitions.keys, setOf(name("kept"), name("new")))
        assertNull(loader.skeletal[name("old")])
        assertNotNull(loader.skeletal[name("new")])
    }
}
