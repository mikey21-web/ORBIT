package com.orbit.assistant.core.model

import com.orbit.assistant.core.agent.AgentLoop

/**
 * \u63d2\u8bdd\u6253\u65ad\u6d41\u5f0f\u56de\u590d\u4e4b\u540e\u53d1\u7ed9\u6a21\u578b\u7684\u5386\u53f2(\u89c1 AgentLoop.keepInterrupted):\u7528\u6237\u7684\u8bdd,
 * \u88ab\u6253\u65ad\u7684\u90a3\u6bb5\u53ea\u6709\u6587\u5b57\u7684\u56de\u590d(\u53e5\u5b50\u53ef\u80fd\u65ad\u5728\u534a\u622a,\u4e0d\u5e26\u601d\u8003\u548c\u8c03\u7528),\u63a5\u7740\u63d2\u8bdd\u548c\u8fd0\u884c\u65f6\u72b6\u6001\u4e24\u6761\u7528\u6237\u6d88\u606f\u3002
 * \u5404\u670d\u52a1\u5546\u7684\u9002\u914d\u5668\u90fd\u8981\u628a\u5b83\u539f\u6837\u8f6c\u6210\u5408\u6cd5\u7684\u8bf7\u6c42\u3002
 */
internal object InterruptedHistory {
    const val ASK = "\u8be6\u7ec6\u4ecb\u7ecd\u4e00\u4e0b\u5149\u5408\u4f5c\u7528"
    const val PARTIAL = "\u5149\u5408\u4f5c\u7528\u662f\u7eff\u8272\u690d\u7269\u5229\u7528\u5149\u80fd,\u628a\u4e8c\u6c27\u5316\u78b3\u548c\u6c34"
    val STEER = "${AgentLoop.STEER_MARKER}\n\u7b80\u77ed\u70b9"
    const val RUNTIME = "Current place: no screen or page read yet"

    val messages = listOf(
        Message(Role.User, listOf(Part.Text(ASK)), Author.User),
        Message(Role.Assistant, listOf(Part.Text(PARTIAL)), Author.Orbit),
        Message(Role.User, listOf(Part.Text(STEER)), Author.User),
        Message(Role.User, listOf(Part.Text(RUNTIME)), Author.Orbit),
    )
}
