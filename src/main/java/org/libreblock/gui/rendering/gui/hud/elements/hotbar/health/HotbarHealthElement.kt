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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar.health

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.math.simple.FloatMath.rounded10
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.damage.DamageEffect
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.AbstractHotbarHealthElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import java.util.Random
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

class HotbarHealthElement(guiRenderer: GUIRenderer) : AbstractHotbarHealthElement(guiRenderer), Pollable {

    private val atlas = HeartAtlas(guiRenderer.atlas[HeartAtlas.ATLAS])

    private var hardcode = false
    private var poison = false
    private var wither = false
    private var frozen = false
    private var regeneration = false

    private var health = 0.0f
    private var absorptionsAmount = 0.0f
    override var totalHealth = 0.0f

    private var maxHealth = 0.0f
    override var totalMaxHealth = 0.0f

    private var guiTick = 0L
    private var blinkDeadline = 0L
    private var delayedHealth = 0
    private var rememberedHealth = 0
    private var healthTimer = 0L

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (text) {
            return super.forceRender(offset, consumer, options)
        }
        val health = ceil(this.health).toInt()
        val old = delayedHealth
        val maximum = max(health, max(old, ceil(this.maxHealth).toInt()))
        val absorption = ceil(absorptionsAmount).toInt()
        val metrics = HudSpec.healthMetrics(guiRenderer.scaledSize.x.toInt(), guiRenderer.scaledSize.y.toInt(), maximum, absorption)
        val healthContainers = HudSpec.healthContainers(maximum)
        val absorptionContainers = HudSpec.absorptionContainers(absorption)
        val blinking = HudSpec.blink(blinkDeadline, guiTick)
        val regenerationOffset = HudSpec.regenerationOffset(regeneration, guiTick.toInt(), maximum)
        val random = Random(HudSpec.healthSeed(guiTick))

        for (index in healthContainers + absorptionContainers - 1 downTo 0) {
            val row = index / 10
            val column = index % 10
            var y = metrics.base - row * metrics.rowHeight
            if (health + absorption <= 4) y += random.nextInt(2)
            if (index < healthContainers && index == regenerationOffset) y -= 2
            val x = metrics.left + column * 8
            val position = Vec2f(x.toFloat(), y.toFloat())

            AtlasImageElement(guiRenderer, atlas.getContainer(hardcode, blinking)).render(position, consumer, options)

            if (index >= healthContainers) {
                val absorptionHalf = 2 * index - 2 * healthContainers
                if (absorptionHalf < absorption) {
                    val type = if (wither) atlas.withered else atlas.absorption
                    val half = absorptionHalf + 1 == absorption
                    AtlasImageElement(guiRenderer, type.get(!half, hardcode, false)).render(position, consumer, options)
                }
            } else {
                if (blinking && 2 * index < old) {
                    val half = 2 * index + 1 == old
                    AtlasImageElement(guiRenderer, heartType().get(!half, hardcode, true)).render(position, consumer, options)
                }
                if (2 * index < health) {
                    val half = 2 * index + 1 == health
                    AtlasImageElement(guiRenderer, heartType().get(!half, hardcode, false)).render(position, consumer, options)
                }
            }
        }
    }

    private fun heartType() = when {
        poison -> atlas.poisoned
        wither -> atlas.withered
        frozen -> atlas.frozen
        else -> atlas.normal
    }

    override fun forceSilentApply() {
        totalHealth = health + absorptionsAmount

        totalMaxHealth = ceil(maxHealth).toFloat() + absorptionsAmount
        super.forceSilentApply()
    }

    override fun poll(): Boolean {
        val player = guiRenderer.context.requireSession().player
        val hardcode = guiRenderer.context.requireSession().world.hardcore
        val poison = player.effects[DamageEffect.Poison] != null
        val wither = player.effects[DamageEffect.Wither] != null
        val frozen = player.ticksFrozen > 0
        val regeneration = player.effects[DamageEffect.Regeneration] != null

        val absorptionsAmount = max(0.0f, player.playerAbsorptionHearts)

        val maxHealth = max(0.0f, player.attributes[MinecraftAttributes.MAX_HEALTH].toFloat())

        var health = player.healthCondition.hp
        if (health > 0.0f && health < 0.5f) {
            health = 0.5f
        }
        health = min(health, maxHealth)

        if (this.hardcode == hardcode && this.poison == poison && this.wither == wither && this.frozen == frozen && this.regeneration == regeneration && this.health == health && this.absorptionsAmount == absorptionsAmount && this.maxHealth == maxHealth) {
            return false
        }

        this.hardcode = hardcode
        this.poison = poison
        this.wither = wither
        this.frozen = frozen
        this.regeneration = regeneration
        this.health = health
        this.absorptionsAmount = absorptionsAmount
        this.maxHealth = maxHealth

        return true
    }

    override fun createText(): ChatComponent {
        val text = BaseComponent()

        text += TextComponent(totalHealth.rounded10).apply {
            color = when {
                poison -> POISON_TEXT_COLOR
                wither -> WITHER_TEXT_COLOR
                frozen -> FROZEN_TEXT_COLOR
                else -> NORMAL_TEXT_COLOR
            }
        }
        text += TextComponent("/")
        text += TextComponent(totalMaxHealth.rounded10).apply {
            color = when {
                absorptionsAmount > 0.0f -> ABSORPTION_TEXT_COLOR
                else -> NORMAL_TEXT_COLOR
            }
        }

        return text
    }

    override fun tick() {
        val player = guiRenderer.context.requireSession().player
        guiTick++
        val now = System.currentTimeMillis()
        val health = ceil(player.healthCondition.hp).toInt()
        if (health < rememberedHealth && player.hurtTime > 0) {
            healthTimer = now
            blinkDeadline = guiTick + 20
        } else if (health > rememberedHealth && player.hurtTime > 0) {
            healthTimer = now
            blinkDeadline = guiTick + 10
        }
        if (now - healthTimer > 1000) {
            delayedHealth = health
            healthTimer = now
        }
        rememberedHealth = health
        apply()
    }

    companion object {
        private val POISON_TEXT_COLOR = "#602020".rgba()
        private val WITHER_TEXT_COLOR = "#2b2b2b".rgba()
        private val FROZEN_TEXT_COLOR = "#a8f7ff".rgba()
        private val ABSORPTION_TEXT_COLOR = "#d4af37".rgba()
    }
}
