/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.concurrent.worker.tree

import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.worker.WorkerExecutor

class TreeTask(
    val identifier: Any? = null,
    val priority: Int = ThreadPool.Priorities.NORMAL,
    vararg val dependencies: Any = arrayOf(),
    val executor: WorkerExecutor,
) : Comparable<TreeTask> {

    init {
        validate()
    }

    private fun validate() {
        if (!TreeTask::class.java.desiredAssertionStatus()) return

        if (identifier in dependencies) throw IllegalArgumentException("Task $identifier can not depend on itself!")
    }

    override fun compareTo(other: TreeTask) = other.priority.compareTo(priority)
}
