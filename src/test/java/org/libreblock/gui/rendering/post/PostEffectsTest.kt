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

package org.libreblock.gui.rendering.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.post.CpuPostBackend.Image
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of rendering/post-effects: post effect list, failures and recovery (rules 28 and 30 to 33). */
class PostEffectsTest {
    private val backend = CpuPostBackend()
    private val files = HashMap<ResourceLocation, String>()
    private var recoveries = 0
    private val effects = PostEffects(backend, { files[it] ?: PostEffectsTest::class.java.getResourceAsStream("/assets/${it.namespace}/${it.path}")?.reader()?.readText() }) { _ -> recoveries++ }
    private val size = Vec2i(4, 4)
    private val globals = PostGlobals.pack(Vec3d.EMPTY, 0.75f, 0.0f, size, 5, false)
    private val creeper = minecraft("creeper")

    private fun file(id: ResourceLocation, json: String) {
        files[ResourceLocation(id.namespace, "post_effect/${id.path}.json")] = json
    }

    private fun main() = Image(size).apply { fill(floatArrayOf(0.5f, 0.5f, 0.5f, 1.0f)) }

    @Test
    fun `repeated server effects run twice`() {
        val applied = effects.apply(PostEffects.requested(listOf(creeper, creeper), null), size)
        assertEquals(2, applied.size)
        assertSame(applied[0], applied[1])
        effects.run(main(), globals)
        assertEquals(4, backend.drawn.size)
        assertTrue(PostEffects.END_OF_FRAME in effects.failed)
    }

    @Test
    fun `requested list order`() {
        val spectated = SpectatedEffect().apply { choose(minecraft("cave_spider")) }
        assertEquals(listOf(PostEffects.END_OF_FRAME, creeper, creeper, minecraft("spider")), PostEffects.requested(listOf(creeper, creeper), spectated.requested))
    }

    @Test
    fun `requested effects are kept apart from the applied ones`() {
        val requested = listOf(minecraft("missing"), creeper)
        assertEquals(1, effects.apply(requested, size).size)
        assertEquals(requested, effects.requested)
    }

    @Test
    fun `outline effect is not allowed in the list`() {
        val applied = effects.apply(listOf(PostEffects.ENTITY_OUTLINE), size)
        assertEquals(emptyList(), applied)
        assertTrue(PostEffects.ENTITY_OUTLINE in effects.failed)
        assertNotNull(effects.special(PostEffects.ENTITY_OUTLINE, PostEffects.OUTLINE_TARGETS))
    }

    @Test
    fun `unusable effects trigger recovery once`() {
        backend.failing += minecraft("post/invert")
        backend.failing += minecraft("post/spiderclip")
        val requested = listOf(minecraft("invert"), minecraft("spider"), creeper)
        assertEquals(1, effects.apply(requested, size).size)
        assertEquals(1, recoveries)
        assertFalse(minecraft("invert") in effects.failed)
        assertEquals(1, effects.apply(requested, size).size)
        assertEquals(1, recoveries)
        effects.reload()
        effects.apply(requested, size)
        assertEquals(2, recoveries)
    }

