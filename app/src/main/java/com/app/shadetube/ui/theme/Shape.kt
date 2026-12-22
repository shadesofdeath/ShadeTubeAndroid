package com.app.shadetube.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Desktop artwork and panel corners, pill controls and touch-friendly sheets. */
val ShadeShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp), // cover
    small = RoundedCornerShape(50), // chip
    medium = RoundedCornerShape(2.dp), // card
    large = RoundedCornerShape(2.dp), // panel
    extraLarge = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp), // bottom sheet
)

val PillShape = RoundedCornerShape(50)

object ShadeRadius {
    val cover = RoundedCornerShape(2.dp)
    val coverLarge = RoundedCornerShape(2.dp) // Now Playing 348 cover
    val chip = RoundedCornerShape(50)
    val card = RoundedCornerShape(2.dp)
    val miniPlayer = RoundedCornerShape(32.dp)
    val panel = RoundedCornerShape(2.dp)
    val sheet = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    val dialog = RoundedCornerShape(2.dp)
    val pill = PillShape
}

/** tokens.json → spacing (4dp grid) and size. */
object ShadeDimens {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val section = 24.dp
    val screenEdge = 20.dp

    val touchMin = 48.dp
    val icon = 24.dp
    val iconSmall = 16.dp
    val avatar = 40.dp
    val listRow = 60.dp
    val coverRow = 44.dp
    val coverMini = 48.dp
    val coverTile = 132.dp
    val coverTileSmall = 116.dp
    val coverHero = 148.dp
    val coverNowPlaying = 348.dp
    val playButton = 76.dp
    val chipHeight = 36.dp
    val buttonHeight = 48.dp
    val miniPlayer = 64.dp
    val navBar = 80.dp

    /** Content bottom padding above nav bar + mini player (README: bottom = 80 + 12 for the mini player). */
    val miniPlayerBottom = 92.dp

    /** Snackbars sit above nav bar + mini player: 80 + 64 + 24. */
    val snackbarBottom = 168.dp
}
