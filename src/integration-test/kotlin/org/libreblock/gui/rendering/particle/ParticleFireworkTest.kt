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

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.event.events.FireworkExplosionEvent
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.gui.rendering.particle.ParticleTestUtil.Scripted
import org.libreblock.gui.rendering.particle.ParticleTestUtil.ticks
import org.libreblock.gui.rendering.particle.types.FireworkExplosion
import org.libreblock.gui.rendering.particle.types.FireworkExplosion.Shapes
import org.libreblock.gui.rendering.particle.types.FireworkParticles
import org.libreblock.gui.rendering.particle.types.FireworkSparkParticle
import org.libreblock.gui.rendering.particle.types.FireworkStarterParticle
import org.libreblock.gui.rendering.particle.types.FlashParticle
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import kotlin.math.pow

/** Firework starter and spark test vectors of spec `rendering/particles`, rules 98 and 99. */
@Test(groups = ["particle"])
class ParticleFireworkTest {

    private fun setup(camera: Vec3d = Vec3d(0.0, 64.0, 0.0)): Triple<org.libreblock.protocol.network.session.play.PlaySession, ParticleTestUtil.Recorder, LevelEventTestUtil.Audio> {
        val session = ParticleTestUtil.session()
        session.player.forceTeleport(camera)
        val audio = LevelEventTestUtil.Audio()
        session.world.audio = audio
        return Triple(session, ParticleTestUtil.recorder(session), audio)
    }

    fun `blast sounds choose large and far variants`() {
        val (s1, _, a1) = setup(Vec3d(20.0, 64.0, 0.0))
        val three = List(3) { FireworkExplosion(Shapes.SMALL_BALL, intArrayOf(0xFF0000), intArrayOf(), false, false) }
        FireworkStarterParticle(s1, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.5f), three, true).ticks(1)
        val p1 = a1.played.single()
        assertEquals(p1.sound, minecraft("entity.firework_rocket.large_blast_far"))
        assertEquals(p1.category, SoundCategories.AMBIENT)
        assertEquals(p1.volume, 20.0f)
        assertEquals(p1.pitch, 1.0f, 1.0E-6f)
        assertTrue(p1.delay > 0)