    @Test
    fun `broken outline and blur trigger recovery once`() {
        backend.failing += minecraft("post/box_blur")
        assertNull(effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY))
        assertEquals(1, recoveries)
        assertNull(effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY))
        assertEquals(1, recoveries)
    }

    @Test
    fun `missing outline does not trigger recovery`() {
        files[minecraft("post_effect/entity_outline.json")] = "{"
        assertNull(effects.special(PostEffects.ENTITY_OUTLINE, PostEffects.OUTLINE_TARGETS))
        assertEquals(0, recoveries)
    }

    @Test
    fun `outline naming another external is unusable`() {
        file(PostEffects.ENTITY_OUTLINE, """{"passes": [{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": [{"sampler_name": "In", "target": "minecraft:other"}], "output": "minecraft:entity_outline"}]}""")
        assertNull(effects.special(PostEffects.ENTITY_OUTLINE, PostEffects.OUTLINE_TARGETS))
        assertEquals(1, recoveries)
    }

    @Test
    fun `runtime errors fail the effect`() {
        val broken = minecraft("broken")
        file(broken, """{"passes": [{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": [{"sampler_name": "In", "target": "minecraft:main"}], "output": "minecraft:main", "uniforms": {"BlitConfig": [{"type": "vec4", "value": [1, 1, 1, 1]}]}}]}""")
        effects.apply(listOf(broken, creeper), size)
        effects.run(main(), globals)
        assertTrue(broken in effects.failed)
        assertEquals(2, backend.drawn.size)
        assertEquals(listOf(creeper), effects.apply(listOf(broken, creeper), size).map { it.id })
    }

    @Test
    fun `persistent targets of dropped effects are destroyed`() {
        val history = minecraft("history")
        file(history, """{"targets": {"previous": {"persistent": true}}, "passes": [{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": [{"sampler_name": "In", "target": "minecraft:main"}], "output": "previous", "uniforms": {"BlitConfig": [{"type": "vec4", "value": [1, 1, 1, 1]}]}}]}""")
        effects.apply(listOf(history), size)
        val target = backend.created.single()
        assertFalse(target.deleted)
        effects.apply(listOf(history), size)
        assertFalse(target.deleted)
        effects.clear()
        assertTrue(target.deleted)
        effects.apply(listOf(history), size)
        assertEquals(2, backend.created.size)
    }

    @Test
    fun `an effect whose persistent target can not be created fails alone`() {
        val history = minecraft("history")
        file(history, """{"targets": {"kept": {"persistent": true}, "wide": {"persistent": true, "width": 8}}}""")
        assertEquals(listOf(history, creeper), effects.apply(listOf(history, creeper), size).map { it.id })
        val targets = backend.created.toList()
        backend.unsupported += Vec2i(8, 5)
        val resized = Vec2i(5, 5)
        assertEquals(listOf(creeper), effects.apply(listOf(history, creeper, history), resized).map { it.id })
        assertEquals(setOf(history), effects.failed)
        assertTrue(targets.all { it.deleted })
        assertTrue(backend.created.all { it.deleted })
        assertEquals(listOf(creeper), effects.apply(listOf(history, creeper), resized).map { it.id })
        effects.reload()
        backend.unsupported.clear()
        assertEquals(listOf(history, creeper), effects.apply(listOf(history, creeper), resized).map { it.id })
    }

    @Test
    fun `failed set is emptied at reload`() {
        effects.apply(emptyList<ResourceLocation>().let { PostEffects.requested(it, null) }, size)
        assertTrue(PostEffects.END_OF_FRAME in effects.failed)
        effects.reload()
        assertTrue(effects.failed.isEmpty())
        file(PostEffects.END_OF_FRAME, """{}""")
        assertEquals(1, effects.apply(PostEffects.requested(emptyList(), null), size).size)
    }

    @Test
    fun `the join starts every program the menus and the outline draw with`() {
        effects.start()
        val started = backend.started.toList()
        effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY)
        effects.special(PostEffects.ENTITY_OUTLINE, PostEffects.OUTLINE_TARGETS)
        backend.compile(PostEffects.COMPOSITE)
        assertTrue(backend.compiled.isNotEmpty())
        assertEquals(backend.compiled, started)
    }

    @Test
    fun `a broken effect loaded ahead triggers recovery only when it is used`() {
        backend.failing += minecraft("post/box_blur")
        effects.preload { assertNull(effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY)) }
        assertEquals(0, recoveries)
        assertNull(effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY))
        assertEquals(1, recoveries)
    }

    @Test
    fun `a missing special effect does not stop the others from starting`() {
        val effects = PostEffects(backend, { null })
        effects.start()
        assertEquals(listOf(PostEffects.COMPOSITE), backend.started)
    }
}
