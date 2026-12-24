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

package org.libreblock.util.json

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.json.JsonReadFeature
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.MapperFeature
import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.databind.type.MapType
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import org.libreblock.util.json.time.DurationSerializer
import org.libreblock.util.json.time.InstantSerializer
import org.libreblock.util.json.vec.Vec2fSerializer
import org.libreblock.util.json.vec.Vec2iSerializer
import org.libreblock.util.json.vec.Vec3fSerializer
import org.libreblock.util.json.vec.Vec4fSerializer

object Jackson {
    val MAPPER = JsonMapper.builder()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        .disable(JsonParser.Feature.AUTO_CLOSE_SOURCE)
        .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
        .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
        .build()
        .registerModule(
            KotlinModule.Builder()
                .withReflectionCacheSize(512)
                .configure(KotlinFeature.NullToEmptyCollection, false)
                .configure(KotlinFeature.NullToEmptyMap, false)
                .configure(KotlinFeature.NullIsSameAsDefault, false)
                .configure(KotlinFeature.SingletonSupport, false)
                .configure(KotlinFeature.NewStrictNullChecks, false)
                .build()
        )
        .registerModule(JavaTimeModule())
        .registerModule(ResourceLocationSerializer)
        .registerModule(AccountDeserializer)
        .registerModule(RGBColorSerializer)
        .registerModule(ChatComponentColorSerializer)
        .registerModule(FaceUVDeserializer)

        .registerModule(Vec2fSerializer)
        .registerModule(Vec2iSerializer)
        .registerModule(Vec3fSerializer)
        .registerModule(Vec4fSerializer)

        .registerModule(InstantSerializer)
        .registerModule(DurationSerializer)
        .setDefaultMergeable(true)
        .apply { configOverride(List::class.java).setMergeable(false) } // a list in the file replaces the default one
        .apply { configOverride(Set::class.java).setMergeable(false) }
        .apply {
            propertyNamingStrategy = PropertyNamingStrategies.SNAKE_CASE
        }

    val MAPPER_LENIENT = MAPPER.copy().apply { enable(JsonReadFeature.ALLOW_UNQUOTED_FIELD_NAMES.mappedFeature()); enable(JsonReadFeature.ALLOW_SINGLE_QUOTES.mappedFeature()) }

    val STRICT = JsonMapper.builder()
        .disable(JsonParser.Feature.AUTO_CLOSE_SOURCE)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build()


    val JSON_MAP_TYPE: MapType = MAPPER.typeFactory.constructMapType(HashMap::class.java, Any::class.java, Any::class.java)
    val MAP_READER = MAPPER.readerFor(JSON_MAP_TYPE)

    fun init() = Unit
}
