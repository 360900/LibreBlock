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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.config.profile.profiles.gui.hud.HudC
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Arms.Companion.opposite
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.damage.DamageEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemBarCalculator
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.data.world.waypoint.WaypointManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.TextureHolder
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.WaypointStyles
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.glint
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.packets.s2c.play.world.WaypointS2CP
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import java.util.Random
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** The hotbar block of spec ui/hud: bars, hearts, food, air, mounts, contextual bar, hotbar and selected item name, at absolute GUI positions. */
class HotbarElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable, TextureHolder {
    private val session = context.requireSession()
    private val player get() = session.player

    /** The camera player, whose items, health, food, air and mount are shown; null for any other camera. */
    private val viewed: PlayerEntity?
        get() = when (val camera = session.camera.entity) {
            is LocalPlayerEntity -> player
            is PlayerEntity -> camera
            else -> null
        }
    private val profile = guiRenderer.environment.profiles.gui.hud
    private val health = HudSpec.HealthTracker()
    private val selectedName = HudSpec.SelectedName<ItemStack>()
    private var guiTick = 0L
    private var bar = HudSpec.ContextualBar.EMPTY
    private val styles = WaypointStyles(context.environment.assets)
    private val spectator = SpectatorHotbar(guiRenderer)
    private var lastPop = 0

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    init {
        forceSilentApply()
    }

    private val drawn = DrawnState()

    override fun drawAsync() {
        if (changed(drawn.begin())) cacheUpToDate = false
    }

    /** Whether anything that the bars, hearts, items and texts show changed. */
    private fun changed(drawn: DrawnState): Boolean {
        val gamemode = player.localGamemode
        val viewed = viewed
        val partial = session.world.environment.partial
        drawn.add(gamemode)
        drawn.add(viewed)
        drawn.add(session.world.hardcore)
        val vehicle = viewed?.attachment?.vehicle as? LivingEntity
        drawn.add(vehicle)
        if (vehicle != null) {
            drawn.add(vehicle.attributes[MinecraftAttributes.MAX_HEALTH])
            drawn.add(vehicle.health)
        }
        if (viewed != null && gamemode.survival) {
            drawn.add(health.displayed)
            drawn.add(HudSpec.blink(health.blinkDeadline, guiTick))
            drawn.add(viewed.health)
            drawn.add(viewed.playerAbsorptionHearts)
            drawn.add(viewed.attributes[MinecraftAttributes.MAX_HEALTH])
            drawn.add(viewed.attributes[MinecraftAttributes.ARMOR])
            drawn.add(viewed.effects[DamageEffect.Poison] != null)
            drawn.add(viewed.effects[DamageEffect.Wither] != null)
            drawn.add(viewed.effects[OtherEffect.Hunger] != null)
            drawn.add(viewed.ticksFrozen >= FULLY_FROZEN)
            drawn.add(viewed.airSupply)
            drawn.add(viewed.physics.submersion.eye is WaterFluid)
            val condition = (viewed as? LocalPlayerEntity)?.healthCondition
            drawn.add(condition?.hunger ?: MAX_FOOD)
            val saturation = condition?.saturation ?: DEFAULT_SATURATION
            drawn.add(saturation)
            // hearts, food and bubbles that shake move with the tick
            val shaking = ceil(viewed.health).toInt() + ceil(viewed.playerAbsorptionHearts).toInt() <= LOW_HEALTH || saturation <= 0.0f || viewed.airSupply <= 0
            drawn.add(if (shaking || viewed.effects[DamageEffect.Regeneration] != null) guiTick else -1L)
        }

        val bar = bar
        drawn.add(bar)
        if (bar == HudSpec.ContextualBar.LOCATOR) return drawn.changed() or true // its dots follow the camera
        if (bar == HudSpec.ContextualBar.EXPERIENCE) drawn.add(player.experienceCondition.bar)
        if (bar == HudSpec.ContextualBar.JUMP) {
            val physics = player.physics()
            drawn.add(physics.jumpRidingScale)
            drawn.add(physics.jumpableVehicle?.jumpCooldown ?: 0)
        }
        drawn.add(player.experienceCondition.level)
        val menu = session.camera.interactions.spectatorMenu.displayed
        drawn.add(menu)
        if (menu) return drawn.changed() or true // it slides in, and entries change with the players
        if (viewed != null) drawnItems(drawn, viewed, partial)

        val timer = selectedName.timer
        val alpha = if (timer > 0) HudSpec.selectedNameAlpha(timer) else 0
        drawn.add(alpha)
        if (alpha > 0) {
            val remembered = selectedName.remembered
            drawn.add(remembered)
            if (remembered != null) drawn.text(selectedNameText(remembered))
            drawn.add(HudCanvas.backdrop(guiRenderer, 0.0f))
        }
        return drawn.changed()
    }

