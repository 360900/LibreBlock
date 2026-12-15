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

package org.libreblock.protocol.packets.s2c.play.entity

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.modding.event.events.CollectItemAnimationEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.varInt
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*
import kotlin.math.PI

/** The take-item packet of other/gaps-7 Part 4: entity 5 holds 10 stone, collector 1 is the local player. */
@Test(groups = ["protocol"])
class TakeItemTest {
    private val position = Vec3d(3.0, 64.0, 4.0)

    private class Draws(vararg val values: Float) : Random() {
        var index = 0
        override fun nextFloat() = values[index++]
    }

    private class Setup(val session: PlaySession, val audio: LevelEventTestUtil.Audio, val animations: MutableList<Entity>)

    private fun item(session: PlaySession, bobOffset: Float?): ItemEntity {
        val type = session.registries.entityType[ItemEntity]!!
        return if (bobOffset == null) ItemEntity(session, type, EntityData(session), position, EntityRotation.EMPTY)
        else ItemEntity(session, type, EntityData(session), position, EntityRotation.EMPTY, bobOffset)
    }

    private fun freshItem(session: PlaySession): ItemEntity =
        session.registries.entityType[ItemEntity]!!.build(session, position, EntityRotation.EMPTY, EntityData(session), null) as ItemEntity

    private fun setup(u1: Float = 0.75f, u2: Float = 0.25f, type: String? = null, bobOffset: Float? = null): Setup {
        val session = LevelEventTestUtil.session()
        val (_, audio) = LevelEventTestUtil.setup(session)
        session::random.forceSet(Draws(u1, u2))
        session.world.entities.add(1, null, session.player)
        val entity = if (type == null) {
            item(session, bobOffset).apply {
                init()
                data[ItemEntity.ITEM_DATA] = ItemStack(session.registries.item[minecraft("stone")]!!, 10)
            }
        } else {
            session.registries.entityType[minecraft(type)]!!.build(session, position, EntityRotation.EMPTY, EntityData(session), null)!!.apply { init() }
        }
        session.world.entities.add(5, UUID.randomUUID(), entity)
        val animations = mutableListOf<Entity>()
        session.events.listen<CollectItemAnimationEvent> { animations += it.collectedEntity }
        return Setup(session, audio, animations)
    }

    private fun Setup.take(item: Int, collector: Int, amount: Int) = read(session, "${varInt(item)} ${varInt(collector)} ${varInt(amount)}", ::EntityCollectS2CP).handle(session)
    private val Setup.item get() = session.world.entities[5] as ItemEntity?

    fun `pickup sound, animation of the full stack and a shrunk item`() = setup().run {
        take(5, 1, 3)
        val sound = audio.played.single()
        assertEquals(sound.sound, minecraft("entity.item.pickup"))
        assertEquals(sound.position, position)
        assertEquals(sound.category, SoundCategories.PLAYER)
        assertEquals(sound.volume, 0.2f)
        assertEquals(sound.pitch, 2.7f, 1.0e-6f)
        assertEquals(sound.delay, 0)
        assertEquals((animations.single() as ItemEntity).stack?.count, 10)
        assertEquals(item!!.stack?.count, 7)
    }

    fun `copy preserves the bob phase and new items draw random phases`() = setup(bobOffset = 1.25f).run {
        val source = item!!
        source.age = 17
        val copied = source.copy()
        assertEquals(copied.bobOffset, 1.25f)
        assertEquals(copied.bobOffset, source.bobOffset)
        assertEquals(copied.age, source.age)

        val fresh = List(4) { freshItem(session).apply { init() } }
        for (entity in fresh) assertTrue(entity.bobOffset >= 0.0f && entity.bobOffset < (2 * PI).toFloat())

        val seeded = freshItem(session).apply { init() }
        val draws = Draws(0.25f)
        seeded.random = draws
        val expected = 0.25f * (2 * PI).toFloat()
        assertEquals(seeded.bobOffset, expected, 0.0f)
        assertEquals(draws.index, 1)
        assertEquals(seeded.bobOffset, expected, 0.0f)
        assertEquals(draws.index, 1)

        val preservedDraws = Draws()
        val preserved = seeded.copy().apply { random = preservedDraws }
        assertEquals(preserved.bobOffset, expected, 0.0f)
        assertEquals(preservedDraws.index, 0)
    }