        val (s2, _, a2) = setup(Vec3d(10.0, 64.0, 0.0))
        val one = listOf(FireworkExplosion(Shapes.SMALL_BALL, intArrayOf(0xFF0000), intArrayOf(), false, false))
        FireworkStarterParticle(s2, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.0f), one, true).ticks(1)
        val p2 = a2.played.single()
        assertEquals(p2.sound, minecraft("entity.firework_rocket.blast"))
        assertEquals(p2.volume, 20.0f)
        assertEquals(p2.pitch, 0.95f, 1.0E-6f)

        val (s3, _, a3) = setup(Vec3d(0.0, 64.0, 0.0))
        val random = Scripted(0.0f)
        val large = listOf(FireworkExplosion(Shapes.LARGE_BALL, intArrayOf(0xFF0000), intArrayOf(), false, false))
        FireworkStarterParticle(s3, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, random, large, false).ticks(1)
        assertTrue(a3.played.isEmpty())
    }

    fun `spark colour and fade picks and flash colour`() {
        val (session, renderer, _) = setup()
        val withFade = listOf(FireworkExplosion(Shapes.SMALL_BALL, intArrayOf(0xFF0000, 0x0000FF), intArrayOf(0xFFFFFF), false, false))
        // 1 discarded base lifetime draw + 6 double draws + 1 gaussian for first spark, then colour=1 (blue), fade=0 (white)
        val draws = Scripted(0.0f, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1, 0)
        FireworkStarterParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, draws, withFade, false).ticks(1)
        val spark = renderer.added.first() as FireworkSparkParticle
        assertEquals(spark.red, 0.0f); assertEquals(spark.green, 0.0f); assertEquals(spark.blue, 1.0f)
        assertEquals(spark.fade, 0xFFFFFF)
        val flash = renderer.added.last() as FlashParticle
        assertEquals(flash.red, 1.0f); assertEquals(flash.green, 0.0f); assertEquals(flash.blue, 0.0f)
        assertEquals((renderer.random as Scripted).draws, 1)

        val (s2, r2, _) = setup()
        val noFade = listOf(FireworkExplosion(Shapes.SMALL_BALL, intArrayOf(0xFF0000, 0x0000FF), intArrayOf(), false, false))
        FireworkStarterParticle(s2, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1), noFade, false).ticks(1)
        assertNull((r2.added.first() as FireworkSparkParticle).fade)
    }

    fun `starter own draws per spark and sound`() {
        fun draws(fades: IntArray, sound: Boolean): Pair<Int, Int> {
            val (session, renderer, _) = setup()
            val random = Scripted()
            val explosion = listOf(FireworkExplosion(Shapes.SMALL_BALL, intArrayOf(0xFF0000, 0x0000FF), fades, false, false))
            val starter = FireworkStarterParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, random, explosion, sound)
            assertEquals(random.draws, 1)
            starter.ticks(1)
            return (random.draws - 1) to (renderer.added.size - 1)
        }
        val (fade, sparks) = draws(intArrayOf(0xFFFFFF), false)
        assertEquals(fade, sparks * 9)
        val (noFade, _) = draws(intArrayOf(), false)
        assertEquals(noFade, sparks * 8)
        val (sound, _) = draws(intArrayOf(), true)
        assertEquals(sound, noFade + 1)
    }

    fun `twinkle sound on starter removal`() {
        val (session, _, audio) = setup(Vec3d(30.0, 64.0, 0.0))
        LevelEventTestUtil.setRandom(session, Random(2))
        val explosion = listOf(FireworkExplosion(Shapes.SMALL_BALL, intArrayOf(0xFF0000), intArrayOf(), false, true))
        val starter = FireworkStarterParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.0f), explosion, true)
        assertEquals(starter.lifetime, 16)
        starter.ticks(16)
        assertEquals(starter.life, 16)
        assertFalse(starter.removed)
        // Replace random with 0.5f for the twinkle pitch draw
        org.libreblock.gui.rendering.particle.types.Particle::class.java.getDeclaredField("random").apply { isAccessible = true }.set(starter, Scripted(0.5f))
        starter.ticks(1)
        assertTrue(starter.removed)
        val twinkle = audio.played.last()
        assertEquals(twinkle.sound, minecraft("entity.firework_rocket.twinkle_far"))
        assertEquals(twinkle.volume, 20.0f)
        assertEquals(twinkle.pitch, 0.975f, 1.0E-6f)
        val seeds = Random(2)
        assertEquals(audio.played.map { it.seed }, listOf(seeds.nextLong(), seeds.nextLong()))
    }

    fun `trail child has no fade and runs from half its lifetime`() {
        val (session, renderer, _) = setup()
        val parent = FireworkSparkParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.0f, 2))
        parent.lifetime = 50
        parent.alpha = 0.99f
        parent.color(1.0f, 0.0f, 0.0f)
        parent.fade = 0xFFFFFF
        parent.trail = true
        // Tick to age 2 (age < 25 and (2 + 50) even -> emits child)
        parent.ticks(2)
        val child = renderer.added.single() as FireworkSparkParticle
        assertEquals(child.age, child.lifetime / 2)
        child.lifetime = 50
        child.age = 25
        assertEquals(child.velocity, Vec3d(0.0, 0.0, 0.0))
        assertEquals(child.alpha, 0.99f)
        assertEquals(child.red, 1.0f); assertEquals(child.green, 0.0f); assertEquals(child.blue, 0.0f)
        assertNull(child.fade)
        assertEquals(child.sprite?.path, "spark_7")

        child.ticks(1)
        assertEquals(child.age, 26)
        assertEquals(child.alpha, 1.0f - 1.0f / 50.0f, 1.0E-6f)
        assertEquals(child.sprite?.path, "spark_4")
        assertEquals(child.red, 1.0f); assertEquals(child.green, 0.0f); assertEquals(child.blue, 0.0f)

        child.ticks(9)
        assertEquals(child.age, 35)
        assertEquals(child.alpha, 0.8f, 1.0E-6f)
        assertEquals(child.red, 1.0f); assertEquals(child.green, 0.0f); assertEquals(child.blue, 0.0f)

        child.ticks(15)
        assertEquals(child.age, 50); assertEquals(child.alpha, 0.5f, 1.0E-6f); assertFalse(child.removed)
        child.ticks(1)
        assertTrue(child.removed)

        // Compare with starter spark fading toward white from age 26 to 35 (10 steps)
        parent.ticks(33)
        assertEquals(parent.age, 35)
        val expected = (1.0 - 0.8.pow(10)).toFloat()
        assertEquals(parent.red, 1.0f, 1.0E-5f)
        assertEquals(parent.green, expected, 1.0E-4f)
        assertEquals(parent.blue, expected, 1.0E-4f)
    }

    fun `twinkle visibility uses integer division`() {
        val (session, _, _) = setup()
        val s49 = FireworkSparkParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.0f, 1)).apply { twinkle = true }
        assertEquals(s49.lifetime, 49)
        s49.age = 15; assertTrue(s49.visible())
        s49.age = 16; assertFalse(s49.visible())
        s49.age = 17; assertTrue(s49.visible())

        val s48 = FireworkSparkParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.0f, 0)).apply { twinkle = true }
        assertEquals(s48.lifetime, 48)
        val pattern = (16..22).map { s48.age = it; s48.visible() }
        assertEquals(pattern, listOf(false, false, true, true, true, false, false))
    }

    fun `trail spark with lifetime 49 emits 12 children`() {
        val (session, renderer, _) = setup()
        val spark = FireworkSparkParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0.0f, 1)).apply { trail = true }
        assertEquals(spark.lifetime, 49)
        spark.ticks(50)
        assertTrue(spark.removed)
        assertEquals(renderer.added.size, 12)
    }

    fun `creeper shape assigns earlier colour to negative sign spark`() {
        val (session, renderer, _) = setup()
        val explosion = listOf(FireworkExplosion(Shapes.CREEPER, intArrayOf(0xFF0000, 0x0000FF), intArrayOf(), false, false))
        // Draws: 1 base lifetime, 1 colour for first point (0), 1 base angle (0.0f), then 0 (red) for sign -1, 1 (blue) for sign +1
        val starter = FireworkStarterParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted(0.0f, 0, 0.0f, 0, 1), explosion, false)
        starter.ticks(1)
        val neg = renderer.added[1] as FireworkSparkParticle
        val pos = renderer.added[2] as FireworkSparkParticle
        assertEquals(neg.red, 1.0f); assertEquals(neg.blue, 0.0f)
        assertEquals(pos.red, 0.0f); assertEquals(pos.blue, 1.0f)
    }

    fun `firework rocket item explosions start a starter`() {
        val (session, renderer, _) = setup()
        val rocket = session.registries.item[minecraft("firework_rocket")]!!
        val explosion = mapOf("shape" to 3, "colors" to listOf(0xFF0000, 0x0000FF), "fade_colors" to listOf(0xFFFFFF), "has_trail" to true, "has_twinkle" to false)
        val stack = ItemStack(rocket, components = ItemComponents(mapOf(minecraft("fireworks") to mapOf("flight_duration" to 1, "explosions" to listOf(explosion)))))
        val parsed = FireworkExplosionEvent.explosions(stack).single()
        assertEquals(parsed.shape, Shapes.CREEPER)
        assertEquals(parsed.colors.toList(), listOf(0xFF0000, 0x0000FF))
        assertEquals(parsed.fades.toList(), listOf(0xFFFFFF))
        assertTrue(parsed.trail); assertFalse(parsed.twinkle)
        assertTrue(FireworkExplosionEvent.explosions(ItemStack(rocket)).isEmpty())

        FireworkParticles.explode(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, listOf(parsed), true)
        assertTrue(renderer.added.single() is FireworkStarterParticle)
    }
}
