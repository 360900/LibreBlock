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
package org.libreblock.data.entities.entities.item

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.damage.DamageSource
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.physics.entities.item.ItemEntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import kotlin.math.PI

class ItemEntity(
    session: PlaySession,
    entityType: EntityType,
    data: EntityData,
    position: Vec3d,
    rotation: EntityRotation,
    bobOffset: Float? = null,
) : Entity(session, entityType, data, position, rotation) {
    override val simulatedEverywhere: Boolean get() = true

    /** Bob and spin phase, drawn at spawn (rendering/entity-models behavior 90). */
    val bobOffset = bobOffset ?: (random.nextFloat() * (2 * PI).toFloat())

    @get:SynchronizedEntityData
    val stack: ItemStack? by data(ITEM_DATA, null)

    init {
        data.observe<ItemStack>(ITEM_DATA) { if (it == null) discard() }
    }


    private fun isDamageResistant(type: DamageType): Boolean {
        val types = InteractionComponents.map(stack, DAMAGE_RESISTANT, session.registries)?.get("types") as? Codecs.IdSet ?: return false
        types.tag?.let { return session.tags.isIn(Entity.DAMAGE_TYPE, ResourceLocation.of(it.removePrefix("#")), type) }
        return types.ids?.contains(session.registries.damageType.getId(type)) == true
    }

    /** entity/types, Fire immunity: immune while the stack's `minecraft:damage_resistant` holds `minecraft:in_fire`. */
    override val isFireImmune: Boolean
        get() = session.registries.damageType[IN_FIRE]?.let(::isDamageResistant) ?: false

    fun canBeHurtBy(source: DamageSource) = !isDamageResistant(source.type)

    /** This item entity's look at this moment, which the pickup animation flies (other/gaps-7 statement 25). */
    fun copy() = ItemEntity(session, type, EntityData(session), physics.position, physics.rotation, bobOffset).also {
        it.init()
        it.data[ITEM_DATA] = stack
        it.age = age
    }

    override fun onAttack(attacker: Entity): Boolean {
        return false
    }

    override fun createPhysics() = ItemEntityPhysics(this)

    companion object : EntityFactory<ItemEntity> {
        override val identifier = minecraft("item")
        val ITEM_DATA = EntityDataField("ITEM_ITEM")
        private val DAMAGE_RESISTANT = minecraft("damage_resistant")
        private val IN_FIRE = minecraft("in_fire")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ItemEntity {
            return ItemEntity(session, entityType, data, position, rotation)
        }
    }
}
