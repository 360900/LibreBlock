package de.bixilon.kutil.avg._int

import de.bixilon.kutil.avg.AvgEntry
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

data class IntAvgEntry(
    override val time: ValueTimeMark,
    val value: Int,
) : AvgEntry
