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

package org.libreblock.gui.rendering.particle

import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.types.ItemPickupParticle
import org.libreblock.modding.event.events.CollectItemAnimationEvent
import org.libreblock.modding.event.events.ExplosionEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession

object DefaultParticleBehavior {

    fun register(session: PlaySession, renderer: ParticleRenderer) {
        val profile = renderer.context.environment.profiles.particle
        session.explosion(renderer, profile)
        renderer.context.events.listen<CollectItemAnimationEvent> { renderer.add(ItemPickupParticle(session, it.collectedEntity, it.collector)) }
    }

    private fun PlaySession.explosion(renderer: ParticleRenderer, profile: ParticleProfile) {
        val explosion = registries.particleType[EXPLOSION] ?: return
        val emitter = registries.particleType[EXPLOSION_EMITTER] ?: return

        renderer.context.events.listen<ExplosionEvent> {
            if (!profile.types.explosions) {
                return@listen
            }
            renderer.insert(this, if (it.power >= 2.0f) emitter else explosion, it.position)
        }
    }

    private val EXPLOSION = minecraft("explosion")
    private val EXPLOSION_EMITTER = minecraft("explosion_emitter")
}
