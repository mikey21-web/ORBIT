package com.orbit.assistant.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** \u8bcd\u6807\u300cOrbit\u300d\u7edf\u4e00\u7528\u8fd9\u4e2a\u5b57\u91cd:\u6bd4\u6807\u9898\u8f7b\u4e00\u6863,\u9876\u680f\u3001\u4fa7\u680f\u3001\u56de\u7b54\u5934\u770b\u8d77\u6765\u662f\u540c\u4e00\u4e2a\u540d\u5b57\u3002 */
val WordmarkWeight = FontWeight.Medium

/** \u5b57\u53f7\u4e0e\u5b57\u91cd\u3002\u53ea\u5b9a\u5927\u5c0f\u3001\u5b57\u91cd\u3001\u884c\u9ad8,\u989c\u8272\u7531\u7528\u7684\u5730\u65b9\u7ed9\u3002 */
object OrbitType {
    /** \u5927\u6807\u9898:\u7a7a\u72b6\u6001\u3001\u6b22\u8fce\u9875\u3002 */
    val LargeTitle = TextStyle(fontSize = 28.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold)
    /** \u9875\u9762\u6807\u9898:\u9876\u680f\u3002 */
    val Title = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    /** \u6b63\u6587\u3001\u884c\u6807\u9898\u3002 */
    val Body = TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal)
    /** \u5361\u7247\u6807\u9898\u7b49\u9700\u8981\u5f3a\u8c03\u7684\u6b63\u6587\u3002 */
    val BodyStrong = TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    /** \u8bf4\u660e\u6587\u5b57\u3002 */
    val Caption = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal)
    /** \u5206\u7ec4\u5c0f\u6807\u9898\u3002 */
    val Label = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    /** \u63d0\u793a\u3001\u9875\u811a\u3002 */
    val Hint = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal)
    /** \u884c\u5c3e\u7684\u503c\u3002 */
    val Value = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal)
    /** \u5fbd\u6807\u3001\u6807\u7b7e\u3001\u6781\u5c0f\u7684\u8ba1\u6570\u3002 */
    val Micro = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal)
    /** \u8d85\u5927\u6570\u5b57:\u603b\u91cf\u3001\u9a8c\u8bc1\u7801\u7b49\u5c55\u793a\u7528\u5927\u6570\u5b57\u3002 */
    val Display = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
}

/** \u95f4\u8ddd\u3002\u9875\u9762\u5de6\u53f3\u7559 [Page]\u3002 */
object OrbitSpace {
    val S4 = 4.dp
    val S8 = 8.dp
    val S12 = 12.dp
    val S16 = 16.dp
    val S20 = 20.dp
    val S24 = 24.dp
    val Page = 16.dp
}

/** \u5404\u7c7b\u5143\u7d20\u7684\u5c3a\u5bf8\u3002 */
object OrbitSize {
    val TopBar = 56.dp
    val IconButton = 40.dp
    val RowMin = 52.dp
    val Button = 52.dp
    val Composer = 52.dp
    val Icon = 22.dp
    /** \u5217\u8868\u884c\u5de6\u8fb9\u7684\u56fe\u6807\u5757,\u91cc\u9762\u7684\u56fe\u5f62\u662f [TileIcon]\u3002 */
    val Tile = 30.dp
    val TileIcon = 18.dp
    /** \u884c\u5c3e\u7bad\u5934\u7b49\u5c0f\u56fe\u6807\u3002 */
    val SmallIcon = 16.dp
    const val IconStroke = 1.7f
}

/** \u5706\u89d2\u3002 */
object OrbitRadius {
    /** \u6781\u5c0f:\u5fbd\u6807\u3001\u5706\u70b9\u3002 */
    val Micro = 4.dp
    val BubbleTail = 6.dp
    val Tile = 9.dp
    /** \u5c0f\u5361\u7247\u3001\u56fe\u7247\u3001\u82af\u7247\u3002 */
    val Chip = 12.dp
    val Button = 14.dp
    val Card = 16.dp
    val Bubble = 20.dp
    /** \u804a\u5929\u91cc\u7528\u6237\u3001\u56de\u7b54\u6c14\u6ce1\u7684\u5706\u89d2\u3002 */
    val ChatBubble = 16.dp
    /** \u5927\u5361\u7247\u3001\u5bf9\u8bdd\u6846\u3001\u5e95\u90e8\u5f39\u7a97\u3002 */
    val Sheet = 24.dp
}

/** \u5e38\u7528\u5f62\u72b6;\u9876\u5c42\u5e38\u91cf,\u91cd\u7ec4\u65f6\u4e0d\u65b0\u5efa\u3002 */
object OrbitShapes {
    val Micro = RoundedCornerShape(OrbitRadius.Micro)
    val Card = RoundedCornerShape(OrbitRadius.Card)
    val Chip = RoundedCornerShape(OrbitRadius.Chip)
    val Sheet = RoundedCornerShape(OrbitRadius.Sheet)
    /** \u5e95\u90e8\u5f39\u7a97:\u4e0a\u9762\u4e24\u4e2a\u89d2\u5706\u3001\u4e0b\u9762\u76f4\u89d2\u3002 */
    val SheetTop = RoundedCornerShape(topStart = OrbitRadius.Bubble, topEnd = OrbitRadius.Bubble)
    /** \u7528\u6237\u6d88\u606f\u6c14\u6ce1:\u53f3\u4e0b\u89d2\u662f\u5c3e\u89d2\u3002 */
    val UserBubble = RoundedCornerShape(OrbitRadius.ChatBubble, OrbitRadius.ChatBubble, OrbitRadius.BubbleTail, OrbitRadius.ChatBubble)
    /** Orbit \u7684\u56de\u7b54:\u5de6\u4e0b\u89d2\u662f\u5c3e\u89d2,\u548c\u7528\u6237\u6c14\u6ce1\u5bf9\u79f0\u3002 */
    val AnswerBubble = RoundedCornerShape(OrbitRadius.ChatBubble, OrbitRadius.ChatBubble, OrbitRadius.ChatBubble, OrbitRadius.BubbleTail)
    /** Orbit \u8fde\u53d1\u65f6\u540e\u9762\u90a3\u51e0\u6761:\u548c\u4e0a\u4e00\u6761\u76f8\u8fde\u7684\u5de6\u4e0a\u89d2\u4e5f\u6536\u5c0f\u3002 */
    val AnswerBubbleJoined = RoundedCornerShape(OrbitRadius.BubbleTail, OrbitRadius.ChatBubble, OrbitRadius.ChatBubble, OrbitRadius.BubbleTail)
    val Button = RoundedCornerShape(OrbitRadius.Button)
    val Tile = RoundedCornerShape(OrbitRadius.Tile)
    /** \u8f93\u5165\u680f\u5916\u58f3:\u56fa\u5b9a\u5706\u89d2,\u591a\u884c\u65f6\u5706\u89d2\u4e0d\u53d8(\u4e0d\u50cf [Pill] \u90a3\u6837\u968f\u9ad8\u5ea6\u53d8\u5706)\u3002 */
    val Composer = RoundedCornerShape(OrbitRadius.Sheet)
    val Pill = CircleShape
}
