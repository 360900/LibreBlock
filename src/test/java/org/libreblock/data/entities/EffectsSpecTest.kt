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

package org.libreblock.data.entities

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.entities.player.local.ScreenDistortion
import org.libreblock.data.entities.entities.properties.StatusEffectProperty
import org.libreblock.data.entities.entities.swing.Swing
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.effects.IntegratedStatusEffects
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.effects.properties.categories.CategorizedEffect
import org.libreblock.data.registries.effects.properties.categories.StatusEffectCategories
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.gui.rendering.camera.fog.FogCalculator
import org.libreblock.gui.rendering.camera.fog.FogInput
import org.libreblock.gui.rendering.camera.fov.FieldOfView
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.network.session.play.tick.Ticks

/** Spec entity/effects, test vectors. */
class EffectsSpecTest {

    private fun effect(type: StatusEffectType, duration: Int, blend: Boolean = false, amplifier: Int = 0, ambient: Boolean = false) = StatusEffectInstance(type, amplifier, Ticks(duration), ambient).apply { start(blend, null) }

    private fun StatusEffectInstance.tick(count: Int) = repeat(count) { tick() }

    private fun scaled(value: Long, exponent: Int) = Math.scalb(value.toDouble(), -exponent).toFloat()

    @Test
    fun `registry table`() {
        val table = listOf(
            "speed" to 0x33EBFF, "slowness" to 0x8BAFE0, "haste" to 0xD9C043, "mining_fatigue" to 0x4A4217, "strength" to 0xFFC700, "instant_health" to 0xF82423,
            "instant_damage" to 0xA9656A, "jump_boost" to 0xFDFF84, "nausea" to 0x551D4A, "regeneration" to 0xCD5CAB, "resistance" to 0x9146F0, "fire_resistance" to 0xFF9900,
            "water_breathing" to 0x98DAC0, "invisibility" to 0xF6F6F6, "blindness" to 0x1F1F23, "night_vision" to 0xC2FF66, "hunger" to 0x587653, "weakness" to 0x484D48,
            "poison" to 0x87A363, "wither" to 0x736156, "health_boost" to 0xF87D23, "absorption" to 0x2552A5, "saturation" to 0xF82423, "glowing" to 0x94A061,
            "levitation" to 0xCEFFFF, "luck" to 0x59C106, "unluck" to 0xC0A44D, "slow_falling" to 0xF3CFB9, "conduit_power" to 0x1DC2D1, "dolphins_grace" to 0x88A3BE,
            "bad_omen" to 0x0B6138, "hero_of_the_village" to 0x44FF44, "darkness" to 0x292721, "trial_omen" to 0x16A6A6, "raid_omen" to 0xDE4058, "wind_charged" to 0xBDC9FF,
            "weaving" to 0x78695A, "oozing" to 0x99FFA3, "infested" to 0x8C9B8C, "breath_of_the_nautilus" to 0x00FFEE, "freezing" to 0x9EEEEE,
        )
        val categories = "BHBHBBHBHBBBBBHBHHHHBBBNHBHBBBNBHNNHHHHBH"
        assertEquals(41, table.size)
        for ((index, entry) in table.withIndex()) {
            val type = IntegratedStatusEffects[minecraft(entry.first)] ?: throw AssertionError(entry.first)
            assertEquals(entry.second, (type as Colored).color.rgb, entry.first)
            val category = when (categories[index]) {
                'B' -> StatusEffectCategories.BENEFICIAL
                'H' -> StatusEffectCategories.HARMFUL
                else -> StatusEffectCategories.NEUTRAL
            }
            assertEquals(category, (type as CategorizedEffect).category, entry.first)
            val blend = when (entry.first) {
                "nausea" -> Triple(150, 20, 60)
                "darkness" -> Triple(22, 22, 22)
                else -> Triple(0, 0, 0)
            }
            assertEquals(blend, Triple(type.blendIn, type.blendOut, type.blendOutAdvance), entry.first)
        }
    }

    @Test
    fun `effects count down after others were removed or cleared`() {
        val effects = StatusEffectProperty()
        fun remaining(): Int { effects.tick(); return effects[MovementEffect.Speed]!!.remaining }
        effects += StatusEffectInstance(MovementEffect.Speed, 0, Ticks(100))
        effects += StatusEffectInstance(MiningEffect.Haste, 0, Ticks(100))
        effects -= MiningEffect.Haste
        assertEquals(99, remaining())
        effects.clear()
        effects.tick()
        effects += StatusEffectInstance(MovementEffect.Speed, 0, Ticks(50))
        assertEquals(49, remaining())
        effects -= MovementEffect.Speed
        effects.tick()
        effects += StatusEffectInstance(MovementEffect.Speed, 0, Ticks(20))
        assertEquals(19, remaining())
    }