    private fun drawnItems(drawn: DrawnState, viewed: PlayerEntity, partial: Float) {
        val local = viewed is LocalPlayerEntity
        drawn.add(if (local) player.items.hotbar else 0)
        drawn.add(viewed.mainArm)
        for (slot in 0 until 9) {
            drawnItem(drawn, viewed, if (local) player.items.inventory.getHotbarSlot(slot) else if (slot == 0) viewed.equipment[EquipmentSlots.MAIN_HAND] else null, slot + 1, partial)
        }
        drawnItem(drawn, viewed, viewed.equipment[EquipmentSlots.OFF_HAND], 10, partial)
        val strength = if (profile.attackIndicator == HudC.AttackIndicators.HOTBAR) attackStrength() else 1.0f
        drawn.add(if (strength < 1.0f) HudSpec.hotbarAttackProgress(strength) else -1)
    }

    private fun drawnItem(drawn: DrawnState, owner: PlayerEntity, stack: ItemStack?, seed: Int, partial: Float) {
        val models = context.models.item.models
        drawn.add(models.loaded)
        models.drawn(drawn, stack, owner, seed)
        if (stack == null) return
        if (stack.popTime > 0) drawn.add(partial)
        drawn.add(player.items.cooldown.fraction(stack, partial))
    }

    override fun releaseTextures() = spectator.clear()

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun silentApply(): Boolean {
        forceSilentApply()
        return true
    }

    override fun tick() {
        guiTick++
        viewed?.let { health.tick(guiTick, ceil(it.health).toInt(), it.damageCooldown > 0, System.currentTimeMillis()) }
        val tooltip = tooltipContext()
        if (session.world.loaded) selectedName.tick(player.items.inventory.getHotbarSlot(), { a, b ->
            a.item == b.item && ItemTooltipGenerator.styledHoverName(a, tooltip) == ItemTooltipGenerator.styledHoverName(b, tooltip)
        }, profile.notificationDisplayTime)

        val vehicle = player.physics().jumpableVehicle
        val choice = HudSpec.contextualBar(
            locator = !session.waypoints.empty,
            jump = vehicle != null,
            experience = player.localGamemode.survival,
            jumping = HudSpec.jumpActive(player.physics().jumpRidingScale, vehicle?.jumpCooldown ?: 0),
            experienceRecent = HudSpec.experienceRecent(player.experienceDisplayStart, player.age),
        )
        if (choice != bar) bar = choice
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val gamemode = player.localGamemode
        val viewed = viewed
        val vehicle = viewed?.attachment?.vehicle as? LivingEntity
        val mountHearts = vehicle?.let { HudSpec.mountHearts(it.attributes[MinecraftAttributes.MAX_HEALTH].toFloat()) } ?: 0
        if (viewed != null && gamemode.survival) drawPlayerHealth(canvas, viewed, mountHearts)
        if (vehicle != null) drawMountHealth(canvas, vehicle, mountHearts)
        drawBarBackground(canvas)
        drawLevel(canvas)
        drawBarForeground(canvas)
        if (session.camera.interactions.spectatorMenu.displayed) return spectator.draw(canvas)
        spectator.clear()
        if (viewed != null) drawItemHotbar(canvas, viewed)
        drawSelectedName(canvas)
    }

    private fun drawPlayerHealth(canvas: HudCanvas, player: PlayerEntity, mountHearts: Int) {
        val random = Random(HudSpec.healthSeed(guiTick))
        val current = ceil(player.health).toInt()
        val old = health.displayed
        val maximum = ceil(max(player.attributes[MinecraftAttributes.MAX_HEALTH].toFloat(), max(old, current).toFloat())).toInt()
        val absorption = ceil(player.playerAbsorptionHearts).toInt()
        val metrics = HudSpec.healthMetrics(canvas.width, canvas.height, maximum, absorption)

        val armour = player.attributes[MinecraftAttributes.ARMOR].toInt()
        if (armour > 0) {
            val top = HudSpec.armourTop(metrics.base, metrics.rows, metrics.rowHeight)
            for (icon in 0 until 10) {
                val sprite = when {
                    icon * 2 + 1 < armour -> "hud/armor_full"
                    icon * 2 + 1 == armour -> "hud/armor_half"
                    else -> "hud/armor_empty"
                }
                canvas.sprite(sprite, metrics.left + icon * 8, top, 9, 9)
            }
        }

        drawHearts(canvas, player, random, metrics, current, old, maximum, absorption)
        if (mountHearts == 0) drawFood(canvas, player, random, metrics)
        drawAir(canvas, player, random, mountHearts)
    }