    fun `pickup animation preserves the collected item bob phase`() = setup(bobOffset = 1.25f).run {
        val source = item!!
        source.age = 17
        take(5, 1, 3)
        val animated = animations.single() as ItemEntity
        assertEquals(animated.bobOffset, 1.25f)
        assertEquals(animated.bobOffset, source.bobOffset)
        assertEquals(animated.age, source.age)
    }

    fun `pickup animation preserves a production item's seeded bob phase`() = setup().run {
        session.world.entities.remove(5)
        val source = freshItem(session).apply {
            random = Draws(0.25f)
            init()
            data[ItemEntity.ITEM_DATA] = ItemStack(session.registries.item[minecraft("stone")]!!, 10)
        }
        val expected = 0.25f * (2 * PI).toFloat()
        assertEquals(source.bobOffset, expected, 0.0f)
        source.age = 17
        session.world.entities.add(5, UUID.randomUUID(), source)
        take(5, 1, 3)
        val animated = animations.single() as ItemEntity
        assertEquals(animated.bobOffset, expected, 0.0f)
        assertEquals(animated.bobOffset, source.bobOffset)
        assertEquals(animated.age, source.age)
        assertEquals(item!!.stack?.count, 7)
    }

    fun `pickup pitch below one`() = setup(0.1f, 0.6f).run {
        take(5, 1, 3)
        assertEquals(audio.played.single().pitch, 1.3f, 1.0e-6f)
    }

    fun `emptied items are removed`() {
        setup().run { take(5, 1, 10); assertNull(item) }
        setup().run { take(5, 1, 15); assertNull(item) }
    }

    fun `a negative amount grows the stack`() = setup().run {
        take(5, 1, -2)
        assertEquals(item!!.stack?.count, 12)
    }

    fun `orbs are kept`() = setup(0.1f, 0.6f, "experience_orb").run {
        take(5, 1, 1)
        val sound = audio.played.single()
        assertEquals(sound.sound, minecraft("entity.experience_orb.pickup"))
        assertEquals(sound.volume, 0.1f)
        assertEquals(sound.pitch, 0.725f, 1.0e-6f)
        assertTrue(session.world.entities[5] != null)
    }

    fun `other entities are removed`() = setup(type = "arrow").run {
        take(5, 1, 1)
        assertEquals(audio.played.single().sound, minecraft("entity.item.pickup"))
        assertNull(session.world.entities[5])
    }

    fun `silence plays nothing and draws nothing`() {
        for (silent in listOf(5, 1)) setup().run {
            session.world.entities[silent]!!.data[Entity.SILENT_DATA] = true
            take(5, 1, 3)
            assertTrue(audio.played.isEmpty())
            assertEquals((session.random as Draws).index, 0)
            assertEquals(animations.size, 1)
            assertEquals(item!!.stack?.count, 7)
        }
    }

    fun `unknown collector plays without animation`() = setup().run {
        take(5, 99, 3)
        assertEquals(audio.played.size, 1)
        assertTrue(animations.isEmpty())
        assertEquals(item!!.stack?.count, 7)
    }

    fun `a collector that is not living is a handling error`() {
        setup().run {
            val other = ItemEntity(session, session.registries.entityType[ItemEntity]!!, EntityData(session), position, EntityRotation.EMPTY).apply { init() }
            session.world.entities.add(6, UUID.randomUUID(), other)
            assertThrows { take(5, 6, 1) }
            assertThrows { take(42, 6, 1) }
        }
    }

    fun `unknown item does nothing`() = setup().run {
        session.world.entities.remove(5)
        take(5, 1, 1)
        assertTrue(audio.played.isEmpty())
        assertTrue(animations.isEmpty())
    }

    fun `the local player as item leaves the level`() = setup().run {
        take(1, 1, 1)
        assertNull(session.world.entities[1])
        assertSame(session.world.entities[5], item)
    }
}