    @Test
    fun `countdown never removes`() {
        val effects = StatusEffectProperty()
        effects += StatusEffectInstance(MovementEffect.Speed, 0, Ticks(-1))
        effects += StatusEffectInstance(MiningEffect.Haste, 0, Ticks(100))
        effects += StatusEffectInstance(VisionEffect.Blindness, 0, Ticks(1))
        effects += StatusEffectInstance(OtherEffect.Hunger, 0, Ticks(-5))
        effects.tick()
        assertEquals(-1, effects[MovementEffect.Speed]!!.remaining)
        assertEquals(99, effects[MiningEffect.Haste]!!.remaining)
        assertEquals(0, effects[VisionEffect.Blindness]!!.remaining)
        assertEquals(-5, effects[OtherEffect.Hunger]!!.remaining)
        effects.tick()
        assertEquals(0, effects[VisionEffect.Blindness]!!.remaining)
        assertTrue(VisionEffect.Blindness in effects)
        assertEquals(4, effects.values().size)
        effects.clear()
        assertTrue(effects.values().isEmpty())
    }

    @Test
    fun `ends within`() {
        assertFalse(effect(MovementEffect.Speed, -1).endsWithin(Int.MAX_VALUE))
        assertTrue(effect(MovementEffect.Speed, 200).endsWithin(200))
        assertFalse(effect(MovementEffect.Speed, 201).endsWithin(200))
        assertTrue(effect(MovementEffect.Speed, 0).endsWithin(0))
        assertTrue(effect(MovementEffect.Speed, -5).endsWithin(-5))
        assertFalse(effect(MovementEffect.Speed, -5).endsWithin(-6))
    }

    @Test
    fun `darkness blend`() {
        val darkness = effect(VisionEffect.Darkness, 100, blend = true)
        assertEquals(0.0f, darkness.blend)
        darkness.tick()
        assertEquals(99, darkness.remaining)
        assertEquals(0.0f, darkness.blend0)
        assertEquals(scaled(12201612, 28), darkness.blend)
        assertEquals(0.022727273f, darkness.blend(0.5f), 1.0E-9f)
        darkness.tick(10)
        assertEquals(0.5f + Math.scalb(1.0f, -24), darkness.blend)
        darkness.tick(10)
        assertEquals(0.9545457f, darkness.blend, 1.0E-7f)
        darkness.tick()
        assertEquals(1.0f, darkness.blend)
        repeat(55) {
            darkness.tick()
            assertEquals(1.0f, darkness.blend)
        }
        darkness.tick()
        assertEquals(22, darkness.remaining)
        assertEquals(scaled(256233840, 28), darkness.blend)
        darkness.tick(20)
        assertEquals(scaled(12201540, 28), darkness.blend)
        darkness.tick()
        assertEquals(1, darkness.remaining)
        assertEquals(0.0f, darkness.blend)
    }

    @Test
    fun `blend start`() {
        val shown = effect(VisionEffect.Darkness, 100)
        assertEquals(1.0f, shown.blend)
        assertEquals(1.0f, shown.blend0)
        assertEquals(0.0f, effect(VisionEffect.Darkness, 20).blend)
        assertEquals(0.0f, effect(VisionEffect.Darkness, 22).blend)
        assertEquals(1.0f, effect(VisionEffect.Darkness, 23).blend)
        assertEquals(1.0f, effect(VisionEffect.Darkness, -1).blend)
        assertEquals(0.0f, effect(VisionEffect.Nausea, 60).blend)
        assertEquals(1.0f, effect(MovementEffect.Speed, 1).blend)
        assertEquals(0.0f, effect(MovementEffect.Speed, 0).blend)
        assertEquals(0.0f, effect(MovementEffect.Speed, 100, blend = true).blend)
        assertEquals(1.0f, effect(MovementEffect.Speed, 100, blend = true).apply { tick() }.blend)
    }

