/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.entities.player.local

import org.libreblock.protocol.PlayerPublicKey
import java.security.PrivateKey
import java.security.PublicKey
import java.time.Instant

class PlayerPrivateKey(
    val expiresAt: Instant,
    val signature: ByteArray,
    val private: PrivateKey,
    val public: PublicKey,
) {
    val playerKey: PlayerPublicKey = PlayerPublicKey(expiresAt, public, signature)
}
