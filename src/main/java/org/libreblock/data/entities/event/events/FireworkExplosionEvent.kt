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

package org.libreblock.data.entities.event.events

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.projectile.FireworkRocketEntity
import org.libreblock.data.entities.event.EntityEvent
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.types.FireworkExplosion
import org.libreblock.gui.rendering.particle.types.FireworkParticles

/** Entity event 17 of spec `entity/client-entities`: the firework explosion of spec `rendering/particles`, rule 99. */
object FireworkExplosionEvent : EntityEvent<FireworkRocketEntity> {
    override val identifier = minecraft("firework_explosion")
    private val FIREWORKS = minecraft("fireworks")

    override fun handle(entity: FireworkRocketEntity) {
        val position = entity.physics.position
        val velocity = entity.physics.velocity
        FireworkParticles.explode(entity.session, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z, explosions(entity.fireworkItem), true)
    }

    fun explosions(stack: ItemStack?): List<FireworkExplosion> {
        val fireworks = stack?.components?.get(FIREWORKS)?.unsafeCast<Map<String, Any?>>() ?: return emptyList()
        val explosions = fireworks["explosions"]?.unsafeCast<List<Map<String, Any?>>>() ?: return emptyList()
        return explosions.map { explosion(it) }
    }

    fun explosion(data: Map<String, Any?>) = FireworkExplosion(
        FireworkExplosion.Shapes.entries.getOrElse(data["shape"] as Int) { FireworkExplosion.Shapes.SMALL_BALL },
        data["colors"]?.unsafeCast<List<Int>>()?.toIntArray() ?: IntArray(0),
        data["fade_colors"]?.unsafeCast<List<Int>>()?.toIntArray() ?: IntArray(0),
        data["has_trail"] == true,
        data["has_twinkle"] == true,
    )
}