    @Test
    fun `nausea blend`() {
        val fading = effect(VisionEffect.Nausea, 61)
        assertEquals(1.0f, fading.blend)
        fading.tick()
        assertEquals(60, fading.remaining)
        assertEquals(scaled(255013680, 28), fading.blend)
        fading.tick(18)
        assertTrue(fading.blend > 0.0f)
        fading.tick()
        assertEquals(41, fading.remaining)
        assertEquals(0.0f, fading.blend)

        val rising = effect(VisionEffect.Nausea, 400, blend = true)
        rising.tick()
        assertEquals(scaled(14316558, 31), rising.blend)
        rising.tick(149)
        assertEquals(1.0f - 13 * Math.scalb(1.0f, -24), rising.blend)
        rising.tick()
        assertEquals(1.0f, rising.blend)

        val never = effect(VisionEffect.Nausea, 61, blend = true)
        never.tick()
        assertEquals(60, never.remaining)
        assertEquals(0.0f, never.blend)

        val short = effect(VisionEffect.Nausea, 62, blend = true)
        short.tick()
        assertEquals(0.0066667f, short.blend, 1.0E-7f)
        short.tick()
        assertEquals(0.0f, short.blend)
    }

    @Test
    fun `replacing keeps the blend factor`() {
        val effects = StatusEffectProperty()
        effects.add(StatusEffectInstance(VisionEffect.Darkness, 0, Ticks(300)), true)
        repeat(11) { effects.tick() }
        val old = effects[VisionEffect.Darkness]!!
        assertEquals(0.5f, old.blend, 1.0E-6f)
        effects.add(StatusEffectInstance(VisionEffect.Darkness, 1, Ticks(300)), true)
        val replaced = effects[VisionEffect.Darkness]!!
        assertEquals(1, replaced.amplifier)
        assertEquals(old.blend, replaced.blend)
        assertEquals(old.blend0, replaced.blend0)
        effects.tick()
        assertTrue(replaced.blend > old.blend)
        effects.add(StatusEffectInstance(VisionEffect.Darkness, 1, Ticks(300)))
        assertEquals(replaced.blend, effects[VisionEffect.Darkness]!!.blend)
        effects -= VisionEffect.Darkness
        assertNull(effects[VisionEffect.Darkness])
    }

    @Test
    fun `nausea spin`() {
        val distortion = ScreenDistortion()
        distortion.tickSpin(0.3f)
        assertEquals(7.0f, distortion.spin, 1.0E-5f)
        distortion.tickSpin(1.0f)
        assertEquals(14.0f, distortion.spin, 1.0E-5f)
        assertEquals(17.5f, distortion.angle(0.5f), 1.0E-5f)
        distortion.tickSpin(0.0f)
        assertEquals(14.0f, distortion.spin, 1.0E-5f)
    }

    @Test
    fun `fog and night vision by raw duration`() {
        val expired = FogCalculator.calculate(FogInput(blindness = 0, renderChunks = 12))
        assertTrue(expired.skipSky)
        assertEquals(192.0f, expired.end, 1.0E-4f)
        assertEquals(48.0f, expired.start, 1.0E-4f)
        assertEquals(192.0f, FogCalculator.blindnessDistance(-5, 192.0f))
        assertEquals(5.0f, FogCalculator.blindnessDistance(-1, 192.0f))
        assertEquals(1.0f, FogCalculator.nightVision(-1, 0.0f))
        assertEquals(1.0f, FogCalculator.nightVision(201, 0.0f))
        assertEquals(0.7f, FogCalculator.nightVision(200, 0.0f), 1.0E-3f)
        assertEquals(0.5237f, FogCalculator.nightVision(200, 1.0f), 1.0E-3f)
        assertEquals(1.0f, FogCalculator.nightVision(193, 0.5f), 1.0E-3f)
        assertEquals(1.0f, FogCalculator.nightVision(3, 0.5f), 1.0E-3f)
        assertEquals(0.7f, FogCalculator.nightVision(0, 0.0f), 1.0E-3f)
        assertEquals(0.5237f, FogCalculator.nightVision(-4, 0.0f), 1.0E-3f)
    }

    @Test
    fun `field of view from the movement speed attribute`() {
        assertEquals(1.2f, FieldOfView.playerModifier(false, 0.1f, 0.14f, null, false, 1.0f), 1.0E-5f)
        assertEquals(0.925f, FieldOfView.playerModifier(false, 0.1f, 0.085f, null, false, 1.0f), 1.0E-5f)
        assertEquals(0.5f, FieldOfView.playerModifier(false, 0.1f, 0.0f, null, false, 1.0f))
        assertEquals(1.05f, FieldOfView.playerModifier(false, 0.1f, 0.14f, null, false, 0.25f), 1.0E-5f)
    }

    @Test
    fun `swing duration`() {
        assertEquals(4, Swing.adjust(6, 1, null))
        assertEquals(8, Swing.adjust(6, null, 0))
        assertEquals(5, Swing.adjust(6, 0, 2))
        assertEquals(6, Swing.adjust(6, null, null))
    }

