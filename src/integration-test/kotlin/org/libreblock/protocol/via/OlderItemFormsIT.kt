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

package org.libreblock.protocol.via

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.codec.SlotCodec
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readItemComponents
import org.libreblock.protocol.protocol.buffers.play.writeHashedSlot
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The item forms of older servers, which ViaVersion leaves in the old tag, become the components this client reads. */
@Test(groups = ["network"])
class OlderItemFormsIT {
    private val legacyMarker = "VV|Protocol1_20_3To1_20_5" to 1.toByte()
    private val oldStew = mapOf("Effects" to listOf(mapOf("EffectId" to 10, "EffectDuration" to 200)), legacyMarker)
    private val newerStew = mapOf("effects" to listOf(mapOf("id" to "minecraft:regeneration", "duration" to 200)), legacyMarker)
    private val oldPainting = mapOf("EntityTag" to mapOf("id" to "minecraft:painting", "variant" to "minecraft:kebab"), legacyMarker)
    private val kebab = minecraft("kebab")
    private val aztec = minecraft("aztec")
    private val kebabArt = mapOf(
        "asset_id" to "minecraft:kebab", "width" to 1, "height" to 1,
        "title" to mapOf("text" to "Painting One"), "author" to mapOf("text" to "Painter One"),
    )
    private val aztecArt = mapOf(
        "asset_id" to "minecraft:aztec", "width" to 1, "height" to 1,
        "title" to mapOf("text" to "Painting Two"), "author" to mapOf("text" to "Painter Two"),
    )

    private fun protocol(name: String) = ViaTranslation.protocol(name)!!

    private fun session(protocol: Int = 763): PlaySession = CreativeTestUtil.session().also { session ->
        (session.connection as TestNetwork).serverProtocol = protocol
        for ((name, id) in ItemComponentCodecs.COMPONENT_IDS) session.registries.dataComponentType.addItem(ResourceLocation.of(name), id)
        session.registries.motif.clear()
        session.registries.motif.add(kebab, 0, kebabArt, session.version, session.registries)
        session.registries.motif.add(aztec, 1, aztecArt, session.version, session.registries)
        session.registries.putSynced(minecraft("painting_variant"), listOf(kebab to kebabArt, aztec to aztecArt))
    }

    private fun slot(session: PlaySession, item: String, components: Map<String, Any?>) = session.let {
        val out = PlayOutByteBuffer(session)
        out.writeVarInt(1)
        out.writeVarInt(session.registries.item.getId(session.registries.item[minecraft(item)]!!))
        out.writeVarInt(components.size)
        out.writeVarInt(0)
        for ((name, value) in components) {
            out.writeVarInt(session.registries.dataComponentType.getId(ResourceLocation.of(name)))
            ItemComponentCodecs[name].write(out, value)
        }
        SlotCodec.read(PlayInByteBuffer(out.toArray(), session))!!
    }

