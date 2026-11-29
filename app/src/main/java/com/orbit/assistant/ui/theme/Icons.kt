package com.orbit.assistant.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes

/**
 * \u81ea\u5df1\u753b\u7684\u7ebf\u6761\u56fe\u6807:24 \u89c6\u7a97\u3001\u9ed8\u8ba4\u663e\u793a 22dp\u3001\u7ebf\u5bbd 1.7\u3001\u5706\u5934\u5706\u89d2\u3002\u989c\u8272\u7531 Icon \u7684 tint \u7ed9\u3002
 * \u90fd\u662f object \u91cc\u7684\u5e38\u91cf,\u53ea\u5efa\u4e00\u6b21;\u4e2a\u522b\u8981\u5728\u5c0f\u5c3a\u5bf8\u4e0b\u770b\u6e05\u7684(\u52fe\u3001\u53d1\u9001\u3001\u7bad\u5934\u3001\u5173\u95ed)\u7ebf\u5bbd\u52a0\u7c97\u4e00\u70b9\u3002
 */
object OrbitIcons {
    private fun stroke(name: String, vararg paths: String, width: Float = OrbitSize.IconStroke): ImageVector =
        ImageVector.Builder(name, OrbitSize.Icon, OrbitSize.Icon, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun filled(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, OrbitSize.Icon, OrbitSize.Icon, 24f, 24f).apply {
            paths.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()

    val Menu = stroke("menu", "M4 7 h16 M4 12 h16 M4 17 h10")
    /** \u65b0\u5bf9\u8bdd:\u4e00\u652f\u7b14\u3002 */
    val New = stroke("new", "M12 20 h8", "M16.5 3.5 a2.1 2.1 0 0 1 3 3 L7 19 l-4 1 l1 -4 z")
    /** \u6539\u540d:\u4e00\u652f\u659c\u653e\u7684\u7b14,\u7b14\u5934\u540e\u9762\u4e00\u9053\u7b8d(\u548c\u300c\u65b0\u5bf9\u8bdd\u300d\u4e0d\u540c,\u4e0b\u9762\u4e0d\u5e26\u6a2a\u7ebf)\u3002 */
    val Edit = stroke("edit", "M16.5 3.5 a2.1 2.1 0 0 1 3 3 L7 19 l-4 1 l1 -4 z", "M14.5 5.5 l4 4")
    val Back = stroke("back", "M15 5 l-7 7 l7 7")
    val Forward = stroke("forward", "M9 5 l7 7 l-7 7")
    val Chevron = stroke("chevron", "M9 6 l6 6 l-6 6", width = 2f)
    val Plus = stroke("plus", "M12 5 v14 M5 12 h14")
    /** \u53d1\u9001\u3002 */
    val Up = stroke("up", "M12 19 V5 M6 11 l6 -6 l6 6", width = 2.2f)
    /** \u56de\u5230\u5e95\u90e8\u3002 */
    val Down = stroke("down", "M12 5 V19 M6 13 l6 6 l6 -6", width = 2.2f)
    val Check = stroke("check", "M5 12.5 l4.5 4.5 L19 7.5", width = 2.2f)
    val Close = stroke("close", "M6 6 l12 12 M18 6 L6 18", width = 2f)
    /** \u591a\u9009:\u52fe\u9009\u6e05\u5355\u3002 */
    val ListChecks = stroke("list-checks", "M3 17 l2 2 l4 -4", "M3 7 l2 2 l4 -4", "M13 6 h8 M13 12 h8 M13 18 h8")
    /** \u52a0\u5165\u6e05\u5355:\u6e05\u5355\u53f3\u8fb9\u4e00\u4e2a\u52a0\u53f7\u3002 */
    val ListPlus = stroke("list-plus", "M11 12 H3 M16 6 H3 M16 18 H3", "M18 9 v6 M21 12 h-6")
    /** \u5b8c\u5168\u9000\u51fa:\u7535\u6e90\u952e\u3002 */
    val Power = stroke("power", "M12 3 v8", "M18.36 6.64 a8 8 0 1 1 -12.73 0")
    val Search = stroke("search", "M4 11 a7 7 0 1 0 14 0 a7 7 0 1 0 -14 0", "M20 20 l-4 -4")
    /** \u5237\u65b0:\u5dee\u4e00\u70b9\u95ed\u5408\u7684\u5706,\u53f3\u4e0a\u89d2\u4e00\u4e2a\u7bad\u5934\u3002 */
    val Refresh = stroke("refresh", "M19.5 12 a7.5 7.5 0 1 1 -2.2 -5.3", "M19.5 4.5 v4 h-4")
    val Trash = stroke("trash", "M4 7 h16 M9 7 V4.5 h6 V7", "M6.5 7 l1 13 h9 l1 -13")
    /** \u8bed\u97f3\u8f6c\u6587\u5b57:\u4e00\u652f\u8bdd\u7b52\u3002 */
    val Mic = stroke("mic", "M9 6 a3 3 0 0 1 6 0 v5 a3 3 0 0 1 -6 0 z", "M5 11 a7 7 0 0 0 14 0", "M12 18 v3")
    /** \u9ea6\u514b\u98ce\u5173\u4e86:\u8bdd\u7b52\u52a0\u4e00\u9053\u659c\u7ebf(\u901a\u8bdd\u9759\u97f3)\u3002 */
    val MicOff = stroke("mic-off", "M9 6 a3 3 0 0 1 6 0 v5 a3 3 0 0 1 -6 0 z", "M5 11 a7 7 0 0 0 14 0", "M12 18 v3", "M4 4 l16 16")
    /** \u6302\u65ad:\u6a2a\u653e\u7684\u542c\u7b52\u3002 */
    val HangUp = stroke(
        "hang-up",
        "M3.5 14.5 c0 -3 3.8 -5.5 8.5 -5.5 s8.5 2.5 8.5 5.5 l-0.3 1.3 a1 1 0 0 1 -1.2 0.7 l-3 -0.8 a1 1 0 0 1 -0.7 -1 v-1.6 " +
            "c-2.1 -0.7 -4.5 -0.7 -6.6 0 v1.6 a1 1 0 0 1 -0.7 1 l-3 0.8 a1 1 0 0 1 -1.2 -0.7 z",
    )
    /** \u952e\u76d8:\u6539\u7528\u6253\u5b57\u3002 */
    val Keyboard = stroke(
        "keyboard", "M5.5 6 h13 a2.5 2.5 0 0 1 2.5 2.5 v7 a2.5 2.5 0 0 1 -2.5 2.5 h-13 a2.5 2.5 0 0 1 -2.5 -2.5 v-7 a2.5 2.5 0 0 1 2.5 -2.5 z",
        "M7 10 h.01 M10.3 10 h.01 M13.7 10 h.01 M17 10 h.01 M8 14.5 h8",
    )
    /** \u8f7b\u91cf\u6a21\u578b:\u4e00\u7247\u53f6\u5b50\u3002 */
    val Leaf = stroke("leaf", "M5 19 c0 -8 5 -13 14 -14 c0 9 -5 14 -13 14", "M5 19 l7 -7")
    val Apps = stroke(
        "apps",
        "M5.8 4 h2.9 a1.8 1.8 0 0 1 1.8 1.8 v2.9 a1.8 1.8 0 0 1 -1.8 1.8 h-2.9 a1.8 1.8 0 0 1 -1.8 -1.8 v-2.9 a1.8 1.8 0 0 1 1.8 -1.8 z",
        "M15.3 4 h2.9 a1.8 1.8 0 0 1 1.8 1.8 v2.9 a1.8 1.8 0 0 1 -1.8 1.8 h-2.9 a1.8 1.8 0 0 1 -1.8 -1.8 v-2.9 a1.8 1.8 0 0 1 1.8 -1.8 z",
        "M5.8 13.5 h2.9 a1.8 1.8 0 0 1 1.8 1.8 v2.9 a1.8 1.8 0 0 1 -1.8 1.8 h-2.9 a1.8 1.8 0 0 1 -1.8 -1.8 v-2.9 a1.8 1.8 0 0 1 1.8 -1.8 z",
        "M15.3 13.5 h2.9 a1.8 1.8 0 0 1 1.8 1.8 v2.9 a1.8 1.8 0 0 1 -1.8 1.8 h-2.9 a1.8 1.8 0 0 1 -1.8 -1.8 v-2.9 a1.8 1.8 0 0 1 1.8 -1.8 z",
    )
    val Globe = stroke(
        "globe", "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0",
        "M3 12 h18 M12 3 c2.5 2.6 3.8 5.6 3.8 9 s-1.3 6.4 -3.8 9 c-2.5 -2.6 -3.8 -5.6 -3.8 -9 s1.3 -6.4 3.8 -9 z",
    )
    val Doc = stroke(
        "doc", "M14 3 H7 a2 2 0 0 0 -2 2 v14 a2 2 0 0 0 2 2 h10 a2 2 0 0 0 2 -2 V8 z", "M14 3 v5 h5 M9 13 h6 M9 17 h4",
    )
    /** \u6587\u4ef6\u5939:\u8bbe\u5907\u76ee\u5f55\u3002 */
    val Folder = stroke(
        "folder",
        "M3.5 6.5 a2 2 0 0 1 2 -2 h4 l2 2.5 h7 a2 2 0 0 1 2 2 v8.5 a2 2 0 0 1 -2 2 h-13 a2 2 0 0 1 -2 -2 z",
    )
    /** \u67f1\u72b6\u56fe:Token \u7528\u91cf\u3002 */
    val Chart = stroke("chart", "M4 20 h16", "M7 16 v-4 M12 16 V6 M17 16 v-7")
    val Clock = stroke("clock", "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0", "M12 7 v5 l3 2")
    /** \u65e5\u5386:\u9009\u65e5\u671f\u3002 */
    val Calendar = stroke(
        "calendar",
        "M5 5.5 h14 a2 2 0 0 1 2 2 v12 a2 2 0 0 1 -2 2 H5 a2 2 0 0 1 -2 -2 v-12 a2 2 0 0 1 2 -2 z",
        "M3 10.5 h18 M8 3.5 v4 M16 3.5 v4",
    )
    val Alarm = stroke(
        "alarm", "M5 13 a7 7 0 1 0 14 0 a7 7 0 1 0 -14 0", "M12 10 v3 l2 1.5 M5 4 L2.5 6.5 M19 4 l2.5 2.5",
    )
    val Message = stroke("message", "M21 12 a8 8 0 0 1 -11.6 7.1 L4 20 l1 -4.6 A8 8 0 1 1 21 12 z")
    /** \u4eba:\u5173\u6ce8\u67d0\u4e2a\u4eba\u3001\u5bf9\u67d0\u4e2a\u4eba\u505a\u4ec0\u4e48\u3002 */
    val Person = stroke(
        "person", "M8.5 8 a3.5 3.5 0 1 0 7 0 a3.5 3.5 0 1 0 -7 0",
        "M4.5 20 a7.5 7.5 0 0 1 15 0",
    )
    val Heart = stroke(
        "heart", "M12 20.5 s-8 -4.6 -8 -10.4 A4.6 4.6 0 0 1 12 7 a4.6 4.6 0 0 1 8 3.1 c0 5.8 -8 10.4 -8 10.4 z",
    )
    val Gear = stroke(
        "gear", "M9 12 a3 3 0 1 0 6 0 a3 3 0 1 0 -6 0",
        "M19.4 15 a1.7 1.7 0 0 0 0.3 1.8 l0.1 0.1 a2 2 0 1 1 -2.8 2.8 l-0.1 -0.1 a1.7 1.7 0 0 0 -1.8 -0.3 " +
            "a1.7 1.7 0 0 0 -1 1.5 V21 a2 2 0 1 1 -4 0 v-0.1 a1.7 1.7 0 0 0 -1.1 -1.6 a1.7 1.7 0 0 0 -1.8 0.3 " +
            "l-0.1 0.1 a2 2 0 1 1 -2.8 -2.8 l0.1 -0.1 a1.7 1.7 0 0 0 0.3 -1.8 a1.7 1.7 0 0 0 -1.5 -1 H3 " +
            "a2 2 0 1 1 0 -4 h0.1 a1.7 1.7 0 0 0 1.6 -1.1 a1.7 1.7 0 0 0 -0.3 -1.8 l-0.1 -0.1 a2 2 0 1 1 2.8 -2.8 " +
            "l0.1 0.1 a1.7 1.7 0 0 0 1.8 0.3 H9 a1.7 1.7 0 0 0 1 -1.5 V3 a2 2 0 1 1 4 0 v0.1 a1.7 1.7 0 0 0 1 1.5 " +
            "a1.7 1.7 0 0 0 1.8 -0.3 l0.1 -0.1 a2 2 0 1 1 2.8 2.8 l-0.1 0.1 a1.7 1.7 0 0 0 -0.3 1.8 V9 " +
            "a1.7 1.7 0 0 0 1.5 1 H21 a2 2 0 1 1 0 4 h-0.1 a1.7 1.7 0 0 0 -1.5 1 z",
    )
    /** \u661f\u5149:\u6a21\u578b\u3002 */
    val Spark = stroke(
        "spark", "M12 3 l1.9 5.6 L19.5 10.5 L13.9 12.4 L12 18 l-1.9 -5.6 L4.5 10.5 l5.6 -1.9 z",
        "M19 17 l0.7 2 l2 0.7 l-2 0.7 L19 22.4 l-0.7 -2 l-2 -0.7 l2 -0.7 z",
    )
    /** \u76f8\u673a:\u673a\u8eab\u52a0\u955c\u5934(\u7528\u7cfb\u7edf\u76f8\u673a\u62cd\u7167)\u3002 */
    val PhotoCamera = stroke(
        "photo-camera", "M4 8 h3 l2 -2.5 h6 l2 2.5 h3 v11 H4 z", "M8.4 13 a3.6 3.6 0 1 0 7.2 0 a3.6 3.6 0 1 0 -7.2 0",
    )
    /** \u7167\u7247:\u76f8\u6846\u91cc\u4e00\u5ea7\u5c71\u3001\u4e00\u4e2a\u592a\u9633\u3002 */
    val Photo = stroke(
        "photo",
        "M6 4.5 h12 a2.5 2.5 0 0 1 2.5 2.5 v10 a2.5 2.5 0 0 1 -2.5 2.5 h-12 a2.5 2.5 0 0 1 -2.5 -2.5 v-10 a2.5 2.5 0 0 1 2.5 -2.5 z",
        "M7.4 10 a1.6 1.6 0 1 0 3.2 0 a1.6 1.6 0 1 0 -3.2 0", "M20.5 16 l-5 -5 l-8 8.5",
    )
    /** \u4e00\u53e0\u7167\u7247:\u540e\u9762\u9732\u51fa\u7b2c\u4e8c\u5f20\u7684\u4e00\u89d2(\u8fd8\u6709\u66f4\u591a\u7167\u7247)\u3002 */
    val Photos = stroke(
        "photos",
        "M8.5 4.5 h8 a2.5 2.5 0 0 1 2.5 2.5 v8.5",
        "M7 7.5 h7.5 a2.5 2.5 0 0 1 2.5 2.5 v7 a2.5 2.5 0 0 1 -2.5 2.5 h-7.5 a2.5 2.5 0 0 1 -2.5 -2.5 v-7 a2.5 2.5 0 0 1 2.5 -2.5 z",
        "M6.8 16.3 l2.4 -2.4 l1.8 1.8 l2.2 -2.2 l1.9 1.9",
    )
    /** \u622a\u5c4f:\u4e00\u5757\u5c4f,\u4e0a\u9762\u4e00\u6761,\u4e2d\u95f4\u4e00\u4e2a\u5706(\u622a\u4e0b\u6b64\u523b\u7684\u5c4f\u5e55)\u3002 */
    val Camera = stroke(
        "camera",
        "M6 4 h12 a3 3 0 0 1 3 3 v10 a3 3 0 0 1 -3 3 h-12 a3 3 0 0 1 -3 -3 v-10 a3 3 0 0 1 3 -3 z",
        "M3 9 h18 M8 4 v5",
        "M9.4 14.5 a2.6 2.6 0 1 0 5.2 0 a2.6 2.6 0 1 0 -5.2 0",
    )
    val Phone = stroke(
        "phone",
        "M9 2.5 h6 a2.5 2.5 0 0 1 2.5 2.5 v14 a2.5 2.5 0 0 1 -2.5 2.5 h-6 a2.5 2.5 0 0 1 -2.5 -2.5 v-14 a2.5 2.5 0 0 1 2.5 -2.5 z",
        "M11 18.5 h2",
    )
    /** \u542c\u7b52:\u6253\u8bed\u97f3\u901a\u8bdd(\u4e0e\u300c\u624b\u673a\u300d\u533a\u5206,\u4e00\u773c\u770b\u51fa\u662f\u6253\u7535\u8bdd)\u3002 */
    val Handset = stroke(
        "handset",
        "M6.39 5.17 A9.1 9.1 0 0 1 18.82 17.6 A2.5 2.5 0 0 1 16.32 13.27 A4.1 4.1 0 0 0 10.72 7.67 A2.5 2.5 0 0 1 6.39 5.17 Z",
    )
    val Moon = stroke("moon", "M20 14.5 A8 8 0 0 1 9.5 4 a8 8 0 1 0 10.5 10.5 z")
    /** \u4e00\u4e2a\u70b9\u548c\u4e24\u5708\u6ce2\u7eb9:\u7559\u610f\u7740\u5468\u56f4\u7684\u52a8\u9759(\u4e3b\u52a8\u80fd\u529b)\u3002 */
    val Ripple = stroke(
        "ripple", "M11.4 12 a0.6 0.6 0 1 0 1.2 0 a0.6 0.6 0 1 0 -1.2 0",
        "M8.6 8.6 a4.8 4.8 0 0 0 0 6.8 M15.4 8.6 a4.8 4.8 0 0 1 0 6.8",
        "M5.6 5.6 a9 9 0 0 0 0 12.8 M18.4 5.6 a9 9 0 0 1 0 12.8",
    )
    val Bell = stroke("bell", "M18 16 V11 a6 6 0 1 0 -12 0 v5 l-2 2 h16 z M10 20.5 a2 2 0 0 0 4 0")
    val Key = stroke("key", "M4 15 a4 4 0 1 0 8 0 a4 4 0 1 0 -8 0", "M10.8 12.2 L20 3 M17 6 l3 3 M14.5 8.5 l2 2")
    val Terminal = stroke(
        "terminal",
        "M5.5 4 h13 a2.5 2.5 0 0 1 2.5 2.5 v11 a2.5 2.5 0 0 1 -2.5 2.5 h-13 a2.5 2.5 0 0 1 -2.5 -2.5 v-11 a2.5 2.5 0 0 1 2.5 -2.5 z",
        "M7 9 l3 3 l-3 3 M13 15 h4",
    )
    /** \u8def\u7ebf:\u8bb0\u4f4f\u7684\u64cd\u4f5c\u8def\u7ebf\u3002 */
    val Route = stroke(
        "route", "M3.5 18 a2.5 2.5 0 1 0 5 0 a2.5 2.5 0 1 0 -5 0", "M15.5 6 a2.5 2.5 0 1 0 5 0 a2.5 2.5 0 1 0 -5 0",
        "M8.5 18 H15 a3 3 0 0 0 0 -6 H9 a3 3 0 0 1 0 -6 h6.5",
    )
    /** \u6273\u624b:\u6062\u590d\u4e0e\u4fee\u590d\u3002 */
    val Wrench = stroke(
        "wrench", "M14.7 6.3 a4 4 0 0 0 -5.4 5.4 L3.5 17.5 l3 3 l5.8 -5.8 a4 4 0 0 0 5.4 -5.4 l-2.6 2.6 l-2.4 -0.6 l-0.6 -2.4 z",
    )
    val Code = stroke("code", "M8 7 l-5 5 l5 5 M16 7 l5 5 l-5 5")
    /** \u51e0\u5757\u5c4f\u53e0\u5728\u4e00\u8d77:\u6b63\u5728\u8fd0\u884c\u7684\u865a\u62df\u5c4f\u3002 */
    val Screens = stroke(
        "screens",
        "M3.5 5.5 h13 a1.5 1.5 0 0 1 1.5 1.5 v7 a1.5 1.5 0 0 1 -1.5 1.5 h-13 a1.5 1.5 0 0 1 -1.5 -1.5 v-7 a1.5 1.5 0 0 1 1.5 -1.5 z",
        "M7.5 19 h9 M12 15.5 v3",
        "M19.5 8.5 h1 a1.5 1.5 0 0 1 1.5 1.5 v7 a1.5 1.5 0 0 1 -1.5 1.5 h-1",
    )
    val Info = stroke("info", "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0", "M12 11 v5.5 M12 7.8 v0.2")

    // \u5173\u4e8e\u9875:\u66f4\u65b0\u8bb0\u5f55\u3001\u53cd\u9988\u95ee\u9898\u3001\u804a\u5929(\u8054\u7cfb\u4f5c\u8005)\u3001X\u3001\u8bf4\u660e\u6587\u6863
    val Lines = stroke("lines", "M9 7 h11 M9 12 h11 M9 17 h11", "M4.5 7 h0.01 M4.5 12 h0.01 M4.5 17 h0.01", width = 2f)
    val Bug = stroke(
        "bug", "M8 9 h8 v6 a4 4 0 0 1 -8 0 z",
        "M9 9 a3 3 0 0 1 6 0 M4 13 h4 M16 13 h4 M5 8 l3 2 M19 8 l-3 2 M5 19 l3 -2 M19 19 l-3 -2",
    )
    val Chats = stroke(
        "chats", "M9.5 5 C5.9 5 3 7.4 3 10.4 c0 1.7 0.9 3.2 2.4 4.2 L5 17 l2.6 -1.4 c0.6 0.2 1.2 0.3 1.9 0.3",
        "M21 14.5 c0 -2.6 -2.5 -4.7 -5.6 -4.7 s-5.6 2.1 -5.6 4.7 s2.5 4.7 5.6 4.7 c0.6 0 1.2 -0.1 1.7 -0.2 L19.5 20 l-0.4 -2 c1.2 -0.9 1.9 -2.1 1.9 -3.5 z",
    )
    val XMark = stroke("x-mark", "M4.5 4.5 l15 15 M19.5 4.5 l-6.2 6.9 M10.7 13.6 L4.5 19.5")
    val Book = stroke("book", "M5 4.5 h6 a2 2 0 0 1 2 2 V20 a1.5 1.5 0 0 0 -1.5 -1.5 H5 z", "M19 4.5 h-6 M19 4.5 v14 h-5.5")
    /** \u56de\u5f62\u9488:\u9644\u4ef6\u3002 */
    val Paperclip = stroke(
        "paperclip", "M21 11.5 l-8.5 8.5 a5.4 5.4 0 0 1 -7.6 -7.6 L13.4 4 a3.6 3.6 0 0 1 5.1 5.1 L10 17.6 a1.8 1.8 0 0 1 -2.6 -2.6 L15.3 7",
    )
    val Eye = stroke("eye", "M2 12 s3.6 -7 10 -7 s10 7 10 7 s-3.6 7 -10 7 S2 12 2 12 z", "M9 12 a3 3 0 1 0 6 0 a3 3 0 1 0 -6 0")
    /** \u773c\u775b\u52a0\u4e00\u9053\u659c\u7ebf:\u4e0d\u663e\u793a(\u5173\u6389\u5c0f\u753b\u9762)\u3002 */
    val EyeOff = stroke("eye-off", "M2 12 s3.6 -7 10 -7 s10 7 10 7 s-3.6 7 -10 7 S2 12 2 12 z", "M9 12 a3 3 0 1 0 6 0 a3 3 0 1 0 -6 0", "M4 4 L20 20")
    val Link = stroke(
        "link",
        "M10 14 a4.5 4.5 0 0 0 6.4 0 l3 -3 a4.5 4.5 0 0 0 -6.4 -6.4 L12 5.6 M14 10 a4.5 4.5 0 0 0 -6.4 0 l-3 3 a4.5 4.5 0 0 0 6.4 6.4 l1 -1",
    )
    /** \u5206\u4eab:\u5411\u4e0a\u7684\u7bad\u5934\u51fa\u76d2\u5b50\u3002 */
    val Share = stroke("share", "M12 15 V3.5 M7.5 8 L12 3.5 L16.5 8", "M8 11 H6 v9 h12 v-9 h-2")
    /** \u4e0b\u8f7d:\u4e00\u4e2a\u5411\u4e0b\u7bad\u5934\u843d\u8fdb\u6258\u76d8\u3002 */
    val Download = stroke("download", "M12 4 v11", "M7 10.5 l5 5 l5 -5", "M5 19.5 h14")
    /** \u7528\u5176\u4ed6\u5e94\u7528\u6253\u5f00:\u659c\u5411\u5916\u7684\u7bad\u5934\u51fa\u65b9\u6846\u3002 */
    val External = stroke("external", "M14 4 h6 v6 M20 4 l-9 9", "M18 14 v5 a1 1 0 0 1 -1 1 H5 a1 1 0 0 1 -1 -1 V7 a1 1 0 0 1 1 -1 h5")
    /** \u623f\u5b50:\u6d4f\u89c8\u5668\u7684\u8d77\u59cb\u9875\u3002 */
    val Home = stroke("home", "M4 11 l8 -6.5 l8 6.5 M6.5 9.5 V19 h11 V9.5")
    /** \u4e09\u4e2a\u70b9:\u66f4\u591a\u3002 */
    val More = stroke(
        "more", "M4.7 12 a1.3 1.3 0 1 0 2.6 0 a1.3 1.3 0 1 0 -2.6 0", "M10.7 12 a1.3 1.3 0 1 0 2.6 0 a1.3 1.3 0 1 0 -2.6 0",
        "M16.7 12 a1.3 1.3 0 1 0 2.6 0 a1.3 1.3 0 1 0 -2.6 0",
    )
    /** \u9501:\u52a0\u5bc6\u8fde\u63a5\u7684\u7f51\u9875\u3002 */
    val Lock = stroke(
        "lock", "M7.5 10.5 h9 a2 2 0 0 1 2 2 v5 a2 2 0 0 1 -2 2 h-9 a2 2 0 0 1 -2 -2 v-5 a2 2 0 0 1 2 -2 z",
        "M8.5 10.5 V8 a3.5 3.5 0 0 1 7 0 v2.5", width = 2.2f,
    )
    val Copy = stroke(
        "copy", "M10 8 h7 a2 2 0 0 1 2 2 v7 a2 2 0 0 1 -2 2 h-7 a2 2 0 0 1 -2 -2 v-7 a2 2 0 0 1 2 -2 z", "M5 15 V6 a1 1 0 0 1 1 -1 h9",
    )
    /** \u5f15\u7528:\u5f80\u56de\u6307\u7684\u7bad\u5934(\u63a5\u7740\u524d\u9762\u90a3\u6761\u8bf4)\u3002 */
    val Quote = stroke("quote", "M9.5 6.5 L4.5 11.5 l5 5", "M4.5 11.5 h9 a5.5 5.5 0 0 1 5.5 5.5 v1")
    /** \u5f15\u5bfc\u5f53\u524d\u4efb\u52a1:\u5411\u53f3\u8f6c\u5165\u7684\u5f2f\u7bad\u5934\u3002 */
    val Steer = stroke("steer", "M15 4 l5 5 -5 5", "M20 9 H10 a6 6 0 0 0 -6 6 v5")
    /** \u9009\u62e9\u6587\u5b57:\u6587\u5b57\u5149\u6807\u3002 */
    val SelectText = stroke("select-text", "M9 4.5 h6 M9 19.5 h6 M12 4.5 v15")
    /** \u56fe\u9489:\u7f6e\u9876\u4e86\u7684\u5bf9\u8bdd\u3002 */
    val Pin = stroke("pin", "M9 3.5 h6 M10 3.5 v5.5 l-3 3.5 h10 l-3 -3.5 V3.5", "M12 12.5 V20.5")
    /** \u5f52\u6863:\u5e26\u76d6\u5b50\u7684\u5c0f\u76d2\u5b50,\u76d6\u5b50\u4e0b\u9762\u4e00\u9053\u53d6\u51fa\u7684\u53e3\u3002 */
    val Archive = stroke(
        "archive", "M4 7 h16 v3 h-16 z", "M6 10 v9 a1 1 0 0 0 1 1 h10 a1 1 0 0 0 1 -1 v-9", "M10 14 h4",
    )
    /** \u661f:\u5e38\u7528\u7f51\u7ad9\u3002 */
    val Star = stroke("star", "M12 4.5 l2.3 4.7 l5.2 0.8 l-3.8 3.6 l0.9 5.1 L12 16.3 l-4.6 2.4 l0.9 -5.1 L4.5 10 l5.2 -0.8 z")
    /** \u4e66\u7b7e:\u4e0b\u9762\u4e00\u4e2a V \u5f62\u7f3a\u53e3\u3002 */
    val Bookmark = stroke("bookmark", "M7 4.5 h10 v15 l-5 -3.5 l-5 3.5 z")
    /** \u663e\u793a\u5668:\u7535\u8111\u7248\u7f51\u9875\u3002 */
    val Desktop = stroke("desktop", "M5 5 h14 a1.5 1.5 0 0 1 1.5 1.5 v8 a1.5 1.5 0 0 1 -1.5 1.5 H5 a1.5 1.5 0 0 1 -1.5 -1.5 v-8 A1.5 1.5 0 0 1 5 5 z", "M9 20 h6 M12 16 v4")
    val Shield = stroke("shield", "M12 3 l7.5 3 v5.5 c0 4.6 -3.2 8.4 -7.5 9.5 c-4.3 -1.1 -7.5 -4.9 -7.5 -9.5 V6 z")
    /** \u624b:\u65e0\u969c\u788d\u3002 */
    val Hand = stroke(
        "hand",
        "M8.4 12 V5.4 a1.44 1.44 0 0 1 2.88 0 V10.8 m0 -5.4 v-1.2 a1.44 1.44 0 0 1 2.88 0 V10.8 m0 -4.2 a1.44 1.44 0 0 1 2.88 0 " +
            "V14.4 a6 6 0 0 1 -6 6 h-0.6 a5.4 5.4 0 0 1 -4.32 -2.16 L4.2 15 a1.56 1.56 0 0 1 2.4 -1.92 L8.4 14.4",
    )
    /** \u592a\u9633:\u5c4f\u5e55\u5e38\u4eae\u3001\u7701\u7535\u3002 */
    val Sun = stroke(
        "sun", "M8.4 12 a3.6 3.6 0 1 0 7.2 0 a3.6 3.6 0 1 0 -7.2 0",
        "M12 3 v1.8 M12 19.2 v1.8 M3 12 H4.8 M19.2 12 h1.8 M5.64 5.64 l1.2 1.2 M17.16 17.16 l1.2 1.2 M5.64 18.36 l1.2 -1.2 M17.16 6.84 l1.2 -1.2",
    )
    val Mute = stroke("mute", "M4.2 9.6 h3.6 l4.8 -3.6 v12 l-4.8 -3.6 h-3.6 z", "M16.8 9.6 l4.8 4.8 M21.6 9.6 l-4.8 4.8")
    /** \u97f3\u91cf:\u6062\u590d\u58f0\u97f3\u3002 */
    val Sound = stroke(
        "sound",
        "M4.2 9.6 h3.6 l4.8 -3.6 v12 l-4.8 -3.6 h-3.6 z",
        "M16.2 8.4 a5.1 5.1 0 0 1 0 7.2 M19.2 5.4 a9.2 9.2 0 0 1 0 13.2",
    )

    /** \u5b9e\u5fc3:\u505c\u6b62\u3002 */
    val Stop = filled(
        "stop",
        "M8.28 6 h7.44 a2.28 2.28 0 0 1 2.28 2.28 v7.44 a2.28 2.28 0 0 1 -2.28 2.28 H8.28 A2.28 2.28 0 0 1 6 15.72 V8.28 A2.28 2.28 0 0 1 8.28 6 z",
    )
    /** \u5b9e\u5fc3:\u64ad\u653e(\u64cd\u4f5c\u56de\u653e)\u3002 */
    val Play = filled("play", "M8 5 v14 l11 -7 z")
    /** \u5b9e\u5fc3:\u611f\u53f9\u53f7\u3002 */
    val Exclaim = filled(
        "exclaim", "M12 4.5 a1.5 1.5 0 0 1 1.5 1.5 v7.5 a1.5 1.5 0 0 1 -3 0 V6 A1.5 1.5 0 0 1 12 4.5 z",
        "M10.2 18.72 a1.8 1.8 0 1 0 3.6 0 a1.8 1.8 0 1 0 -3.6 0",
    )
}
