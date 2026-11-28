package com.alpharays.mobiledebugconsole

public class DebugConsoleConfig {
    public var maxLogEntries: Int = 5000
    public var maxNetworkEntries: Int = 500
    public var maxBodyChars: Int = 64 * 1024
    public var captureSystemOutput: Boolean = true
    public var redactedHeaders: List<String> = DEFAULT_REDACTED_HEADERS
    public var redactedBodyKeys: List<String> = DEFAULT_REDACTED_BODY_KEYS

    public companion object {
        public val DEFAULT_REDACTED_HEADERS: List<String> =
            listOf("Authorization", "Cookie", "Set-Cookie", "X-Api-Key", "Api-Key")

        /** Substrings matched case-insensitively against JSON keys, form fields and URL query parameter names. */
        public val DEFAULT_REDACTED_BODY_KEYS: List<String> = listOf(
            "token", "password", "passwd", "secret", "api_key", "apikey", "api-key", "access_key",
            "private_key", "authorization", "signature", "credential",
        )
    }
}