    private fun drawHearts(canvas: HudCanvas, player: PlayerEntity, random: Random, metrics: HudSpec.HealthMetrics, current: Int, old: Int, maximum: Int, absorption: Int) {
        val hardcore = session.world.hardcore
        val blinking = HudSpec.blink(health.blinkDeadline, guiTick)
        val type = when {
            player.effects[DamageEffect.Poison] != null -> "poisoned_"
            player.effects[DamageEffect.Wither] != null -> "withered_"
            player.ticksFrozen >= FULLY_FROZEN -> "frozen_"
            else -> ""
        }
        val containers = HudSpec.healthContainers(maximum)
        val regeneration = HudSpec.regenerationOffset(player.effects[DamageEffect.Regeneration] != null, guiTick.toInt(), maximum)

        for (index in containers + HudSpec.absorptionContainers(absorption) - 1 downTo 0) {
            val x = metrics.left + index % 10 * 8
            var y = metrics.base - index / 10 * metrics.rowHeight
            if (current + absorption <= 4) y += random.nextInt(2)
            if (index < containers && index == regeneration) y -= 2

            canvas.sprite(HudSpec.containerSprite(hardcore, blinking), x, y, 9, 9)
            val half = index * 2
            if (index >= containers) {
                val absorptionHalf = half - containers * 2
                if (absorptionHalf < absorption) {
                    canvas.sprite(HudSpec.heartSprite(if (type == "withered_") type else "absorbing_", hardcore, absorptionHalf + 1 == absorption, false), x, y, 9, 9)
                }
            }
            if (blinking && half < old) canvas.sprite(HudSpec.heartSprite(type, hardcore, half + 1 == old, true), x, y, 9, 9)
            if (half < current) canvas.sprite(HudSpec.heartSprite(type, hardcore, half + 1 == current, false), x, y, 9, 9)
        }
    }

    private fun drawFood(canvas: HudCanvas, player: PlayerEntity, random: Random, metrics: HudSpec.HealthMetrics) {
        // the server only sends the local player's food
        val condition = (player as? LocalPlayerEntity)?.healthCondition
        val food = condition?.hunger ?: MAX_FOOD
        val saturation = condition?.saturation ?: DEFAULT_SATURATION
        val suffix = if (player.effects[OtherEffect.Hunger] != null) "_hunger" else ""
        for (icon in 0 until 10) {
            val y = metrics.base + HudSpec.foodShake(random, saturation, food, guiTick)
            val x = metrics.right - icon * 8 - 9
            canvas.sprite("hud/food_empty$suffix", x, y, 9, 9)
            if (icon * 2 + 1 < food) canvas.sprite("hud/food_full$suffix", x, y, 9, 9)
            if (icon * 2 + 1 == food) canvas.sprite("hud/food_half$suffix", x, y, 9, 9)
        }
    }

    private fun drawAir(canvas: HudCanvas, player: PlayerEntity, random: Random, mountHearts: Int) {
        val underwater = player.physics.submersion.eye is WaterFluid
        if (!underwater) lastPop = 0
        val current = player.airSupply.coerceIn(0, MAX_AIR)
        if (!underwater && current >= MAX_AIR) return
        val air = HudSpec.air(canvas.height, MAX_AIR, current, underwater, HudSpec.ceilDiv(mountHearts, 10))
        val right = canvas.width / 2 + 91
        for (index in 1..10) {
            val x = right - (index - 1) * 8 - 9
            var y = air.line
            val sprite = when {
                index <= air.full -> "hud/air"
                air.full != air.popping && index == air.popping && underwater -> {
                    if (lastPop != index) {
                        lastPop = index
                        if (player is LocalPlayerEntity) session.world.audio?.play2D(BUBBLE_POP, HudSpec.airPopVolume(air.empty), HudSpec.airPopPitch(air.empty))
                    }
                    "hud/air_bursting"
                }
                index > 10 - air.empty -> {
                    if (air.empty == 10 && guiTick % 2 == 0L) y += random.nextInt(2)
                    "hud/air_empty"
                }

                else -> continue
            }
            canvas.sprite(sprite, x, y, 9, 9)
        }
    }

