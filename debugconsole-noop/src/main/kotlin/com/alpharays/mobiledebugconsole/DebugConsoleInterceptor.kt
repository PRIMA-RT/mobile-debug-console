package com.alpharays.mobiledebugconsole

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

public class DebugConsoleInterceptor : Interceptor {
    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}
