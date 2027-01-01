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

package org.libreblock.util.json

import com.fasterxml.jackson.databind.InjectableValues
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.types.offline.OfflineAccount
import kotlin.test.assertEquals

class AccountDeserializerTest {
    private val injected = InjectableValues.Std().addValue(ProfileStorage::class.java, null)

    private fun read(json: JsonNode) = Jackson.MAPPER.reader(injected).forType(Account::class.java).readValue<Account>(json)

    @Test
    fun `id and type are saved but not read back into the final fields`() {
        val json = Jackson.MAPPER.valueToTree<ObjectNode>(OfflineAccount("Tester", null))
        assertEquals("Tester", json["id"].textValue())
        assertEquals(OfflineAccount.identifier.toString(), json["type"].textValue())

        json.put("id", "Other")
        val account = read(json)
        assertEquals("Tester", account.username)
        assertEquals("Tester", account.id)
        assertEquals(OfflineAccount.identifier, account.type)
    }
}
