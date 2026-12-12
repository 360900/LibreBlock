/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer.management

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import org.libreblock.util.json.Jackson

/** JSON-RPC 2.0 frames of the server management protocol (spec protocol/server-management D, H). */
object ManagementMessages {
    const val VERSION = "2.0"
    const val NAMESPACE = "minecraft"
    const val NOTIFICATION = "$NAMESPACE:notification/"
    const val MAX_MESSAGE = 65536
    const val DISCOVER = "rpc.discover"

    val MAPPER = Jackson.MAPPER.copy().apply {
        propertyNamingStrategy = PropertyNamingStrategies.LOWER_CAMEL_CASE
        setSerializationInclusion(JsonInclude.Include.NON_NULL)
    }

    fun method(name: String): String = if (':' in name || name == DISCOVER) name else "$NAMESPACE:$name"

    /** A request; [params] null sends none, a map sends named parameters. */
    fun request(id: Long?, method: String, params: Map<String, Any?>? = null): String {
        val node = JsonNodeFactory.instance.objectNode().put("jsonrpc", VERSION)
        if (id == null) node.putNull("id") else node.put("id", id)
        node.put("method", method(method))
        if (params != null) node.set<JsonNode>("params", MAPPER.valueToTree(params))
        return node.toString()
    }

    fun decode(text: String): List<ManagementMessage> {
        val node = try {
            MAPPER.readTree(text)
        } catch (error: Exception) {
            throw ManagementProtocolException("Not JSON: ${error.message}")
        } ?: throw ManagementProtocolException("Empty message")
        return if (node.isArray) node.map(::message) else listOf(message(node))
    }

    private fun message(node: JsonNode): ManagementMessage {
        if (node !is ObjectNode) throw ManagementProtocolException("Not an object: $node")
        val id = node["id"]?.takeUnless { it.isNull }
        val method = node["method"]
        val error = node["error"]
        return when {
            method != null && error == null && !node.has("result") -> {
                val name = method.asText()
                if (id != null || !name.startsWith(NOTIFICATION)) throw ManagementProtocolException("The server sent a request: $node")
                val params = node["params"]
                ManagementMessage.Notification(name.removePrefix(NOTIFICATION), if (params != null && params.isArray && params.size() > 0) params[0] else params?.takeUnless { it.isArray })
            }

            error != null && method == null && !node.has("result") -> ManagementMessage.Error(id, ManagementException(error["code"]?.asInt() ?: 0, error["message"]?.asText() ?: "", error["data"]?.asText()))
            node.has("result") && method == null && error == null -> ManagementMessage.Result(id, node["result"])
            else -> throw ManagementProtocolException("Unknown message: $node")
        }
    }
}

sealed interface ManagementMessage {
    data class Result(val id: JsonNode?, val result: JsonNode) : ManagementMessage
    data class Error(val id: JsonNode?, val error: ManagementException) : ManagementMessage
    data class Notification(val name: String, val params: JsonNode?) : ManagementMessage
}

class ManagementException(val code: Int, message: String, val data: String? = null) : RuntimeException(if (data.isNullOrBlank()) "$message ($code)" else "$message ($code): $data") {
    val error: String = message

    companion object {
        const val PARSE_ERROR = -32700
        const val INVALID_REQUEST = -32600
        const val METHOD_NOT_FOUND = -32601
        const val INVALID_PARAMS = -32602
        const val INTERNAL_ERROR = -32603
    }
}

open class ManagementProtocolException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
