package com.orbit.assistant.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u6d4f\u89c8\u5668\u9875\u4e0a\u770b\u7740\u7684\u90a3\u4e00\u9875\u501f\u7ed9\u4efb\u52a1(\u7528\u6237\u5728\u8fd9\u4e00\u9875\u4e0a\u95ee Orbit):\u7528\u6237\u4e00\u95ee,\u5148\u300c\u7b54\u5e94\u501f\u300d\u7ed9\u90a3\u4e2a\u5bf9\u8bdd([offer]);
 * \u90a3\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u5f00\u8dd1\u65f6\u6765\u53d6([claim]),\u53d6\u5230\u540e\u8fd9\u4e2a\u6807\u7b7e\u5c31\u662f\u4efb\u52a1\u7684\u5f53\u524d\u7f51\u9875\u6807\u7b7e,\u4efb\u52a1\u4e00\u4fa7\u63a5\u4e0a([bind])\u3002
 * \u540c\u4e00\u65f6\u95f4\u53ea\u501f\u51fa\u4e00\u4efd(\u770b\u5f97\u89c1\u7684\u9875\u9762\u53ea\u6709\u4e00\u4e2a)\u3002\u751f\u6b7b\u4ecd\u5f52\u6d4f\u89c8\u5668\u9875:
 * - \u4efb\u52a1\u7ed3\u675f([end]):\u8fd8\u56de\u6765,\u9875\u9762\u7559\u5728\u7528\u6237\u773c\u524d;
 * - \u770b\u5f97\u89c1\u7684\u6807\u7b7e\u6362\u4e86([swapped],\u9875\u9762\u5f00\u4e86\u6216\u5173\u4e86\u5f39\u51fa\u7684\u7a97\u53e3):\u501f\u7684\u8ddf\u7740\u6362\u6210\u770b\u5f97\u89c1\u7684\u90a3\u4e2a;
 * - \u7528\u6237\u5173\u6389\u9875\u9762([closing]):\u9875\u9762\u4ea4\u7ed9\u4efb\u52a1\u63a5\u7740\u7528(\u6536\u4e0b\u4e86\u6d4f\u89c8\u5668\u9875\u5c31\u4e0d\u518d\u9500\u6bc1\u5b83),\u6536\u4e0d\u4e0b\u624d\u7531\u6d4f\u89c8\u5668\u9875\u5173\u6389;
 * - \u7528\u6237\u6478\u4e86\u9875\u9762([touched]):\u544a\u8bc9\u4efb\u52a1\u4e00\u58f0(\u4efb\u52a1\u636e\u6b64\u6682\u505c)\u3002
 * \u4efb\u52a1\u90a3\u4e00\u4fa7\u89c1 [Borrower]\u3002[T] \u662f\u6807\u7b7e(\u754c\u9762\u91cc\u662f WebTab),\u6d4b\u8bd5\u6362\u6210\u522b\u7684\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
 */
class PageLoans<T : Any> {
    /** \u501f\u4e86\u6807\u7b7e\u7684\u4efb\u52a1\u4e00\u4fa7\u8981\u505a\u7684\u4e8b\u3002 */
    interface Borrower<T : Any> {
        /** \u5f53\u6210\u5f53\u524d\u6807\u7b7e\u7528(\u501f\u8fdb\u6765)\u3002\u501f\u4e0d\u8fdb\u6765\u8fd4\u56de false\u3002 */
        fun take(tab: T): Boolean
        /** \u8fd8\u56de\u6765(\u4e0d\u518d\u7528\u5b83)\u3002 */
        fun giveBack(tab: T)
        /** \u501f\u7684\u6362\u6210\u4e86 [next]\u3002 */
        fun swap(prev: T, next: T)
        /** \u7528\u6237\u5173\u6389\u4e86\u9875\u9762:\u6536\u4e0b [tab] \u5f53\u81ea\u5df1\u7684\u6807\u7b7e\u63a5\u7740\u7528;\u6536\u4e0d\u4e0b\u8fd4\u56de false\u3002 */
        fun adopt(tab: T): Boolean
        /** \u7528\u6237\u4eb2\u624b\u6478\u4e86\u8fd9\u4e00\u9875\u3002 */
        fun touched()
    }

    /** \u501f\u51fa\u53bb\u7684\u4e00\u4efd:\u5bf9\u8bdd [conversationId] \u91cc\u8fd0\u884c [runKey] \u7684\u4efb\u52a1\u501f\u7740 [tab];[touches] \u662f\u501f\u51fa\u671f\u95f4\u7528\u6237\u6478\u4e86\u51e0\u4e0b\u3002 */
    class Loan<T : Any> internal constructor(val conversationId: String, val runKey: String, tab: T) {
        var tab: T = tab
            internal set
        var touches: Int = 0
            internal set
        internal var borrower: Borrower<T>? = null
    }

    private var offered: String? = null
    private var loan: Loan<T>? = null

    private val _lentTo = MutableStateFlow<String?>(null)
    /** \u6b64\u523b\u501f\u7740\u9875\u9762\u7684\u90a3\u4e2a\u5bf9\u8bdd;\u6ca1\u501f\u51fa\u53bb\u4e3a null\u3002 */
    val lentTo: StateFlow<String?> = _lentTo.asStateFlow()

    /** \u6b64\u523b\u501f\u51fa\u53bb\u7684\u90a3\u4e00\u4efd;\u6ca1\u6709\u4e3a null\u3002 */
    val current: Loan<T>? get() = loan