    private fun tooltip(session: PlaySession, stack: ItemStack): List<String> =
        ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(registries = session.registries, creative = true)).map { it.message }

    private fun oldStewEffects(stew: ItemStack) =
        stew.components[minecraft("suspicious_stew_effects")] as List<*>?

    private fun oldPaintingVariant(painting: ItemStack) =
        painting.components[minecraft("painting/variant")]

    private fun paintingData(session: PlaySession, variant: String) = mapOf(
        "entity_type" to session.registries.entityType.getId(session.registries.entityType[minecraft("painting")]!!),
        "data" to mapOf("variant" to variant),
    )

    @Test
    fun `old stew effects become canonical components for tooltips`() {
        for (protocol in listOf(763, protocol("1.20.2"))) {
            val session = session(protocol)
            val form = if (protocol == 763) oldStew else newerStew
            val stew = slot(session, "suspicious_stew", mapOf("minecraft:custom_data" to form))
            val regeneration = session.registries.statusEffect.getId(session.registries.statusEffect[minecraft("regeneration")]!!)
            assertEquals(oldStewEffects(stew), listOf(mapOf("type_id" to regeneration, "duration" to 200)), "protocol $protocol")
            val lines = tooltip(session, stew)
            assertTrue(lines.any { "effect.minecraft.regeneration" in it && "00:10" in it }, "$protocol: $lines")
            assertFalse("effect.none" in lines, "$protocol: $lines")
        }
    }

    @Test
    fun `old painting variants become canonical components for tooltips`() {
        for (protocol in listOf(763, protocol("1.20.5"), protocol("1.21.4"))) {
            val session = session(protocol)
            val components = if (protocol == 763) {
                mapOf("minecraft:custom_data" to oldPainting)
            } else {
                mapOf(
                    "minecraft:custom_data" to oldPainting,
                    "minecraft:entity_data" to paintingData(session, "minecraft:kebab"),
                )
            }
            val painting = slot(session, "painting", components)
            assertEquals(oldPaintingVariant(painting), Codecs.IdOr<Any?>(0, null), "protocol $protocol")
            val lines = tooltip(session, painting)
            assertTrue("Painting One" in lines, "$protocol: $lines")
            assertTrue("Painter One" in lines, "$protocol: $lines")
            assertTrue("painting.dimensions(1, 1)" in lines, "$protocol: $lines")
            assertFalse("painting.random" in lines, "$protocol: $lines")
        }
    }

    @Test
    fun `old show item hover uses the same forms`() {
        val oldSession = session()
        val stew = ItemHoverEvent(mapOf("id" to "minecraft:suspicious_stew", "components" to mapOf("minecraft:custom_data" to oldStew))).stack(oldSession)!!
        val stewLines = tooltip(oldSession, stew)
        assertTrue(stewLines.any { "effect.minecraft.regeneration" in it && "00:10" in it }, stewLines.toString())

        val oldPaintingHover = ItemHoverEvent(mapOf("id" to "minecraft:painting", "components" to mapOf(
            "minecraft:custom_data" to oldPainting,
        ))).stack(oldSession)!!
        assertEquals(oldPaintingVariant(oldPaintingHover), Codecs.IdOr<Any?>(0, null))
        assertTrue("Painting One" in tooltip(oldSession, oldPaintingHover))

        val newSession = session(protocol("1.20.5"))
        val entityData = mapOf("id" to "minecraft:painting", "variant" to "minecraft:kebab")
        val painting = ItemHoverEvent(mapOf("id" to "minecraft:painting", "components" to mapOf(
            "minecraft:entity_data" to entityData,
        ))).stack(newSession)!!
        assertEquals(oldPaintingVariant(painting), Codecs.IdOr<Any?>(0, null))
        val paintingLines = tooltip(newSession, painting)
        assertTrue("Painting One" in paintingLines, paintingLines.toString())
        assertFalse("painting.random" in paintingLines, paintingLines.toString())
    }

    @Test
    fun `modern servers keep their own components`() {
        for (protocol in listOf(protocol("1.20.5"), ProtocolDefinition.PROTOCOL_VERSION)) {
            val session = session(protocol)
            val stew = slot(session, "suspicious_stew", mapOf("minecraft:custom_data" to oldStew))
            assertNull(oldStewEffects(stew), "protocol $protocol")
            assertTrue("effect.none" in tooltip(session, stew), "protocol $protocol")
        }
        for (protocol in listOf(protocol("1.21.5"), ProtocolDefinition.PROTOCOL_VERSION)) {
            val session = session(protocol)
            val painting = slot(session, "painting", mapOf("minecraft:custom_data" to oldPainting))
            assertNull(oldPaintingVariant(painting), "protocol $protocol")
            assertTrue("painting.random" in tooltip(session, painting), "protocol $protocol")
        }
    }

    @Test
    fun `old painting registry entries get the titles and authors the old server kept in its language files`() {
        val old = listOf(
            kebab to mapOf("asset_id" to "minecraft:kebab", "width" to 1, "height" to 1),
            aztec to mapOf("asset_id" to "minecraft:aztec", "width" to 1, "height" to 1, "title" to mapOf("text" to "Own"), "author" to mapOf("text" to "Author")),
        )
        for (protocol in listOf(763, protocol("1.20.5"), protocol("1.21.1"))) {
            val entries = ViaTranslation.registryEntries(protocol, minecraft("painting_variant"), old)
            assertEquals(entries.map { it.first }, old.map { it.first }, "protocol $protocol")
            val kebabData = entries[0].second as Map<*, *>
            assertEquals((kebabData["title"] as? Map<*, *>)?.get("translate"), "painting.minecraft.kebab.title", "protocol $protocol")
            assertEquals((kebabData["author"] as? Map<*, *>)?.get("translate"), "painting.minecraft.kebab.author", "protocol $protocol")
            val aztecData = entries[1].second as Map<*, *>
            assertEquals((aztecData["title"] as? Map<*, *>)?.get("text"), "Own", "protocol $protocol")
            assertEquals((aztecData["author"] as? Map<*, *>)?.get("text"), "Author", "protocol $protocol")
        }
        for (protocol in listOf(protocol("1.21.2"), ProtocolDefinition.PROTOCOL_VERSION)) {
            assertSame(ViaTranslation.registryEntries(protocol, minecraft("painting_variant"), old), old, "protocol $protocol")
        }
    }

    @Test
    fun `unknown old forms are ignored and existing components win`() {
        val session = session()
        val unknownStew = slot(session, "suspicious_stew", mapOf("minecraft:custom_data" to mapOf(
            "Effects" to listOf(mapOf("EffectId" to "minecraft:not_an_effect"), mapOf("EffectId" to 99)),
        )))
        assertNull(oldStewEffects(unknownStew))
        assertTrue("effect.none" in tooltip(session, unknownStew))

        val frameTag = mapOf("EntityTag" to mapOf("id" to "minecraft:item_frame", "variant" to "minecraft:kebab"))
        val frame = slot(session, "painting", mapOf("minecraft:custom_data" to frameTag))
        assertNull(oldPaintingVariant(frame))
        assertTrue("painting.random" in tooltip(session, frame))

        val speed = session.registries.statusEffect.getId(session.registries.statusEffect[minecraft("speed")]!!)
        val canonical = listOf(mapOf("type_id" to speed, "duration" to 100))
        val stew = slot(session, "suspicious_stew", mapOf(
            "minecraft:custom_data" to oldStew,
            "minecraft:suspicious_stew_effects" to canonical,
        ))
        assertEquals(oldStewEffects(stew), canonical)
        val lines = tooltip(session, stew)
        assertTrue(lines.any { "effect.minecraft.speed" in it && "00:05" in it }, lines.toString())
        assertFalse(lines.any { "effect.minecraft.regeneration" in it }, lines.toString())

        val painting = slot(session, "painting", mapOf(
            "minecraft:custom_data" to oldPainting,
            "minecraft:entity_data" to paintingData(session, "minecraft:kebab"),
            "minecraft:painting/variant" to Codecs.IdOr<Any?>(1, null),
        ))
        assertEquals(oldPaintingVariant(painting), Codecs.IdOr<Any?>(1, null))
        val paintingLines = tooltip(session, painting)
        assertTrue("Painting Two" in paintingLines, paintingLines.toString())
        assertFalse("Painting One" in paintingLines, paintingLines.toString())
    }

    private fun sent(session: PlaySession, stack: ItemStack): ItemComponents {
        val out = PlayOutByteBuffer(session)
        ItemStackCreateC2SP(36, stack).write(out)
        val input = PlayInByteBuffer(out.toArray(), session)
        assertEquals(input.readShort(), 36.toShort())
        assertEquals(1, input.readVarInt())
        assertEquals(session.registries.item.getId(stack.item), input.readVarInt())
        return input.readItemComponents(lengthPrefixed = true)
    }

    private fun assertHashedDoesNotContain(session: PlaySession, stack: ItemStack, component: ResourceLocation) {
        val out = PlayOutByteBuffer(session)
        out.writeHashedSlot(stack)
        val input = PlayInByteBuffer(out.toArray(), session)
        assertTrue(input.readBoolean())
        assertEquals(session.registries.item.getId(stack.item), input.readVarInt())
        assertEquals(stack.count, input.readVarInt())
        val types = session.registries.dataComponentType
        val forbidden = types.getId(component)
        val seen = HashSet<Int>()
        repeat(input.readVarInt()) {
            seen += input.readVarInt()
            input.readInt()
        }
        assertFalse(forbidden in seen, "hashed slot still has $component")
        assertEquals(0, input.readVarInt())
    }

    @Test
    fun `components added from old forms do not go back to the server`() {
        for (protocol in listOf(763, protocol("1.20.2"))) {
            val session = session(protocol)
            val form = if (protocol == 763) oldStew else newerStew
            val stew = slot(session, "suspicious_stew", mapOf("minecraft:custom_data" to form))
            assertNotNull(oldStewEffects(stew), "protocol $protocol")
            val sent = sent(session, stew)
            assertNull(sent[minecraft("suspicious_stew_effects")], "protocol $protocol")
            assertEquals(sent[minecraft("custom_data")], form, "protocol $protocol")
            assertHashedDoesNotContain(session, stew, minecraft("suspicious_stew_effects"))
        }
        for (protocol in listOf(763, protocol("1.20.5"), protocol("1.21.4"))) {
            val session = session(protocol)
            val components = if (protocol == 763) {
                mapOf("minecraft:custom_data" to oldPainting)
            } else {
                mapOf("minecraft:entity_data" to paintingData(session, "minecraft:kebab"))
            }
            val painting = slot(session, "painting", components)
            assertNotNull(oldPaintingVariant(painting), "protocol $protocol")
            val sent = sent(session, painting)
            assertNull(sent[minecraft("painting/variant")], "protocol $protocol")
            if (protocol == 763) assertEquals(sent[minecraft("custom_data")], oldPainting, "protocol $protocol")
            else assertEquals(sent[minecraft("entity_data")], paintingData(session, "minecraft:kebab"), "protocol $protocol")
            assertHashedDoesNotContain(session, painting, minecraft("painting/variant"))
        }
    }
}
