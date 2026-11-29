package com.orbit.assistant.core.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

class HttpServerStopTest {
    private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

    private fun server() = MiniHttpServer(InetSocketAddress(loopback, 0), handler = { HttpResponse.empty(200) })

    private fun request(socket: Socket) {
        socket.soTimeout = 2_000
        socket.getOutputStream().write(
            "GET /api/v1 HTTP/1.1\r\nHost: localhost\r\nConnection: keep-alive\r\n\r\n".toByteArray(Charsets.US_ASCII),
        )
        // \u6536\u5230\u54cd\u5e94\u540e,\u670d\u52a1\u7aef\u5df2\u7ecf\u628a\u8fd9\u4e2a\u8fde\u63a5\u767b\u8bb0\u5230\u6b63\u5728\u5904\u7406\u7684\u96c6\u5408\u4e2d\u3002
        assertEquals('H'.code, socket.getInputStream().read())
    }

    @Test fun stoppingWhileClientsDisconnectDoesNotThrow() {
        // \u5ba2\u6237\u7aef\u5173\u95ed\u540e,\u8fde\u63a5\u7ebf\u7a0b\u79fb\u9664\u767b\u8bb0\u4e0e stop \u540c\u65f6\u6267\u884c;\u91cd\u590d\u5b9e\u9645\u8fde\u63a5\u4ee5\u8986\u76d6\u8fd9\u4e2a\u4ea4\u9519\u3002
        repeat(2_000) {
            val server = server()
            server.start()
            try {
                Socket(loopback, server.port).use(::request)
            } finally {
                server.stop()
            }
        }
    }

    @Test fun stoppingClosesEveryOpenConnectionAndCanBeRepeated() {
        val server = server()
        val clients = mutableListOf<Socket>()
        server.start()
        try {
            repeat(3) {
                val socket = Socket(loopback, server.port)
                clients += socket
                request(socket)
            }
            server.stop()
            assertEquals(-1, server.port)
            clients.forEach { socket ->
                val rest = socket.getInputStream().bufferedReader().readText()
                assertTrue(rest, rest.startsWith("TTP/1.1 200 "))
                assertTrue(rest, rest.endsWith("\r\n\r\n"))
            }
            server.stop()
        } finally {
            server.stop()
            clients.forEach { it.close() }
        }
    }
}
