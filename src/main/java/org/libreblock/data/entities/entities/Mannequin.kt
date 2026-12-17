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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

class Mannequin(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Avatar(session, entityType, data, position, rotation) {

    override val defaultSkinParts: Int get() = 0x7F

    @get:SynchronizedEntityData
    val profile: Map<String, Any?>?
        get() = data.get(PROFILE_DATA, null)

    @get:SynchronizedEntityData
    val isImmovable: Boolean
        get() = data.getBoolean(IMMOVABLE_DATA, false)

    // Metadata can clear the description; absent until then means the default label.
    private var descriptionCleared = false

    @Volatile
    var profileRevision: Long = 0
        private set

    init {
        data.observe<ChatComponent>(DESCRIPTION_DATA) { descriptionCleared = it == null }
        data.observe<Any>(PROFILE_DATA) { profileRevision++ }
    }

    @get:SynchronizedEntityData
    val description: ChatComponent?
        get() = if (descriptionCleared) null else data.get<ChatComponent?>(DESCRIPTION_DATA, null) ?: session.language.forceTranslate(DEFAULT_DESCRIPTION)

    override fun tick() {
        super.tick()
        cloak.tick(physics.position, isFlyingWithElytra)
    }

    override val dimensions: Vec2f
        get() = getDimensions(pose ?: Poses.STANDING) ?: Vec2f(type.width, type.height)

    override fun getDimensions(pose: Poses): Vec2f? {
        if (pose == Poses.DYING || pose == Poses.SLEEPING) return DIMENSIONS[pose]
        val size = if (pose == Poses.SNEAKING) SNEAKING else DIMENSIONS[pose] ?: DIMENSIONS[Poses.STANDING]!!
        return size.times(sizeScale)
    }

    override val eyeHeight: Float
        get() = when (pose) {
            Poses.SLEEPING -> 0.2f
            Poses.DYING -> 1.62f
            Poses.SNEAKING -> 1.27f * sizeScale
            Poses.ELYTRA_FLYING, Poses.SWIMMING, Poses.SPIN_ATTACK -> 0.4f * sizeScale
            else -> 1.62f * sizeScale
        }

    companion object : EntityFactory<Mannequin> {
        override val identifier = minecraft("mannequin")
        private val PROFILE_DATA = EntityDataField("MANNEQUIN_PROFILE")
        private val IMMOVABLE_DATA = EntityDataField("MANNEQUIN_IMMOVABLE")
        val DESCRIPTION_DATA = EntityDataField("MANNEQUIN_DESCRIPTION")
        private val DEFAULT_DESCRIPTION = minecraft("entity.minecraft.mannequin.label")

        private val SNEAKING = Vec2f(0.6f, 1.5f)
        private val DIMENSIONS: Map<Poses, Vec2f> = EnumMap(mapOf(
            Poses.STANDING to Vec2f(0.6f, 1.8f),
            Poses.SLEEPING to Vec2f(0.2f, 0.2f),
            Poses.ELYTRA_FLYING to Vec2f(0.6f, 0.6f),
            Poses.SWIMMING to Vec2f(0.6f, 0.6f),
            Poses.SPIN_ATTACK to Vec2f(0.6f, 0.6f),
            Poses.DYING to Vec2f(0.2f, 0.2f),
        ))

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Mannequin {
            return Mannequin(session, entityType, data, position, rotation)
        }
    }
}
