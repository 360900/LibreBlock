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

package org.libreblock.gui.rendering.entities.feature.text.name

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Unreachable
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.EvokerFangs
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.NameTagLogic
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class EntityNameFeature(renderer: EntityRenderer<*>) : BillboardTextFeature(renderer, null) {
    private var delta = Duration.ZERO
    private var captured = false

    init {
        renderer.entity::customName.observe(this) { delta = Duration.ZERO }
    }

    /** other/gaps-14 Edge case 9: keeps [text] and the [discrete] flag captured when an item pickup animation starts. */
    fun capture(text: ChatComponent?, discrete: Boolean) {
        captured = true
        this.text = text
        capturedDiscrete = discrete
    }

    override fun update(delta: Duration) {
        this.delta += delta
        if (this.delta >= UPDATE_INTERVAL && !captured) {
            updateName()
            this.delta = Duration.ZERO
        }
        super.update(delta)
    }

    /** A closed renderer gate or the hidden HUD (other/corrections-1 statement 5) hides the tag and has the name computed on the first frame it opens. */
    override fun isVisible(): Boolean {
        if (renderer.showsName && !renderer.renderer.hudHidden) return super.isVisible()
        delta = UPDATE_INTERVAL
        return false
    }

    private fun updateName() {
        this.text = getEntityName()
    }

    private fun Entity.getName(invisible: Boolean): ChatComponent? {
        if (invisible) return null
        if (this.isNameVisible || isTargeted()) return name
        return null
    }

    private fun LivingEntity.isNameHidden(invisible: Boolean): Boolean {
        if (this.primaryPassenger != null || invisible) return true
        val renderer = this@EntityNameFeature.renderer.renderer
        val profile = renderer.profile.features.name
        return this === renderer.session.camera.entity && (!renderer.context.camera.view.view.renderSelf || !profile.local)
    }

    private fun LivingEntity.getName(invisible: Boolean): ChatComponent? {
        if (isNameHidden(invisible) || !this.isNameVisible) return null
        return this.name
    }

    /** Mobs and avatars: the living rule, then show name or a targeted custom name (entity/client-entities 54). */
    private fun LivingEntity.getMobName(invisible: Boolean): ChatComponent? {
        if (isNameHidden(invisible)) return null
        if (this.isNameVisible) return this.name ?: session.language.translate(type.translationKey)
        return customName?.takeIf { isTargeted() }
    }

    private fun ArmorStand.getName(): ChatComponent? {
        if (!isNameVisible) return null

        return customName
    }

    /** other/gaps-13 4.6: the custom name visible flag alone shows the display name; the invisible flag is ignored. */
    private fun EvokerFangs.getName(): ChatComponent? {
        if (!isNameVisible && (customName == null || !isTargeted())) return null
        return displayName
    }

    private fun ItemFrame.getName(): ChatComponent? {
        if (!isTargeted()) return null
        val item = this.item ?: return null

        return item.display.displayName
    }

    private fun getEntityName(): ChatComponent? {
        val profile = renderer.renderer.profile.features.name
        if (!profile.enabled) return null

        val entity = renderer.entity

        if (!isInRenderDistance() || !NameTagLogic.discreteGate(entity is LivingEntity, entity is ArmorStand, discrete, renderer.nameDistance2)) return null

        val invisible = isInvisible()

        return when (renderer.entity) {
            is ItemFrame -> renderer.entity.getName()
            is ArmorStand -> renderer.entity.getName()
            is EvokerFangs -> renderer.entity.getName()
            is Mob, is Avatar -> renderer.entity.unsafeCast<LivingEntity>().getMobName(invisible)
            is LivingEntity -> renderer.entity.getName(invisible)
            else -> renderer.entity.getName(invisible)
        }
    }

    private fun isInvisible(): Boolean {
        val camera = renderer.renderer.session.camera.entity
        val entity = renderer.entity
        val invisible = !entity.isVisibleTo(camera)

        if (entity !is PlayerEntity) return invisible
        val team = entity.additional.team ?: return invisible
        val name = team.visibility.name

        when (name) {
            NameTagVisibilities.ALWAYS -> return invisible
            NameTagVisibilities.NEVER -> return true
            else -> Unit
        }

        val cTeam = camera.nullCast<PlayerEntity>()?.additional?.team ?: return invisible
        val sameTeam = team.name == cTeam.name


        return when (name) {
            NameTagVisibilities.HIDE_FOR_ENEMIES -> !sameTeam || (team.visibility.invisibleTeam && invisible)
            NameTagVisibilities.HIDE_FOR_MATES -> sameTeam || invisible
            else -> Unreachable()
        }
    }

    /** rendering/entity-models 7: below the name tag distance attribute of a living entity, 64 blocks for any other. */
    override fun isInRenderDistance(): Boolean {
        val distance = renderer.entity.nullCast<LivingEntity>()?.attributes?.get(MinecraftAttributes.NAME_TAG_DISTANCE) ?: DISTANCE
        return NameTagLogic.within(renderer.nameDistance2, distance)
    }

    private fun isTargeted(): Boolean {
        val camera = renderer.renderer.session.camera
        val target = camera.target.target
        if (target !is EntityTarget || target.entity !== renderer.entity) return false

        val distance = camera.entity.nullCast<LocalPlayerEntity>()?.reachDistance ?: 3.0
        if (target.distance > distance) return false
        return true
    }

    companion object {
        const val DISTANCE = 64.0
        val UPDATE_INTERVAL = 200.milliseconds
    }
}
