package cardpotli.core.vault

/**
 * Wrong attempts in a row. The app saves a failure before it checks a PIN, so killing the app does
 * not give a free try. Time is the phone's uptime, which changing the clock does not affect.
 */
class Attempts(val failures: Int, private val at: Long, private val boot: Int) {
    fun afterFailure(uptime: Long, boot: Int) = Attempts(failures + 1, uptime, boot)

    /** Tries left before the next wait. */
    val triesLeft: Int get() = maxOf(0, FREE_TRIES - failures)

    /** Milliseconds until the next try. After a restart, only the time since the restart counts. */
    fun waitLeft(uptime: Long, boot: Int): Long {
        val wait = waits.getOrElse(failures - FREE_TRIES) { if (failures < FREE_TRIES) 0 else waits.last() }
        val passed = if (boot == this.boot) uptime - at else uptime
        return (wait - maxOf(0, passed)).coerceAtLeast(0)
    }

    fun encode(): String = "$failures $at $boot"

    companion object {
        const val FREE_TRIES = 4
        private val waits = listOf(30_000L, 60_000L, 5 * 60_000L, 15 * 60_000L, 60 * 60_000L)
        val NONE = Attempts(0, 0, 0)

        fun decode(text: String): Attempts {
            val parts = text.trim().split(' ')
            val failures = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it >= 0 }
            val at = parts.getOrNull(1)?.toLongOrNull()
            val boot = parts.getOrNull(2)?.toIntOrNull()
            // Unreadable content counts as many failures, not as none.
            return if (failures == null || at == null || boot == null) Attempts(FREE_TRIES, 0, -1) else Attempts(failures, at, boot)
        }
    }
}
