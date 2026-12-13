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

package org.libreblock.gui.rendering.entities.feature.text.name

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.text.BillbaordTextTestUtil.assertEmpty
import org.libreblock.gui.rendering.entities.feature.text.BillbaordTextTestUtil.assertText
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.score.EntityScoreFeature
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class EntityScoreFeatureTest {
    private val updateScore = EntityScoreFeature::class.java.getDeclaredMethod("updateScore").apply { setUnsafeAccessible() }
    private val updateNameOffset = EntityScoreFeature::class.java.getDeclaredMethod("updateNameOffset").apply { setUnsafeAccessible() }

    private fun createScore(): EntityScoreFeature {
        val renderer = create().create(RemotePlayerEntity).unsafeCast<PlayerRenderer<*>>()
        renderer::score.forceSet(null) // remove
        renderer.name.text = TextComponent("not empty")

        return EntityScoreFeature(renderer)
    }

    private fun EntityScoreFeature.updateScore() {
        updateScore.invoke(this)
    }

    private fun EntityScoreFeature.updateNameOffset() {
        updateNameOffset.invoke(this)
    }

    private fun EntityScoreFeature.setScore() {
        val renderer = this.renderer.unsafeCast<PlayerRenderer<*>>()
        val objective = ScoreboardObjective("name", TextComponent("Score").color(ChatColors.LIGHT_PURPLE))
        renderer.renderer.session.scoreboard.positions[ScoreboardPositions.BELOW_NAME] = objective
        objective.scores[renderer.entity.additional.name] = ScoreboardScore(null, 1)
        renderer.renderer.features.score.update()
    }

    fun `player without score`() {
        val score = createScore()
        score.updateScore()
        score.assertEmpty()
    }

    fun `player with score`() {
        val score = createScore()
        score.setScore()
        score.updateScore()
        score.assertText()
    }

    fun `name offset without score`() {
        val score = createScore()
        score.updateScore()
        score.updateNameOffset()
        assertEquals(score.renderer.name.offset, BillboardTextFeature.DEFAULT_OFFSET)
    }

    fun `name offset with score`() {
        val score = createScore()
        score.setScore()
        score.updateScore()
        score.updateNameOffset()
        assertEquals(score.renderer.name.offset, BillboardTextFeature.DEFAULT_OFFSET + 0.25875f)
    }

    fun `profile disabled`() {
        val score = createScore()
        score.renderer.renderer.profile.features.score.enabled = false
        score.setScore()
        score.updateScore()
        score.assertEmpty()
    }

    fun `score below the below-name distance`() {
        val score = createScore()
        score.setScore()
        score.renderer.distance2 = 9.9 * 9.9
        score.updateScore()
        score.assertText()
    }

    fun `score at the below-name distance`() {
        val score = createScore()
        score.setScore()
        score.renderer.distance2 = 10.0 * 10.0
        score.updateScore()
        score.assertEmpty()
    }

    fun `score line is submitted by the name`() {
        val score = createScore()
        assertSame(score.renderer.name.below, score)
    }

    fun `score beyond the below-name distance`() {
        val score = createScore()
        score.setScore()
        score.renderer.distance2 = 10.1 * 10.1
        score.updateScore()
        score.assertEmpty()
    }

    fun `score follows the below-name distance attribute`() {
        val score = createScore()
        score.setScore()
        score.renderer.unsafeCast<PlayerRenderer<*>>().entity.attributes.getOrCreate(MinecraftAttributes.BELOW_NAME_DISTANCE, 60.0)
        score.renderer.distance2 = 59.0 * 59.0
        score.updateScore()
        score.assertText()
    }

    fun `correct text`() {
        val score = createScore()
        score.setScore()
        score.updateScore()
        assertEquals(score.text, BaseComponent("1", " ", TextComponent("Score").color(ChatColors.LIGHT_PURPLE)))
    }
}
