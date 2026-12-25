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

package org.libreblock.data.chat.signature

import org.libreblock.util.account.minecraft.MinecraftPrivateKey
import org.libreblock.util.json.Jackson
import org.testng.SkipException

object SignatureTestUtil {
    /** Tests that need it are skipped without it */
    val key: MinecraftPrivateKey by lazy {
        val string = System.getenv("CHAT_SIGNATURE_PRIVATE_KEY") ?: throw SkipException("Can not find private key! Skipping chat signature tests")
        Jackson.MAPPER.readValue(string, MinecraftPrivateKey::class.java)
    }
}
