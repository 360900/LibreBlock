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

package org.libreblock.config.profile.storage

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.databind.BeanDescription
import com.fasterxml.jackson.databind.DeserializationConfig
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.JsonDeserializer
import com.fasterxml.jackson.databind.Module
import com.fasterxml.jackson.databind.deser.BeanDeserializer
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier
import com.fasterxml.jackson.databind.deser.std.DelegatingDeserializer
import com.fasterxml.jackson.databind.introspect.Annotated
import com.fasterxml.jackson.databind.introspect.AnnotatedField
import com.fasterxml.jackson.databind.introspect.NopAnnotationIntrospector
import com.fasterxml.jackson.databind.module.SimpleModule
import java.lang.reflect.Modifier

/** Anything but an object in place of a section of a profile, and a null in place of an entry, fails like any other wrong type. */
internal object StrictSections : SimpleModule("strict sections") {
    private fun readResolve(): Any = StrictSections

    override fun setupModule(context: Module.SetupContext) {
        super.setupModule(context)
        context.insertAnnotationIntrospector(Introspector)
        context.addBeanDeserializerModifier(Modifiers)
    }

    /** By default a null replaces the section, which the client can not work without. */
    private object Introspector : NopAnnotationIntrospector() {
        private fun readResolve(): Any = Introspector

        override fun findSetterInfo(annotated: Annotated): JsonSetter.Value {
            val section = annotated is AnnotatedField && Modifier.isFinal(annotated.annotated.modifiers)
            return JsonSetter.Value.construct(if (section) Nulls.FAIL else Nulls.DEFAULT, Nulls.FAIL)
        }
    }

    private object Modifiers : BeanDeserializerModifier() {
        private fun readResolve(): Any = Modifiers

        override fun modifyDeserializer(config: DeserializationConfig, description: BeanDescription, deserializer: JsonDeserializer<*>) = if (deserializer is BeanDeserializer) Section(deserializer) else deserializer
    }

    /** By default a merge steps into an array that is in place of the section, and ends the file with it. */
    private class Section(delegate: JsonDeserializer<*>) : DelegatingDeserializer(delegate) {
        override fun newDelegatingInstance(delegate: JsonDeserializer<*>) = Section(delegate)

        override fun deserialize(parser: JsonParser, context: DeserializationContext, into: Any): Any? {
            if (!parser.hasToken(JsonToken.START_OBJECT) && !parser.hasToken(JsonToken.FIELD_NAME)) return context.handleUnexpectedToken(handledType(), parser)
            return super.deserialize(parser, context, into)
        }
    }
}
