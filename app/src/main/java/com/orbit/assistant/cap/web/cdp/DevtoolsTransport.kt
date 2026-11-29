package com.orbit.assistant.cap.web.cdp

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import com.orbit.assistant.core.cap.web.cdp.CdpStream
import com.orbit.assistant.core.cap.web.cdp.CdpTransport
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * \u5230\u672c\u8fdb\u7a0b WebView \u8c03\u8bd5\u5957\u63a5\u5b57\u7684\u4e24\u79cd\u8fde\u6cd5\u3002\u7aef\u70b9\u5c31\u662f\u62bd\u8c61\u5957\u63a5\u5b57\u540d\u3002
 * \u8bfb\u5199\u7684\u65f6\u9650\u7531\u534f\u8bae\u5c42\u7ba1(\u5230\u70b9\u5173\u6d41,\u963b\u585e\u7684\u8bfb\u5199\u968f\u4e4b\u8fd4\u56de),\u8fd9\u91cc\u4e0d\u8bbe\u5957\u63a5\u5b57\u8d85\u65f6\u3002
 */
internal class DirectTransport : CdpTransport {
    override fun open(endpoint: String): CdpStream {
        val s = LocalSocket()
        try {
            s.connect(LocalSocketAddress(endpoint, LocalSocketAddress.Namespace.ABSTRACT))
        } catch (e: IOException) {
            runCatching { s.close() }
            throw e
        }
        return object : CdpStream {
            override val input: InputStream = s.inputStream
            override val output: OutputStream = s.outputStream
            override fun close() {
                runCatching { s.shutdownInput() }
                runCatching { s.shutdownOutput() }
                s.close()
            }
        }
    }
}

/** \u7ecf\u522b\u4eba(\u5185\u7f6e\u52a9\u624b,shell \u8eab\u4efd)\u4ee3\u8fde:[relay] \u8fde\u597d\u540e\u628a\u5957\u63a5\u5b57\u4ea4\u56de\u6765;\u4ee3\u8fde\u7684\u90a3\u4e00\u65b9\u4e0d\u5728\u65f6\u5b83\u629b IOException\u3002 */
internal class RelayTransport(
    private val relay: (String) -> ParcelFileDescriptor?,
) : CdpTransport {
    override fun open(endpoint: String): CdpStream {
        val pfd = try {
            relay(endpoint)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("phone helper could not relay: ${e.message}", e)
        } ?: throw IOException("phone helper refused or could not connect $endpoint")
        return FdStream(pfd)
    }
}

/** \u4ea4\u56de\u6765\u7684\u5957\u63a5\u5b57 fd\u3002\u5173\u95ed\u65f6\u5148 shutdown,\u8ba9\u963b\u585e\u5728\u8bfb\u4e0a\u7684\u7ebf\u7a0b\u8fd4\u56de\u3002 */
private class FdStream(private val pfd: ParcelFileDescriptor) : CdpStream {
    override val input: InputStream = FileInputStream(pfd.fileDescriptor)
    override val output: OutputStream = FileOutputStream(pfd.fileDescriptor)

    override fun close() {
        runCatching { Os.shutdown(pfd.fileDescriptor, OsConstants.SHUT_RDWR) }
        pfd.close()
    }
}
