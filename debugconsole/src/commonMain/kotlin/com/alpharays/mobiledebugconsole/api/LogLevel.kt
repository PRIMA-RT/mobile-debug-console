package com.alpharays.mobiledebugconsole

public enum class LogLevel(public val priority: Int, public val shortName: String) {
    VERBOSE(2, "V"),
    DEBUG(3, "D"),
    INFO(4, "I"),
    WARN(5, "W"),
    ERROR(6, "E"),
    ASSERT(7, "A");

    public companion object {
        public fun fromShortName(name: String): LogLevel? = entries.firstOrNull { it.shortName == name }
    }
}
