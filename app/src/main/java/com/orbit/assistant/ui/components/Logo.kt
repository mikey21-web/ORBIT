package com.orbit.assistant.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R

@Composable
fun OrbitLogo(size: Dp, modifier: Modifier = Modifier, corner: Dp = size * 0.28f) {
    Image(
        painter = painterResource(R.drawable.orbit_logo_mark),
        contentDescription = null,
        modifier = modifier.size(size),
        contentScale = ContentScale.Fit,
        colorFilter = ColorFilter.tint(LocalContentColor.current),
    )
}

@Composable
fun OrbitWordmark(modifier: Modifier = Modifier, width: Dp = 200.dp, tint: Color? = null) {
    Image(
        painter = painterResource(R.drawable.orbit_launcher_art),
        contentDescription = null,
        modifier = modifier.width(width),
        contentScale = ContentScale.FillWidth,
        colorFilter = if (tint != null) ColorFilter.tint(tint) else null,
    )
}
