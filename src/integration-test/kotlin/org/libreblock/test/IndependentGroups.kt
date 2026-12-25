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

package org.libreblock.test

import org.testng.IAnnotationTransformer
import org.testng.annotations.ITestAnnotation
import java.lang.reflect.Constructor
import java.lang.reflect.Method

/**
 * The classes are spread over several JVMs, and TestNG refuses a method that depends on a group without a method in its own.
 * What classes share is loaded by the first that needs it, so none has to wait for another: a failure in a group does not skip the tests that name it either.
 */
class IndependentGroups : IAnnotationTransformer {

    override fun transform(annotation: ITestAnnotation, type: Class<*>?, constructor: Constructor<*>?, method: Method?) {
        annotation.dependsOnGroups = emptyArray()
    }
}
