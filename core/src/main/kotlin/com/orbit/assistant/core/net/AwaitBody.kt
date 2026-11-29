package com.orbit.assistant.core.net

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** \u6b63\u6587\u5728 OkHttp \u56de\u8c03\u7ebf\u7a0b\u5185\u8bfb\u5b8c\u518d\u4ea4\u56de\uff0c\u7b49\u5f85\u54cd\u5e94\u548c\u8bfb\u53d6\u6b63\u6587\u671f\u95f4\u90fd\u80fd\u53d6\u6d88\u3002 */
internal suspend fun <T> Call.awaitBody(timeoutSec: Int? = null, read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        if (timeoutSec != null) timeout().timeout(timeoutSec.toLong(), TimeUnit.SECONDS)
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (!continuation.isActive) {
                    response.close()
                    return
                }
                val result = try {
                    response.use(read)
                } catch (e: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                    return
                }
                if (continuation.isActive) continuation.resume(result)
            }
        })
    }
