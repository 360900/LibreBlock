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

package org.libreblock.singleplayer

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RetryPolicyTest {
    @Test
    fun `allows two restarts with backoff`() {
        var now = 0L
        val policy = RetryPolicy(clock = { now })

        assertEquals(1.seconds, policy.nextDelay())
        assertTrue(policy.canRetry())

        policy.record()
        now += 100
        assertEquals(5.seconds, policy.nextDelay())

        policy.record()
        now += 100
        assertNull(policy.nextDelay())
        assertFalse(policy.canRetry())

        policy.reset()
        assertEquals(1.seconds, policy.nextDelay())
    }

    @Test
    fun `forgets restarts outside the window`() {
        var now = 0L
        val policy = RetryPolicy(clock = { now })
        policy.record()
        policy.record()
        assertNull(policy.nextDelay())

        now = 10.minutes.inWholeMilliseconds + 1
        assertEquals(1.seconds, policy.nextDelay())
    }

    @Test
    fun `rejects invalid configuration`() {
        assertThrows<IllegalArgumentException> { RetryPolicy(maxRestarts = 0) }
        assertThrows<IllegalArgumentException> { RetryPolicy(delays = emptyList()) }
        assertThrows<IllegalArgumentException> { RetryPolicy(window = kotlin.time.Duration.ZERO) }
    }
}
