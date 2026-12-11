/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.entities.damage

import de.bixilon.kutil.primitive.DoubleUtil.toDouble
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec

class DamageType(
    override val identifier: ResourceLocation,
    val exhaustion: Double,
    val messageId: String?,
    val scaling: String?,
    val effects: String? = null,
) : RegistryItem() {
    /** The hurt sound players play for this type's effects (data/synced-registries, 5.6). */
    val hurtSound: ResourceLocation get() = HURT_SOUNDS[effects] ?: HURT_SOUNDS["hurt"]!!

    companion object : IdentifierCodec<DamageType> {
        private val HURT_SOUNDS = mapOf(
            "hurt" to "hurt", "thorns" to "hurt", "drowning" to "hurt_drown", "burning" to "hurt_on_fire", "poking" to "hurt_sweet_berry_bush", "freezing" to "hurt_freeze",
        ).mapValues { minecraft("entity.player.${it.value}") }

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): DamageType {
            return DamageType(
                identifier = identifier,
                exhaustion = data["exhaustion"]?.toDouble() ?: 0.0,
                messageId = data["message_id"]?.toString(),
                scaling = data["scaling"]?.toString(),
                effects = data["effects"]?.toString()?.removePrefix("minecraft:"),
            )
        }
    }
}
