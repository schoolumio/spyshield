package io.spyshield.app.data

/** Free users keep a basic history; Premium keeps an extended one. Pure so it is unit-tested. */
object RetentionPolicy {
    const val DAY = 24L * 60 * 60 * 1000
    const val FREE_DAYS = 30
    const val FREE_MAX_ITEMS = 100
    const val PREMIUM_DAYS = 365
    const val PREMIUM_MAX_ITEMS = 5_000

    fun cutoff(now: Long, premium: Boolean) = now - (if (premium) PREMIUM_DAYS else FREE_DAYS) * DAY
    fun limit(premium: Boolean) = if (premium) PREMIUM_MAX_ITEMS else FREE_MAX_ITEMS
}
