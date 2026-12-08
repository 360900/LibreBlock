/*
 * OpenBlock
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
package org.openblock.data.entities.entities.player.local

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.openblock.data.abilities.Gamemodes
import org.openblock.data.accounts.Account
import org.openblock.data.container.equipment.EntityEquipment
import org.openblock.data.entities.EntityRotation
import org.openblock.data.entities.Poses
import org.openblock.data.entities.data.EntityData
import org.openblock.data.entities.entities.player.Arms
import org.openblock.data.entities.entities.player.Hands
import org.openblock.data.entities.entities.player.PlayerEntity
import org.openblock.data.entities.entities.player.additional.PlayerAdditional
import org.openblock.data.entities.entities.player.compass.CompassPosition
import org.openblock.data.registries.effects.attributes.integrated.IntegratedAttributeModifiers
import org.openblock.gui.rendering.entities.EntitiesRenderer
import org.openblock.gui.rendering.entities.factory.EntityModelFactory
import org.openblock.gui.rendering.entities.renderer.living.player.LocalPlayerRenderer
import org.openblock.input.camera.MovementInputActions
import org.openblock.input.camera.PlayerMovementInput
import org.openblock.physics.ItemUsing
import org.openblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.openblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class LocalPlayerEntity(
    account: Account,
    session: PlaySession,
    val keyManagement: SignatureKeyManagement,
) : PlayerEntity(session, session.registries.entityType[identifier]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional(account.username, ping = 0, properties = account.properties)), EntityModelFactory<LocalPlayerEntity> {
    var healthCondition by observed(HealthCondition())
    var experienceCondition by observed(ExperienceCondition())
    var compass by observed(CompassPosition())

    var abilities by observed(Abilities())
    var using: ItemUsing? by observed(null)


    val items = PlayerItemManager(this)
    override val equipment: EntityEquipment = EntityEquipment(this, items.inventory.equipment)

    var input = PlayerMovementInput()
    var inputActions = MovementInputActions()

    override val clientControlled get() = true
    override val canRaycast get() = false

    override var pose: Poses? = Poses.STANDING


    override val hasGravity: Boolean
        get() = !abilities.flying

    override val uuid: UUID
        get() = super.uuid ?: session.account.uuid

    override var id: Int = -1

    override var isSprinting: Boolean = false
        set(value) {
            if (value == field) {
                return
            }
            attributes -= IntegratedAttributeModifiers.SPRINT_SPEED_BOOST

            if (value) {
                attributes += IntegratedAttributeModifiers.SPRINT_SPEED_BOOST
            }
            field = value
        }

    override val isSneaking: Boolean
        get() = input.sneak

    val reachDistance: Double
        get() = if (gamemode == Gamemodes.CREATIVE) 5.0 else 4.5

    override fun tick() {
        if (session.world.chunks[physics.positionInfo.chunkPosition] == null) { // TODO: Optimize
            // chunk not loaded, so we don't tick?
            return
        }
        super.tick()
    }

    override fun draw(time: ValueTimeMark) = Unit

    fun _draw(time: ValueTimeMark) {
        super.draw(time)
    }

    override val health: Double
        get() = healthCondition.hp.toDouble()

    override val mainArm: Arms
        get() = session.profiles.session.mainArm

    override val usingHand: Hands?
        get() = using?.hand

    override fun createPhysics() = LocalPlayerPhysics(this)
    override fun physics(): LocalPlayerPhysics = super.physics().unsafeCast()
    override fun create(renderer: EntitiesRenderer) = LocalPlayerRenderer(renderer, this)


    override fun updateSkinParts(flags: Int) = Unit // server can not update our own skin parts
}
