package com.keyvault.twofa.domain.model

/** How long the app may stay in the background before it locks again. */
enum class AutoLockTimeout(val millis: Long) {
    IMMEDIATELY(0L),
    SECONDS_30(30_000L),
    MINUTE_1(60_000L),
    MINUTES_5(300_000L),
    MINUTES_15(900_000L);

    companion object {
        val DEFAULT = MINUTE_1

        fun fromNameOrDefault(name: String?): AutoLockTimeout =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
