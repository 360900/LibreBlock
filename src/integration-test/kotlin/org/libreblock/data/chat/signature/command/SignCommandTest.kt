/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.chat.signature.command

import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.parser.minecraft.message.MessageParser
import org.libreblock.commands.stack.CommandStack
import org.libreblock.data.chat.signature.SignatureTestUtil
import org.libreblock.data.chat.signature.signer.DummyMessageSigner
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.time.Instant

@Test(groups = ["command", "signature"], dependsOnGroups = ["private_key"])
class SignCommandTest {

    fun basicTest() {
        val stack = CommandStack(SessionTestUtil.createSession())
        stack.push(LiteralNode("unsigned"), "unsigned")
        stack.push(ArgumentNode("message", MessageParser), "hi there. I am Moritz!")

        val signature = stack.sign(DummyMessageSigner, SignatureTestUtil.key.pair.private, 0L, Instant.MIN)
        assertEquals(signature.size, 1)
        assertEquals(signature["message"], "hi there. I am Moritz!".encodeNetwork())
    }
}
