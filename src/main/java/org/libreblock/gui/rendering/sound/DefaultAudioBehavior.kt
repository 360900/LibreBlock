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

package org.libreblock.gui.rendering.sound

import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.modding.event.events.ExplosionEvent
import org.libreblock.modding.event.events.PlaySoundEvent
import org.libreblock.modding.event.listener.CallbackEventListener
import org.libreblock.modding.event.master.AbstractEventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

object DefaultAudioBehavior {
    private val random = Random()
    private val ENTITY_GENERIC_EXPLODE = minecraft("entity.generic.explode")

    fun register(session: PlaySession, events: AbstractEventMaster) {
        val world = session.world
        val invokers = listOf(
            CallbackEventListener.of<PlaySoundEvent> { world.audio?.play(it.soundEvent, it.position, it.volume, it.pitch, it.category ?: SoundCategories.BLOCK, it.seed) },
            CallbackEventListener.of<ExplosionEvent> { world.audio?.play(ENTITY_GENERIC_EXPLODE, it.position, 4.0f, (1.0f + (random.nextFloat() - random.nextFloat()) * 0.2f) * 0.7f) },
        )

        events.register(*invokers.toTypedArray())
    }
}
