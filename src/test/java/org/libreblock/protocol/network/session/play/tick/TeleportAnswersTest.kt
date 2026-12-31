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

package org.libreblock.protocol.network.session.play.tick

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.EntityRotation
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TeleportAnswersTest {

    @Test
    fun `what a listener sends while the last held back packet goes out is sent`() {
        val sent: MutableList<C2SPacket> = mutableListOf()
        lateinit var answers: TeleportAnswers
        val loaded = PlayerLoadedC2SP()
        answers = TeleportAnswers { sent += it; if (it is ClientTickEndC2SP) answers.send(loaded) }
        val confirm = ConfirmTeleportC2SP(1, Vec3d.EMPTY, EntityRotation.EMPTY)
        val end = ClientTickEndC2SP()

        answers.confirm(confirm, 1000L)
        answers.follow { end }
        answers.flush()

        assertEquals<List<C2SPacket>>(listOf(confirm, end, loaded), sent)
        assertFalse(answers.holding)
    }
}
