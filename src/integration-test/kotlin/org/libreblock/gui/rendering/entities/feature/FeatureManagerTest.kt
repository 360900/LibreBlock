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

package org.libreblock.gui.rendering.entities.feature

import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class FeatureManagerTest {

    fun `a feature registered while the entity is drawn is visible at once`() {
        val renderer = create().create(Pig)
        fun feature() = object : EntityRenderFeature(renderer) {
            override fun collect(drawer: EntityDrawer) = Unit
        }

        val early = feature().also { renderer.features += it }
        assertFalse(early.isVisible())
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        assertTrue(early.isVisible())
        assertTrue(feature().also { renderer.features += it }.isVisible())

        renderer.updateVisibility(EntityVisibilityLevels.OUT_OF_FRUSTUM)
        assertEquals(feature().also { renderer.features += it }.visibility, EntityVisibilityLevels.OUT_OF_FRUSTUM)
    }
}