    @Test
    fun `icon alpha`() {
        assertEquals(1.0f, HudSpec.effectIconAlpha(false, 201))
        assertEquals(1.0f, HudSpec.effectIconAlpha(false, -1))
        assertEquals(0.5f, HudSpec.effectIconAlpha(false, 200), 1.0E-4f)
        assertEquals(0.625f, HudSpec.effectIconAlpha(false, 100), 1.0E-4f)
        assertEquals(0.375f, HudSpec.effectIconAlpha(false, 105), 1.0E-4f)
        assertEquals(0.25f, HudSpec.effectIconAlpha(false, 45), 1.0E-4f)
        assertEquals(0.0f, HudSpec.effectIconAlpha(false, 5))
        assertEquals(0.25f, HudSpec.effectIconAlpha(false, 0), 1.0E-4f)
        assertEquals(0.25f, HudSpec.effectIconAlpha(false, -50), 1.0E-4f)
        assertEquals(1.0f, HudSpec.effectIconAlpha(true, 10))
    }

    private fun key(type: StatusEffectType, duration: Int, ambient: Boolean = false) = HudSpec.EffectKey(ambient, duration == -1, duration, (type as Colored).color.rgb)

    private fun hud(vararg keys: HudSpec.EffectKey) = keys.toList().shuffled().sortedWith(HudSpec.EFFECT_ORDER).reversed()

    @Test
    fun `hud order and positions`() {
        val speed = key(MovementEffect.Speed, 100)
        val haste = key(MiningEffect.Haste, 200)
        assertEquals(listOf(haste, speed), hud(speed, haste))
        assertEquals(listOf(HudSpec.EffectSlot(375, 1), HudSpec.EffectSlot(350, 1)), HudSpec.effectSlots(400, false, listOf(true, true)))

        val glowing = OtherEffect.Glowing.category == StatusEffectCategories.BENEFICIAL
        assertEquals(listOf(HudSpec.EffectSlot(375, 27), HudSpec.EffectSlot(375, 1)), HudSpec.effectSlots(400, false, listOf(glowing, true)))

        val longSpeed = key(MovementEffect.Speed, 40000)
        val longHaste = key(MiningEffect.Haste, 50000)
        assertEquals(listOf(longHaste, longSpeed), hud(longSpeed, longHaste))

        val nightVision = key(VisionEffect.NightVision, -1)
        assertEquals(listOf(nightVision, longSpeed), hud(nightVision, longSpeed))

        val ambientSpeed = key(MovementEffect.Speed, 260, ambient = true)
        val shortHaste = key(MiningEffect.Haste, 100)
        assertEquals(listOf(ambientSpeed, shortHaste), hud(ambientSpeed, shortHaste))
    }

    @Test
    fun `natural order`() {
        val expired = key(MovementEffect.Speed, 0)
        val negative = key(MiningEffect.Haste, -50)
        val short = key(VisionEffect.Blindness, 100)
        val tie = key(VisionEffect.Darkness, 100)
        val long = key(MovementEffect.Speed, 40000)
        val longer = key(VisionEffect.Blindness, 90000)
        val infinite = key(MiningEffect.Haste, -1)
        val forever = key(VisionEffect.Blindness, -1)
        val ambient = key(VisionEffect.Blindness, 5, ambient = true)
        val ambientInfinite = key(MovementEffect.Speed, -1, ambient = true)
        val expected = listOf(negative, expired, short, tie, longer, long, forever, infinite, ambient, ambientInfinite)
        repeat(20) { assertEquals(expected, expected.shuffled().sortedWith(HudSpec.EFFECT_ORDER)) }
    }

    @Test
    fun `duration text`() {
        assertEquals("01:00", HudSpec.effectDuration(1200, 20.0f))
        assertEquals("01:00:00", HudSpec.effectDuration(72000, 20.0f))
        assertEquals("00:00", HudSpec.effectDuration(19, 20.0f))
        assertEquals("02:00", HudSpec.effectDuration(1200, 10.0f))
        assertEquals("00:-1", HudSpec.effectDuration(-5, 20.0f))
        assertEquals("27:46:40", HudSpec.effectDuration(2000000, 20.0f))
    }

    @Test
    fun `inventory row duration text`() {
        val lang = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = TextComponent(key.toString())
        }
        fun text(duration: Int, tickRate: Float = 20.0f) = ContainerScreen.effectDuration(lang, StatusEffectInstance(MovementEffect.Speed, 0, Ticks(duration)), tickRate).message
        assertEquals("00:56", text(1120))
        assertEquals("01:00:00", text(72000))
        assertEquals("02:00", text(1200, 10.0f))
        assertEquals("00:-1", text(-5))
        assertEquals("minecraft:effect.duration.infinite", text(-1))
    }
}