    private fun drawMountHealth(canvas: HudCanvas, vehicle: LivingEntity, hearts: Int) {
        if (hearts <= 0) return
        val current = ceil(vehicle.health).toInt()
        val right = canvas.width / 2 + 91
        var y = canvas.height - 39
        var remaining = hearts
        var base = 0
        while (remaining > 0) {
            val row = min(remaining, 10)
            remaining -= row
            for (index in 0 until row) {
                val number = index * 2 + 1 + base
                val x = right - index * 8 - 9
                canvas.sprite("hud/heart/vehicle_container", x, y, 9, 9)
                if (number < current) canvas.sprite("hud/heart/vehicle_full", x, y, 9, 9)
                if (number == current) canvas.sprite("hud/heart/vehicle_half", x, y, 9, 9)
            }
            y -= 10
            base += 20
        }
    }

    private fun drawBarBackground(canvas: HudCanvas) {
        val x = HudSpec.contextualBarX(canvas.width)
        val y = HudSpec.contextualBarY(canvas.height)
        when (bar) {
            HudSpec.ContextualBar.EXPERIENCE -> {
                canvas.sprite("hud/experience_bar_background", x, y, 182, 5)
                val progress = HudSpec.experienceProgressWidth(player.experienceCondition.bar)
                if (progress > 0) canvas.sprite("hud/experience_bar_progress", 182, 5, 0, 0, x, y, progress, 5)
            }

            HudSpec.ContextualBar.JUMP -> {
                canvas.sprite("hud/jump_bar_background", x, y, 182, 5)
                val physics = player.physics()
                val progress = HudSpec.jumpProgress(physics.jumpRidingScale, physics.jumpableVehicle?.jumpCooldown ?: 0)
                when {
                    progress == null -> canvas.sprite("hud/jump_bar_cooldown", x, y, 182, 5)
                    progress > 0 -> canvas.sprite("hud/jump_bar_progress", 182, 5, 0, 0, x, y, progress, 5)
                }
            }

            HudSpec.ContextualBar.LOCATOR -> canvas.sprite("hud/locator_bar_background", x, y, 182, 5)
            HudSpec.ContextualBar.EMPTY -> Unit
        }
    }

    private fun drawLevel(canvas: HudCanvas) {
        val level = player.experienceCondition.level
        if (!player.localGamemode.survival || level <= 0) return
        val text = session.language.forceTranslate(LEVEL, data = arrayOf(level))
        val x = (canvas.width - canvas.width(text)) / 2
        val y = HudSpec.levelY(canvas.height)
        for ((dx, dy) in OUTLINE) canvas.text(text, x + dx, y + dy, 0xFF000000.toInt(), false)
        canvas.text(text, x, y, HudSpec.LEVEL_COLOR, false)
    }

    private fun drawBarForeground(canvas: HudCanvas) {
        if (bar != HudSpec.ContextualBar.LOCATOR) return
        val camera = session.camera.entity ?: return
        val view = context.camera.view.view
        val eye = view.eyePosition
        val yaw = VanillaMath.wrapDegrees(view.rotation.yaw)
        val pitch = view.rotation.pitch
        val feet = camera.physics.position
        val top = HudSpec.contextualBarY(canvas.height)
        val fov = context.camera.matrix.fov

        val dots = session.waypoints.values().filter { it.identity != camera.uuid }.map { it to distance(it, feet) }.sortedByDescending { it.second }
        for ((waypoint, distance) in dots) {
            val data = waypoint.data
            val target = target(waypoint, eye)
            val angle = when {
                data is WaypointS2CP.Data.Azimuth -> HudSpec.yawAngle(HudSpec.azimuthAngle(data.angle), yaw)
                target != null -> HudSpec.yawAngle(HudSpec.waypointAngle(eye.x - target.x, eye.z - target.z), yaw)
                else -> Float.NaN
            }
            if (!HudSpec.locatorVisible(angle)) continue
            val x = HudSpec.locatorDotX(canvas.width, angle)
            val color = waypoint.color ?: HudSpec.fallbackColor(HudSpec.waypointHash(waypoint.identity))
            canvas.sprite(HudSpec.dotSprite(HudSpec.styleSprite(styles[waypoint.style], distance)), x, top - 2, 9, 9, color)
            val direction = when (data) {
                is WaypointS2CP.Data.Position -> target?.let { projectedDirection(it, eye, yaw, pitch, fov) } ?: HudSpec.PitchDirection.NONE
                is WaypointS2CP.Data.Chunk, is WaypointS2CP.Data.Azimuth -> HudSpec.horizonDirection(pitch, fov)
                else -> HudSpec.PitchDirection.NONE
            }
            when (direction) {
                HudSpec.PitchDirection.DOWN -> canvas.sprite("hud/locator_bar_arrow_down", x + 1, top + 6, 7, 5)
                HudSpec.PitchDirection.UP -> canvas.sprite("hud/locator_bar_arrow_up", x + 1, top - 6, 7, 5)
                HudSpec.PitchDirection.NONE -> Unit
            }
        }
    }

