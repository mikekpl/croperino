package com.mikelau.croperino

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Colors of the crop screen. Create with [CroperinoDefaults.colors]. */
@Immutable
public data class CroperinoColors(
    /** Behind the image. */
    val background: Color,
    /** Scrim drawn over the image outside the crop area. */
    val overlay: Color,
    /** Crop area outline. */
    val cropBorder: Color,
    /** Corner / edge handles. */
    val handle: Color,
    /** Rule-of-thirds grid lines. */
    val grid: Color,
    /** Top bar and tool bar background. */
    val toolbar: Color,
    /** Icons and text on the toolbars. */
    val onToolbar: Color,
    /** Selected aspect ratio chip and the confirm button. */
    val accent: Color,
    /** Content drawn on [accent]. */
    val onAccent: Color,
)

/** User-visible text. Override for localisation. */
@Immutable
public data class CroperinoStrings(
    val title: String = "Crop",
    val cancel: String = "Cancel",
    val done: String = "Done",
    val rotateLeft: String = "Rotate left",
    val rotateRight: String = "Rotate right",
    val flip: String = "Flip",
    val reset: String = "Reset",
    val chooserTitle: String = "Select a photo",
    val camera: String = "Take a photo",
    val gallery: String = "Choose from gallery",
    val permissionTitle: String = "Camera access needed",
    val permissionMessage: String = "Camera access is turned off for this app. Enable it in Settings to take a photo.",
    val openSettings: String = "Open Settings",
)

public object CroperinoDefaults {
    public fun colors(
        background: Color = Color(0xFF0E0E10),
        overlay: Color = Color.Black.copy(alpha = 0.6f),
        cropBorder: Color = Color.White.copy(alpha = 0.9f),
        handle: Color = Color.White,
        grid: Color = Color.White.copy(alpha = 0.45f),
        toolbar: Color = Color(0xFF0E0E10),
        onToolbar: Color = Color.White,
        accent: Color = Color(0xFF2FBCA1),
        onAccent: Color = Color.Black,
    ): CroperinoColors = CroperinoColors(background, overlay, cropBorder, handle, grid, toolbar, onToolbar, accent, onAccent)
}

/** Material Symbols path data (Apache 2.0), embedded to avoid the material-icons dependency. */
internal object CroperinoIcons {
    val Close = icon("Close", "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z")
    val Check = icon("Check", "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    val RotateLeft = icon(
        "RotateLeft",
        "M7.11,8.53L5.7,7.11C4.8,8.27 4.24,9.61 4.07,11h2.02c0.14,-0.87 0.49,-1.72 1.02,-2.47zM6.09,13L4.07,13c0.17,1.39 0.72,2.73 1.62,3.89l1.41,-1.42c-0.52,-0.75 -0.87,-1.59 -1.01,-2.47zM7.1,18.32c1.16,0.9 2.51,1.44 3.9,1.61L11,17.9c-0.87,-0.15 -1.71,-0.49 -2.46,-1.03L7.1,18.32zM13,4.07L13,1L8.45,5.55 13,10L13,6.09c2.84,0.48 5,2.94 5,5.91s-2.16,5.43 -5,5.91v2.02c3.95,-0.49 7,-3.85 7,-7.93s-3.05,-7.44 -7,-7.93z",
    )
    val RotateRight = icon(
        "RotateRight",
        "M15.55,5.55L11,1v3.07C7.06,4.56 4,7.92 4,12s3.05,7.44 7,7.93v-2.02c-2.84,-0.48 -5,-2.94 -5,-5.91s2.16,-5.43 5,-5.91L11,10l4.55,-4.45zM19.93,11c-0.17,-1.39 -0.72,-2.73 -1.62,-3.89l-1.42,1.42c0.54,0.75 0.88,1.6 1.02,2.47h2.02zM13,17.9v2.02c1.39,-0.17 2.74,-0.71 3.9,-1.61l-1.44,-1.44c-0.75,0.54 -1.59,0.89 -2.46,1.03zM16.89,15.48l1.42,1.41c0.9,-1.16 1.45,-2.5 1.62,-3.89h-2.02c-0.14,0.87 -0.48,1.72 -1.02,2.48z",
    )
    val Flip = icon(
        "Flip",
        "M15,21h2v-2h-2v2zM19,9h2L21,7h-2v2zM3,5v14c0,1.1 0.9,2 2,2h4v-2L5,19L5,5h4L9,3L5,3c-1.1,0 -2,0.9 -2,2zM19,3v2h2c0,-1.1 -0.9,-2 -2,-2zM11,23h2L13,1h-2v22zM19,17h2v-2h-2v2zM15,5h2L17,3h-2v2zM19,13h2v-2h-2v2zM19,21c1.1,0 2,-0.9 2,-2h-2v2z",
    )
    val Reset = icon(
        "Reset",
        "M12,5V1L7,6l5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6 -6,-2.69 -6,-6H4c0,4.42 3.58,8 8,8s8,-3.58 8,-8 -3.58,-8 -8,-8z",
    )
    val Camera = icon(
        "Camera",
        "M12,8.8a3.2,3.2 0,1 0,0 6.4a3.2,3.2 0,1 0,0 -6.4zM9,2L7.17,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2h-3.17L15,2H9zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5z",
    )
    val Gallery = icon(
        "Gallery",
        "M22,16V4c0,-1.1 -0.9,-2 -2,-2H8c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2zM11,12l2.03,2.71L16,11l4,5H8l3,-4zM2,6v14c0,1.1 0.9,2 2,2h14v-2H4V6H2z",
    )

    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .build()
}
