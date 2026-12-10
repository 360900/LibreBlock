/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.registries.jukebox

import de.bixilon.kutil.primitive.FloatUtil.toFloat
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.data.text.ChatComponent
import org.libreblock.util.KUtil.toResourceLocation

/** A jukebox song registry entry; level event 1010 selects one by registry id. */
data class JukeboxSong(
    override val identifier: ResourceLocation,
    val soundEvent: ResourceLocation,
    val description: ChatComponent,
    val lengthSeconds: Float,
    val comparatorOutput: Int,
    private val rawDescription: Any? = null,
) : RegistryItem() {
    fun translatedDescription(translator: Translator): ChatComponent {
        return rawDescription?.let { ChatComponent.of(it, translator = translator) } ?: description
    }

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<JukeboxSong> {
        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): JukeboxSong {
            val description = data["description"]
            return JukeboxSong(
                identifier = identifier,
                soundEvent = data["sound_event"].toString().toResourceLocation(),
                description = ChatComponent.of(description),
                lengthSeconds = data["length_in_seconds"]?.toFloat() ?: 0.0f,
                comparatorOutput = data["comparator_output"]?.toInt() ?: 0,
                rawDescription = description,
            )
        }
    }
}