    private fun target(waypoint: WaypointManager.Waypoint, eye: Vec3d): Vec3d? = when (val data = waypoint.data) {
        is WaypointS2CP.Data.Position -> {
            val entity = (waypoint.identity as? UUID)?.let { session.world.entities[it] }
            val info = entity?.renderInfo
            HudSpec.positionTarget(data.position, entity?.physics?.position, info?.previousPosition, session.ticker.timer.entity(entity != null && frozen(entity)), entity?.eyeHeight ?: 0.0f)
        }

        is WaypointS2CP.Data.Chunk -> Vec3d(data.chunk.x * 16 + 8.5, eye.y.toInt() + 0.5, data.chunk.y * 16 + 8.5)
        else -> null
    }

    private fun frozen(entity: Entity): Boolean = !session.world.runsNormally && entity !is PlayerEntity && !carriesPlayer(entity)

    private fun carriesPlayer(entity: Entity): Boolean = entity.attachment.passengerList.any { it is PlayerEntity || carriesPlayer(it) }

    private fun distance(waypoint: WaypointManager.Waypoint, feet: Vec3d): Float = when (val data = waypoint.data) {
        is WaypointS2CP.Data.Position -> HudSpec.positionDistance(data.position, feet)
        is WaypointS2CP.Data.Chunk -> HudSpec.chunkDistance(data.chunk.x, data.chunk.y, feet)
        else -> Float.POSITIVE_INFINITY
    }

    private fun projectedDirection(target: Vec3d, eye: Vec3d, yaw: Float, pitch: Float, fov: Float): HudSpec.PitchDirection {
        val far = max(session.world.view.viewDistance * 64, context.environment.profiles.rendering.sky.clouds.range * 16).toFloat()
        val (y, z) = HudSpec.projectWaypoint((target.x - eye.x).toFloat(), (target.y - eye.y).toFloat(), (target.z - eye.z).toFloat(), yaw, pitch, fov, far)
        return HudSpec.pitchDirection(y.toDouble(), z.toDouble())
    }

    private fun drawItemHotbar(canvas: HudCanvas, viewed: PlayerEntity) {
        val width = canvas.width
        val height = canvas.height
        val local = viewed is LocalPlayerEntity
        canvas.sprite("hud/hotbar", HudSpec.hotbarX(width), HudSpec.hotbarY(height), 182, 22)
        canvas.sprite("hud/hotbar_selection", HudSpec.selectionX(width, if (local) player.items.hotbar else 0), HudSpec.selectionY(height), 24, 23)

        val offhand = viewed.equipment[EquipmentSlots.OFF_HAND]
        val left = viewed.mainArm.opposite == Arms.LEFT
        if (offhand != null) {
            canvas.sprite(if (left) "hud/hotbar_offhand_left" else "hud/hotbar_offhand_right", HudSpec.offhandPlateX(width, left), HudSpec.offhandY(height), 29, 24)
        }
        for (slot in 0 until 9) {
            val stack = if (local) player.items.inventory.getHotbarSlot(slot) else if (slot == 0) viewed.equipment[EquipmentSlots.MAIN_HAND] else null
            drawItem(canvas, viewed, stack, HudSpec.itemX(width, slot), slot + 1)
        }
        if (offhand != null) drawItem(canvas, viewed, offhand, HudSpec.offhandItemX(width, left), 10)

        if (profile.attackIndicator == HudC.AttackIndicators.HOTBAR) {
            val strength = attackStrength()
            if (strength < 1.0f) {
                val progress = HudSpec.hotbarAttackProgress(strength)
                val x = HudSpec.hotbarAttackBackgroundX(width, viewed.mainArm == Arms.LEFT)
                val y = HudSpec.hotbarAttackBackgroundY(height)
                canvas.sprite("hud/hotbar_attack_indicator_background", x, y, 18, 18)
                canvas.sprite("hud/hotbar_attack_indicator_progress", 18, 18, 0, 18 - progress, x, y + 18 - progress, 18, progress)
            }
        }
    }

