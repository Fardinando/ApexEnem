package com.apexenem.android.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.apexenem.android.R

enum class LogoVariant(@DrawableRes val resId: Int) {
    Favicon(R.drawable.logo_favicon),
    FaviconA(R.drawable.logo_favicon_a),
    Horizontal(R.drawable.logo_horizontal),
    Vertical(R.drawable.logo_vertical),
    Texto(R.drawable.logo_texto),
}

@Composable
fun Logo(
    variant: LogoVariant = LogoVariant.FaviconA,
    modifier: Modifier = Modifier,
    colorFilter: ColorFilter? = null,
) {
    Image(
        painter = painterResource(id = variant.resId),
        contentDescription = "ApexEnem",
        modifier = modifier,
        contentScale = ContentScale.Fit,
        colorFilter = colorFilter,
    )
}
