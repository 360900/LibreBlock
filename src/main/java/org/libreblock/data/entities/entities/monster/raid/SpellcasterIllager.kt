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
package org.libreblock.data.entities.entities.monster.raid

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.colorData
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.SineTable

abstract class SpellcasterIllager(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractIllager(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val spellId: Byte
        get() = data.get(SPELL_DATA, 0.toByte())

    @get:SynchronizedEntityData
    val spell: Spells
        get() = Spells.VALUES.getOrNull(spellId.toInt()) ?: Spells.NONE

    val casting: Boolean get() = spellId > 0

    /** Spell particles while casting (entity/combat-visuals 30). */
    override fun tick() {
        super.tick()
        if (!casting) return
        val rgb = SPELL_COLORS[spellId.toInt()] ?: DEFAULT_SPELL_COLOR
        val data = colorData(EntityEffects.ENTITY_EFFECT, (0xFF shl 24) or ((rgb[0] * 255.0f).toInt() shl 16) or ((rgb[1] * 255.0f).toInt() shl 8) or (rgb[2] * 255.0f).toInt())
        val a = bodyYaw * K_F + SineTable.cos((age * 0.6662f).toDouble()) * 0.25f
        val scale = sizeScale.toDouble()
        val dx = SineTable.cos(a.toDouble()).toDouble() * (0.6 * scale)
        val dz = SineTable.sin(a.toDouble()).toDouble() * (0.6 * scale)
        val position = physics.position
        val y = position.y + 1.8 * scale
        particle(EntityEffects.ENTITY_EFFECT, Vec3d(position.x + dx, y, position.z + dz), data = data)
        particle(EntityEffects.ENTITY_EFFECT, Vec3d(position.x - dx, y, position.z - dz), data = data)
    }

    enum class Spells {
        NONE,
        SUMMON_VEX,
        FANGS,
        WOLOLO,
        DISAPPEAR,
        BLINDNESS,
        ;

        companion object : ValuesEnum<Spells> {
            override val VALUES: Array<Spells> = values()
            override val NAME_MAP: Map<String, Spells> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object {
        val SPELL_DATA = EntityDataField("SPELLCASTER_ILLAGER_SPELL")
        private const val K_F = 0.017453292f
        private val DEFAULT_SPELL_COLOR = floatArrayOf(0.0f, 0.0f, 0.0f)
        private val SPELL_COLORS = mapOf(
            1 to floatArrayOf(0.7f, 0.7f, 0.8f),
            2 to floatArrayOf(0.4f, 0.3f, 0.35f),
            3 to floatArrayOf(0.7f, 0.5f, 0.2f),
            4 to floatArrayOf(0.3f, 0.3f, 0.8f),
            5 to floatArrayOf(0.1f, 0.1f, 0.2f),
        )
    }
}
