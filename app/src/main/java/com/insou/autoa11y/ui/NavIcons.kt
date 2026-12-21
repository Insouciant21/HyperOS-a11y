package com.insou.autoa11y.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// The glass icon set only provides one weight for Talkback and Install.
private fun navIcon(name: String, path: String) = ImageVector.Builder(
    name, 24.dp, 24.dp, 24f, 24f,
).addPath(
    pathData = addPathNodes(path),
    pathFillType = PathFillType.EvenOdd,
    fill = SolidColor(Color.Black),
).build()

internal val TalkbackOutline = navIcon(
    "TalkbackOutline",
    "M6 2H18Q22 2 22 6V14Q22 18 18 18H9L4 22Q2 23 2 21V6Q2 2 6 2Z " +
        "M6 4Q4 4 4 6V19.5L8.3 16H18Q20 16 20 14V6Q20 4 18 4Z " +
        "M7 8H9V12H7Z M11 6H13V14H11Z M15 8H17V12H15Z",
)

private const val InstallFrame = "M6 3H18Q23 3 23 8V16Q23 21 18 21H6Q1 21 1 16V8Q1 3 6 3Z "
private const val InstallCode = "M8 8.4L4.4 12L8 15.6L9.4 14.2L7.2 12L9.4 9.8Z " +
    "M13 8.5L9.5 14.5L11 15.5L14.5 9.5Z M16 8.4L19.6 12L16 15.6L14.6 14.2L16.8 12L14.6 9.8Z"

internal val InstallFill = navIcon("InstallFill", InstallFrame + InstallCode)
internal val InstallOutline = navIcon(
    "InstallOutline",
    InstallFrame + "M6 5Q3 5 3 8V16Q3 19 6 19H18Q21 19 21 16V8Q21 5 18 5Z " + InstallCode,
)
