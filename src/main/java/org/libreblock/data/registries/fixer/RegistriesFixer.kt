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

package org.libreblock.data.registries.fixer

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.AttributeType
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.registries.Registries
import org.libreblock.modding.event.events.loading.RegistriesLoadEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession

object RegistriesFixer {

    fun register(session: PlaySession) {
        session.events.listen<RegistriesLoadEvent> {
            if (it.state != RegistriesLoadEvent.States.POST) {
                return@listen
            }
            it.registries.fixPlayerSpeed()
        }
    }


    private fun Registries.fixPlayerSpeed() {
        // old pixlyzer generated all attributes mostly wrong
        entityType[PlayerEntity]?.attributes?.unsafeCast<MutableMap<AttributeType, Double>>()?.put(MinecraftAttributes.MOVEMENT_SPEED, 0.1f.toDouble())
    }
}
