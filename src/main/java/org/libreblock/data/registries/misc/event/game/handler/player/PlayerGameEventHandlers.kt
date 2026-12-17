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

package org.libreblock.data.registries.misc.event.game.handler.player

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.game.GameEventHandler
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.GameEventS2CP

/** Game event 0 (other/gaps-7 statement 38). */
object NoRespawnBlockHandler : GameEventHandler {
    override val identifier = minecraft("no_respawn_block")

    override fun handle(data: Float, session: PlaySession) {
        session.chat.system(ChatComponent.of(mapOf("translate" to "block.minecraft.spawn.not_valid"), session.languageView))
    }
}

/** Game event 6 (other/gaps-7 statements 39 and 43). */
object ArrowHitPlayerHandler : GameEventHandler {
    override val identifier = minecraft("arrow_hit_player")
    private val SOUND = minecraft("entity.arrow.hit_player")

    override fun handle(data: Float, session: PlaySession) {
        val player = session.player
        val position = player.physics.position
        session.world.audio?.playLevel(SOUND, Vec3d(position.x, position.y + player.eyeHeight.toDouble(), position.z), SoundCategories.PLAYER, 0.18f, 0.45f, seed = session.world.soundSeeds.nextLong())
    }
}

/** Game event 9 (other/gaps-7 statements 40 and 43). */
object PufferfishStingHandler : GameEventHandler {
    override val identifier = minecraft("pufferfish_sting")
    private val SOUND = minecraft("entity.puffer_fish.sting")

    override fun handle(data: Float, session: PlaySession) {
        session.world.audio?.playLevel(SOUND, session.player.physics.position, SoundCategories.NEUTRAL, 1.0f, 1.0f, seed = session.world.soundSeeds.nextLong())
    }
}

/** Game event 10 (other/gaps-7 statements 42 and 43). */
object ElderGuardianEffectHandler : GameEventHandler {
    override val identifier = minecraft("elder_guardian_effect")
    private val PARTICLE = minecraft("elder_guardian")
    private val SOUND = minecraft("entity.elder_guardian.curse")

    override fun handle(data: Float, session: PlaySession) {
        val position = session.player.physics.position
        session.world.particle?.insert(session, PARTICLE, position)
        if (GameEventS2CP.rounded(data) != 1) return
        session.world.audio?.playLevel(SOUND, position, SoundCategories.HOSTILE, 1.0f, 1.0f, seed = session.world.soundSeeds.nextLong())
    }
}

/** Game event 12 (other/gaps-7 statement 45). */
object LimitedCraftingHandler : GameEventHandler {
    override val identifier = minecraft("limited_crafting")

    override fun handle(data: Float, session: PlaySession) {
        session.player.limitedCrafting = data == 1.0f
    }
}
