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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.TimeSource

/** The different sizes animals are drawn in. */
@Test(groups = ["entity_renderer", "rendering"])
class AnimalSizeWorldTest {
    private val entities by lazy { EntityRendererTestUtil.create() }

    @Suppress("UNCHECKED_CAST")
    private fun <E : LivingEntity> living(factory: EntityFactory<E>, uuid: UUID = UUID(0L, 7L)) = (entities.create(factory) as LivingModelRenderer<E>).also { it.entity._uuid = uuid }

    private fun LivingModelRenderer<*>.matrices(size: Boolean): List<Mat4f> {
        entities.profile.animal.randomScale = size
        update(TimeSource.Monotonic.markNow(), Duration.ZERO)
        return (opaque.draws + translucent.draws).map { it.matrix } + features.filterIsInstance<ItemFeature>().mapNotNull { feature -> feature.transform?.let { MMat4f(it).unsafe } }
    }

    private fun assertScaled(renderer: LivingModelRenderer<*>, plain: List<Mat4f>, sized: List<Mat4f>, factor: Float) {
        assertTrue(plain.isNotEmpty())
        assertEquals(sized.size, plain.size)
        for ((a, b) in plain zip sized) {
            // about the feet, where the entity is
            val expected = MMat4f(renderer.matrix).apply { scaleAssign(factor) } * MMat4f().apply { translateAssign(-renderer.matrix[0, 3], -renderer.matrix[1, 3], -renderer.matrix[2, 3]) } * a
            for (row in 0 until 4) for (column in 0 until 4) assertEquals(b[row, column], expected[row, column], 1.0E-4f, "[$row, $column]")
        }
    }

    fun `the model of an animal is drawn with its factor, all layers alike`() {
        assertTrue(entities.profile.animal.randomScale, "on by default")
        val sheep = living(Sheep)
        val factor = AnimalSize.of(sheep.entity.uuid!!)
        assertNotEquals(factor, 1.0f)
        val plain = sheep.matrices(false)
        assertTrue(plain.size > 1, "wool")
        assertScaled(sheep, plain, sheep.matrices(true), factor)
        assertScaled(sheep, plain, sheep.matrices(false), 1.0f)
    }

    fun `an item an animal carries follows its model`() {
        val fox = living(Fox)
        fox.entity.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(object : Item(minecraft("sweet_berries")) {})
        val plain = fox.matrices(false)
        assertEquals(plain.size, 2)
        assertScaled(fox, plain, fox.matrices(true), AnimalSize.of(fox.entity.uuid!!))
    }

    fun `it multiplies with the scale attribute and the size of a baby`() {
        val sheep = living(Sheep)
        sheep.entity.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        sheep.entity.data[AgeableMob.BABY] = true
        val factor = AnimalSize.of(sheep.entity.uuid!!)
        val plain = sheep.matrices(false)
        assertScaled(sheep, plain, sheep.matrices(true), factor)
        assertEquals(sheep.state.scale, 2.0f)
    }

    fun `nothing but the model changes`() {
        val sheep = living(Sheep)
        fun state(size: Boolean): List<Any?> {
            sheep.matrices(size)
            return listOf(sheep.entity.dimensions, sheep.entity.defaultAABB, sheep.entity.physics.aabb, sheep.entity.eyeHeight, sheep.shadowRadius, sheep.nameAttachment, sheep.cullingBox(1.0f), sheep.state.scale, sheep.state.height)
        }
        assertEquals(state(true), state(false))
    }

    fun `the same animal keeps its factor in a new entity and after it was removed`() {
        val first = living(Sheep)
        val drawn = first.matrices(true)
        first.entity._uuid = null
        first.matrices(true).zip(drawn).forEach { (a, b) -> assertEquals(a[1, 1], b[1, 1]) }
        val again = living(Sheep).matrices(true)
        assertEquals(again.first()[1, 1], drawn.first()[1, 1])
        assertNotEquals(living(Sheep, UUID(5L, 9L)).matrices(true).first()[1, 1], drawn.first()[1, 1])
    }

    fun `other mobs and portraits keep their size`() {
        val zombie = living(Zombie)
        val plain = zombie.matrices(false)
        assertScaled(zombie, plain, zombie.matrices(true), 1.0f)

        val ghast = living(HappyGhast) // its riders sit 4 blocks up
        assertScaled(ghast, ghast.matrices(false), ghast.matrices(true), 1.0f)

        val sheep = living(Sheep)
        sheep.portrait = EntityPortrait.Pose(0.0f, 0.0f, 0.0f)
        val portrait = sheep.matrices(false)
        assertScaled(sheep, portrait, sheep.matrices(true), 1.0f)
    }
}