    private fun drawItem(canvas: HudCanvas, owner: PlayerEntity, stack: ItemStack?, x: Int, seed: Int) {
        if (stack == null) return
        val y = HudSpec.itemY(canvas.height)
        val position = canvas.offset + Vec2f(x, y)
        val pop = HudSpec.itemPop(stack.popTime, session.world.environment.partial)
        val offset = if (pop == null) position else canvas.offset + Vec2f(x + 8 - 8 * pop.x, y + 12 - 12 * pop.y)
        val size = pop?.let { ITEM_SIZE * it } ?: ITEM_SIZE
        val models = context.models.item.models
        if (models.loaded) {
            ItemStackDrawer.gui(context, models.resolve(stack, DisplayContext.GUI, owner, seed), stack, offset, size, canvas.consumer, canvas.options)
        } else {
            stack.item.getModel(session)?.let { it.render(guiRenderer, offset, canvas.consumer, canvas.options.glint(it.glint(stack, session.tags)), size, stack, context.tints.getItemTint(stack, owner)) }
        }

        val bar = ItemBarCalculator.evaluate(stack, session.registries)
        if (bar != null) {
            for (rect in HudSpec.itemBar(x, y, bar.width, bar.color)) {
                canvas.fill(rect[0], rect[1], rect[2], rect[3], rect[4])
            }
        }
        val fraction = player.items.cooldown.fraction(stack, session.world.environment.partial)
        if (fraction > 0.0f) {
            HudSpec.cooldownOverlay(y, fraction)?.let { (top, bottom) -> canvas.fill(x, top, x + 16, bottom, COOLDOWN_COLOR) }
        }
        if (stack.count != 1) {
            val count = RawItemElement.countText(stack.count)
            canvas.text(count, x + 17 - canvas.width(count), y + 9)
        }
    }

    private fun drawSelectedName(canvas: HudCanvas) {
        val timer = selectedName.timer
        val stack = selectedName.remembered ?: return
        if (timer <= 0) return
        val alpha = HudSpec.selectedNameAlpha(timer)
        if (alpha <= 0) return
        val name = selectedNameText(stack)
        val width = canvas.width(name)
        canvas.textWithBackdrop(name, (canvas.width - width) / 2, HudSpec.selectedNameY(canvas.height, player.localGamemode.survival), width, HudCanvas.alpha(alpha))
    }

    private fun tooltipContext() = ItemTooltipGenerator.TooltipContext(
        translator = session.language,
        registries = session.registries,
        tags = session.tags,
    )

    private var nameStack: ItemStack? = null
    private var nameLanguage: Translator? = null
    private var nameText: ChatComponent? = null

    /** The hover name of a selected stack, kept while it is selected so that dynamic parts of it are followed. */
    private fun selectedNameText(stack: ItemStack): ChatComponent {
        val text = nameText
        val language = session.language
        if (nameStack === stack && nameLanguage === language && text != null) return text
        nameStack = stack
        nameLanguage = language
        return ItemTooltipGenerator.styledHoverName(stack, tooltipContext()).also { nameText = it }
    }

    private fun attackStrength() = player.attackStrength(0.0f)

    companion object : HUDBuilder<LayoutedGUIElement<HotbarElement>> {
        override val identifier = libreblock("hotbar")
        private val LEVEL = minecraft("gui.experience.level")
        private val BUBBLE_POP = minecraft("ui.hud.bubble_pop")
        private val OUTLINE = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        private const val MAX_AIR = 300
        private const val FULLY_FROZEN = 140

        /** Health and absorption up to which the hearts shake. */
        private const val LOW_HEALTH = 4
        const val MAX_FOOD = 20
        private const val DEFAULT_SATURATION = 5.0f
        private val ITEM_SIZE = Vec2f(16, 16)
        private const val COOLDOWN_COLOR = 0x7FFFFFFF
        val LEVEL_COLOR = "#80ff20".rgba()

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<HotbarElement> {
            return LayoutedGUIElement(HotbarElement(guiRenderer))
        }
    }
}
