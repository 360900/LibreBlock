package de.bixilon.kutil.avg._long

import de.bixilon.kutil.avg.AvgEntry
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

data class LongAvgEntry(
    override val time: ValueTimeMark,
    val value: Long,
) : AvgEntry
