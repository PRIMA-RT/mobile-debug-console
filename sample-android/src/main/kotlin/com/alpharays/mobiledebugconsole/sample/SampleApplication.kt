package com.alpharays.mobiledebugconsole.sample

import android.app.Application
import com.alpharays.mobiledebugconsole.DebugConsole
import com.alpharays.mobiledebugconsole.DebugConsoleConfig

class SampleApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Release builds link debugconsole-noop, so this call compiles to nothing there.
        DebugConsole.install(this, DebugConsoleConfig())
    }
}