    /** \u7528\u6237\u5728\u9875\u9762\u4e0a\u95ee\u4e86,\u7b54\u5e94\u501f\u7ed9\u5bf9\u8bdd [conversationId] \u7684\u4e0b\u4e00\u4e2a\u4efb\u52a1(\u66ff\u6362\u5148\u524d\u7b54\u5e94\u7684)\u3002 */
    fun offer(conversationId: String) {
        offered = conversationId
    }

    /** \u7b54\u5e94\u8fc7\u3001\u8fd8\u6ca1\u88ab\u53d6\u8d70\u7684\u90a3\u4e2a\u5bf9\u8bdd\u3002 */
    val offeredTo: String? get() = offered

    /** \u9875\u9762\u6ca1\u4e86,\u7b54\u5e94\u8fc7\u7684\u4f5c\u5e9f\u3002 */
    fun withdraw() {
        offered = null
    }

    /**
     * \u5bf9\u8bdd [conversationId] \u7684\u4efb\u52a1 [runKey] \u5f00\u8dd1\u65f6\u6765\u53d6:\u7b54\u5e94\u8fc7\u7ed9\u8fd9\u4e2a\u5bf9\u8bdd\u3001\u6b64\u523b\u6709\u770b\u5f97\u89c1\u7684\u9875\u9762 [tab]\u3001\u53c8\u6ca1\u501f\u7ed9\u522b\u4eba\u65f6\u501f\u51fa,
     * \u7b54\u5e94\u7684\u968f\u4e4b\u7528\u6389;\u5426\u5219\u4e3a null\u3002
     */
    fun claim(conversationId: String, runKey: String, tab: T?): Loan<T>? {
        if (offered != conversationId || tab == null || loan != null) return null
        offered = null
        return Loan(conversationId, runKey, tab).also {
            loan = it
            _lentTo.value = conversationId
        }
    }

    /**
     * \u4efb\u52a1\u4e00\u4fa7\u51c6\u5907\u597d\u4e86:\u63a5\u4e0a [borrower] \u5e76\u628a\u5f53\u524d\u7684\u6807\u7b7e\u501f\u8fdb\u53bb\u3002\u501f\u51fa\u7684\u5df2\u7ecf\u6536\u56de(\u9875\u9762\u5728\u8fd9\u4e4b\u524d\u5173\u4e86)\u3001\u6216\u501f\u4e0d\u8fdb\u53bb\u65f6\u8fd4\u56de false,
     * \u501f\u4e0d\u8fdb\u53bb\u7684\u8fd9\u4e00\u4efd\u968f\u4e4b\u4f5c\u5e9f\u3002
     */
    fun bind(l: Loan<T>, borrower: Borrower<T>): Boolean {
        if (loan !== l) return false
        if (!borrower.take(l.tab)) {
            clear()
            return false
        }
        l.borrower = borrower
        return true
    }

    /** \u4efb\u52a1 [runKey] \u7ed3\u675f:\u501f\u7684\u8fd8\u56de\u6765\u3002\u4e0d\u662f\u5b83\u501f\u7684\u4e0d\u52a8\u3002 */
    fun end(runKey: String) {
        val l = loan?.takeIf { it.runKey == runKey } ?: return
        clear()
        l.borrower?.giveBack(l.tab)
    }

    /** \u770b\u5f97\u89c1\u7684\u6807\u7b7e\u4ece [prev] \u6362\u6210\u4e86 [next]:\u501f\u7684\u662f [prev] \u65f6\u8ddf\u7740\u6362\u3002 */
    fun swapped(prev: T, next: T) {
        val l = loan?.takeIf { it.tab == prev } ?: return
        l.tab = next
        l.borrower?.swap(prev, next)
    }

    /**
     * \u6d4f\u89c8\u5668\u9875\u8981\u5173\u6389\u6807\u7b7e [tab]:\u501f\u7740\u5b83\u7684\u4efb\u52a1\u6536\u4e0b\u4e86\u5c31\u8fd4\u56de true(\u8c03\u7528\u65b9\u4e0d\u518d\u9500\u6bc1\u5b83,\u4e5f\u4e0d\u518d\u7ba1\u5b83),\u5426\u5219 false\u3002
     * \u4e0d\u8bba\u6536\u6ca1\u6536\u4e0b,\u8fd9\u4e00\u4efd\u90fd\u7ed3\u675f\u4e86;\u7b54\u5e94\u8fc7\u3001\u8fd8\u6ca1\u53d6\u8d70\u7684\u4e5f\u4f5c\u5e9f\u3002
     */
    fun closing(tab: T): Boolean {
        offered = null
        val l = loan?.takeIf { it.tab == tab } ?: return false
        clear()
        val b = l.borrower ?: return false
        if (b.adopt(tab)) return true
        b.giveBack(tab)
        return false
    }

    /** \u7528\u6237\u4eb2\u624b\u6478\u4e86\u770b\u5f97\u89c1\u7684\u6807\u7b7e [tab]:\u501f\u7740\u5b83\u7684\u4efb\u52a1\u77e5\u9053\u4e00\u58f0\u3002 */
    fun touched(tab: T) {
        val l = loan?.takeIf { it.tab == tab } ?: return
        l.touches++
        l.borrower?.touched()
    }

    private fun clear() {
        loan = null
        _lentTo.value = null
    }
}
