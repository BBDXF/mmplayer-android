package com.mmplayer.android.ui

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** Local copies of the Material icons (replaces material-icons-extended to save APK size). */
object AppIcons {
    val ChevronRight: ImageVector by lazy {
        materialIcon(name = "App.Filled.ChevronRight") {
        materialPath {
            moveTo(10.0f, 6.0f)
            lineTo(8.59f, 7.41f)
            lineTo(13.17f, 12.0f)
            lineToRelative(-4.58f, 4.59f)
            lineTo(10.0f, 18.0f)
            lineToRelative(6.0f, -6.0f)
            close()
        }
        }
    }

    val CreateNewFolder: ImageVector by lazy {
        materialIcon(name = "App.Filled.CreateNewFolder") {
        materialPath {
            moveTo(20.0f, 6.0f)
            horizontalLineToRelative(-8.0f)
            lineToRelative(-2.0f, -2.0f)
            lineTo(4.0f, 4.0f)
            curveToRelative(-1.11f, 0.0f, -1.99f, 0.89f, -1.99f, 2.0f)
            lineTo(2.0f, 18.0f)
            curveToRelative(0.0f, 1.11f, 0.89f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.11f, 0.0f, 2.0f, -0.89f, 2.0f, -2.0f)
            lineTo(22.0f, 8.0f)
            curveToRelative(0.0f, -1.11f, -0.89f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(19.0f, 14.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(3.0f)
            lineTo(14.0f, 9.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(3.0f)
            verticalLineToRelative(2.0f)
            close()
        }
        }
    }

    val DeleteOutline: ImageVector by lazy {
        materialIcon(name = "App.Filled.DeleteOutline") {
        materialPath {
            moveTo(6.0f, 19.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(8.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(18.0f, 7.0f)
            lineTo(6.0f, 7.0f)
            verticalLineToRelative(12.0f)
            close()
            moveTo(8.0f, 9.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(10.0f)
            lineTo(8.0f, 19.0f)
            lineTo(8.0f, 9.0f)
            close()
            moveTo(15.5f, 4.0f)
            lineToRelative(-1.0f, -1.0f)
            horizontalLineToRelative(-5.0f)
            lineToRelative(-1.0f, 1.0f)
            lineTo(5.0f, 4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(14.0f)
            lineTo(19.0f, 4.0f)
            close()
        }
        }
    }

    val Description: ImageVector by lazy {
        materialIcon(name = "App.Filled.Description") {
        materialPath {
            moveTo(14.0f, 2.0f)
            lineTo(6.0f, 2.0f)
            curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
            lineTo(4.0f, 20.0f)
            curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 1.99f, 2.0f)
            lineTo(18.0f, 22.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(20.0f, 8.0f)
            lineToRelative(-6.0f, -6.0f)
            close()
            moveTo(16.0f, 18.0f)
            lineTo(8.0f, 18.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(16.0f, 14.0f)
            lineTo(8.0f, 14.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(13.0f, 9.0f)
            lineTo(13.0f, 3.5f)
            lineTo(18.5f, 9.0f)
            lineTo(13.0f, 9.0f)
            close()
        }
        }
    }

    val Download: ImageVector by lazy {
        materialIcon(name = "App.Filled.Download") {
        materialPath {
            moveTo(5.0f, 20.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(5.0f)
            verticalLineTo(20.0f)
            close()
            moveTo(19.0f, 9.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineTo(3.0f)
            horizontalLineTo(9.0f)
            verticalLineToRelative(6.0f)
            horizontalLineTo(5.0f)
            lineToRelative(7.0f, 7.0f)
            lineTo(19.0f, 9.0f)
            close()
        }
        }
    }

    val PlaylistAdd: ImageVector by lazy {
        materialIcon(name = "App.Filled.PlaylistAdd") {
        materialPath {
            moveTo(14.0f, 10.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(11.0f)
            verticalLineTo(10.0f)
            close()
            moveTo(14.0f, 6.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(11.0f)
            verticalLineTo(6.0f)
            close()
            moveTo(18.0f, 14.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(18.0f)
            close()
            moveTo(3.0f, 16.0f)
            horizontalLineToRelative(7.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(3.0f)
            verticalLineTo(16.0f)
            close()
        }
        }
    }

    val Extension: ImageVector by lazy {
        materialIcon(name = "App.Filled.Extension") {
        materialPath {
            moveTo(20.5f, 11.0f)
            horizontalLineTo(19.0f)
            verticalLineTo(7.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineTo(3.5f)
            curveTo(13.0f, 2.12f, 11.88f, 1.0f, 10.5f, 1.0f)
            reflectiveCurveTo(8.0f, 2.12f, 8.0f, 3.5f)
            verticalLineTo(5.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
            verticalLineToRelative(3.8f)
            horizontalLineTo(3.5f)
            curveToRelative(1.49f, 0.0f, 2.7f, 1.21f, 2.7f, 2.7f)
            reflectiveCurveToRelative(-1.21f, 2.7f, -2.7f, 2.7f)
            horizontalLineTo(2.0f)
            verticalLineTo(20.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(3.8f)
            verticalLineToRelative(-1.5f)
            curveToRelative(0.0f, -1.49f, 1.21f, -2.7f, 2.7f, -2.7f)
            curveToRelative(1.49f, 0.0f, 2.7f, 1.21f, 2.7f, 2.7f)
            verticalLineTo(22.0f)
            horizontalLineTo(17.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(1.5f)
            curveToRelative(1.38f, 0.0f, 2.5f, -1.12f, 2.5f, -2.5f)
            reflectiveCurveTo(21.88f, 11.0f, 20.5f, 11.0f)
            close()
        }
        }
    }

    val Folder: ImageVector by lazy {
        materialIcon(name = "App.Filled.Folder") {
        materialPath {
            moveTo(10.0f, 4.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
            lineTo(2.0f, 18.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(8.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineToRelative(-8.0f)
            lineToRelative(-2.0f, -2.0f)
            close()
        }
        }
    }

    val GraphicEq: ImageVector by lazy {
        materialIcon(name = "App.Filled.GraphicEq") {
        materialPath {
            moveTo(7.0f, 18.0f)
            horizontalLineToRelative(2.0f)
            lineTo(9.0f, 6.0f)
            lineTo(7.0f, 6.0f)
            verticalLineToRelative(12.0f)
            close()
            moveTo(11.0f, 22.0f)
            horizontalLineToRelative(2.0f)
            lineTo(13.0f, 2.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(20.0f)
            close()
            moveTo(3.0f, 14.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-4.0f)
            lineTo(3.0f, 10.0f)
            verticalLineToRelative(4.0f)
            close()
            moveTo(15.0f, 18.0f)
            horizontalLineToRelative(2.0f)
            lineTo(17.0f, 6.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(12.0f)
            close()
            moveTo(19.0f, 10.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(-2.0f)
            close()
        }
        }
    }

    val LibraryMusic: ImageVector by lazy {
        materialIcon(name = "App.Filled.LibraryMusic") {
        materialPath {
            moveTo(20.0f, 2.0f)
            lineTo(8.0f, 2.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(12.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(12.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(22.0f, 4.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(18.0f, 7.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(5.5f)
            curveToRelative(0.0f, 1.38f, -1.12f, 2.5f, -2.5f, 2.5f)
            reflectiveCurveTo(10.0f, 13.88f, 10.0f, 12.5f)
            reflectiveCurveToRelative(1.12f, -2.5f, 2.5f, -2.5f)
            curveToRelative(0.57f, 0.0f, 1.08f, 0.19f, 1.5f, 0.51f)
            lineTo(14.0f, 5.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(4.0f, 6.0f)
            lineTo(2.0f, 6.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(-2.0f)
            lineTo(4.0f, 20.0f)
            lineTo(4.0f, 6.0f)
            close()
        }
        }
    }

    val Link: ImageVector by lazy {
        materialIcon(name = "App.Filled.Link") {
        materialPath {
            moveTo(3.9f, 12.0f)
            curveToRelative(0.0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
            horizontalLineToRelative(4.0f)
            lineTo(11.0f, 7.0f)
            lineTo(7.0f, 7.0f)
            curveToRelative(-2.76f, 0.0f, -5.0f, 2.24f, -5.0f, 5.0f)
            reflectiveCurveToRelative(2.24f, 5.0f, 5.0f, 5.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(-1.9f)
            lineTo(7.0f, 15.1f)
            curveToRelative(-1.71f, 0.0f, -3.1f, -1.39f, -3.1f, -3.1f)
            close()
            moveTo(8.0f, 13.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(-2.0f)
            lineTo(8.0f, 11.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(17.0f, 7.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(1.9f)
            horizontalLineToRelative(4.0f)
            curveToRelative(1.71f, 0.0f, 3.1f, 1.39f, 3.1f, 3.1f)
            reflectiveCurveToRelative(-1.39f, 3.1f, -3.1f, 3.1f)
            horizontalLineToRelative(-4.0f)
            lineTo(13.0f, 17.0f)
            horizontalLineToRelative(4.0f)
            curveToRelative(2.76f, 0.0f, 5.0f, -2.24f, 5.0f, -5.0f)
            reflectiveCurveToRelative(-2.24f, -5.0f, -5.0f, -5.0f)
            close()
        }
        }
    }

    val Lyrics: ImageVector by lazy {
        materialIcon(name = "App.Filled.Lyrics") {
        materialPath {
            moveTo(14.0f, 9.0f)
            curveToRelative(0.0f, -2.04f, 1.24f, -3.79f, 3.0f, -4.57f)
            verticalLineTo(4.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineTo(4.0f)
            curveTo(2.9f, 2.0f, 2.01f, 2.9f, 2.01f, 4.0f)
            lineTo(2.0f, 22.0f)
            lineToRelative(4.0f, -4.0f)
            horizontalLineToRelative(9.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineToRelative(-2.42f)
            curveTo(15.24f, 12.8f, 14.0f, 11.05f, 14.0f, 9.0f)
            close()
            moveTo(10.0f, 14.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(14.0f)
            close()
            moveTo(13.0f, 11.0f)
            horizontalLineTo(6.0f)
            verticalLineTo(9.0f)
            horizontalLineToRelative(7.0f)
            verticalLineTo(11.0f)
            close()
            moveTo(13.0f, 8.0f)
            horizontalLineTo(6.0f)
            verticalLineTo(6.0f)
            horizontalLineToRelative(7.0f)
            verticalLineTo(8.0f)
            close()
        }
        materialPath {
            moveTo(20.0f, 6.18f)
            curveTo(19.69f, 6.07f, 19.35f, 6.0f, 19.0f, 6.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
            curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
            reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
            verticalLineTo(3.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(1.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineTo(6.18f)
            close()
        }
        }
    }

    val MusicNote: ImageVector by lazy {
        materialIcon(name = "App.Filled.MusicNote") {
        materialPath {
            moveTo(12.0f, 3.0f)
            verticalLineToRelative(10.55f)
            curveToRelative(-0.59f, -0.34f, -1.27f, -0.55f, -2.0f, -0.55f)
            curveToRelative(-2.21f, 0.0f, -4.0f, 1.79f, -4.0f, 4.0f)
            reflectiveCurveToRelative(1.79f, 4.0f, 4.0f, 4.0f)
            reflectiveCurveToRelative(4.0f, -1.79f, 4.0f, -4.0f)
            verticalLineTo(7.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(3.0f)
            horizontalLineToRelative(-6.0f)
            close()
        }
        }
    }

    val Pause: ImageVector by lazy {
        materialIcon(name = "App.Filled.Pause") {
        materialPath {
            moveTo(6.0f, 19.0f)
            horizontalLineToRelative(4.0f)
            lineTo(10.0f, 5.0f)
            lineTo(6.0f, 5.0f)
            verticalLineToRelative(14.0f)
            close()
            moveTo(14.0f, 5.0f)
            verticalLineToRelative(14.0f)
            horizontalLineToRelative(4.0f)
            lineTo(18.0f, 5.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }
        }
    }

    val Public: ImageVector by lazy {
        materialIcon(name = "App.Filled.Public") {
        materialPath {
            moveTo(12.0f, 2.0f)
            curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.48f, 10.0f, 10.0f, 10.0f)
            reflectiveCurveToRelative(10.0f, -4.48f, 10.0f, -10.0f)
            reflectiveCurveTo(17.52f, 2.0f, 12.0f, 2.0f)
            close()
            moveTo(11.0f, 19.93f)
            curveToRelative(-3.95f, -0.49f, -7.0f, -3.85f, -7.0f, -7.93f)
            curveToRelative(0.0f, -0.62f, 0.08f, -1.21f, 0.21f, -1.79f)
            lineTo(9.0f, 15.0f)
            verticalLineToRelative(1.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            verticalLineToRelative(1.93f)
            close()
            moveTo(17.9f, 17.39f)
            curveToRelative(-0.26f, -0.81f, -1.0f, -1.39f, -1.9f, -1.39f)
            horizontalLineToRelative(-1.0f)
            verticalLineToRelative(-3.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            lineTo(8.0f, 12.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(2.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            lineTo(11.0f, 7.0f)
            horizontalLineToRelative(2.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineToRelative(-0.41f)
            curveToRelative(2.93f, 1.19f, 5.0f, 4.06f, 5.0f, 7.41f)
            curveToRelative(0.0f, 2.08f, -0.8f, 3.97f, -2.1f, 5.39f)
            close()
        }
        }
    }

    val Repeat: ImageVector by lazy {
        materialIcon(name = "App.Filled.Repeat") {
        materialPath {
            moveTo(7.0f, 7.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(3.0f)
            lineToRelative(4.0f, -4.0f)
            lineToRelative(-4.0f, -4.0f)
            verticalLineToRelative(3.0f)
            lineTo(5.0f, 5.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(2.0f)
            lineTo(7.0f, 7.0f)
            close()
            moveTo(17.0f, 17.0f)
            lineTo(7.0f, 17.0f)
            verticalLineToRelative(-3.0f)
            lineToRelative(-4.0f, 4.0f)
            lineToRelative(4.0f, 4.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineToRelative(12.0f)
            verticalLineToRelative(-6.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(4.0f)
            close()
        }
        }
    }

    val RepeatOne: ImageVector by lazy {
        materialIcon(name = "App.Filled.RepeatOne") {
        materialPath {
            moveTo(7.0f, 7.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(3.0f)
            lineToRelative(4.0f, -4.0f)
            lineToRelative(-4.0f, -4.0f)
            verticalLineToRelative(3.0f)
            lineTo(5.0f, 5.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(2.0f)
            lineTo(7.0f, 7.0f)
            close()
            moveTo(17.0f, 17.0f)
            lineTo(7.0f, 17.0f)
            verticalLineToRelative(-3.0f)
            lineToRelative(-4.0f, 4.0f)
            lineToRelative(4.0f, 4.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineToRelative(12.0f)
            verticalLineToRelative(-6.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(4.0f)
            close()
            moveTo(13.0f, 15.0f)
            lineTo(13.0f, 9.0f)
            horizontalLineToRelative(-1.0f)
            lineToRelative(-2.0f, 1.0f)
            verticalLineToRelative(1.0f)
            horizontalLineToRelative(1.5f)
            verticalLineToRelative(4.0f)
            lineTo(13.0f, 15.0f)
            close()
        }
        }
    }

    val Shuffle: ImageVector by lazy {
        materialIcon(name = "App.Filled.Shuffle") {
        materialPath {
            moveTo(10.59f, 9.17f)
            lineTo(5.41f, 4.0f)
            lineTo(4.0f, 5.41f)
            lineToRelative(5.17f, 5.17f)
            lineToRelative(1.42f, -1.41f)
            close()
            moveTo(14.5f, 4.0f)
            lineToRelative(2.04f, 2.04f)
            lineTo(4.0f, 18.59f)
            lineTo(5.41f, 20.0f)
            lineTo(17.96f, 7.46f)
            lineTo(20.0f, 9.5f)
            lineTo(20.0f, 4.0f)
            horizontalLineToRelative(-5.5f)
            close()
            moveTo(14.83f, 13.41f)
            lineToRelative(-1.41f, 1.41f)
            lineToRelative(3.13f, 3.13f)
            lineTo(14.5f, 20.0f)
            lineTo(20.0f, 20.0f)
            verticalLineToRelative(-5.5f)
            lineToRelative(-2.04f, 2.04f)
            lineToRelative(-3.13f, -3.13f)
            close()
        }
        }
    }

    val SkipNext: ImageVector by lazy {
        materialIcon(name = "App.Filled.SkipNext") {
        materialPath {
            moveTo(6.0f, 18.0f)
            lineToRelative(8.5f, -6.0f)
            lineTo(6.0f, 6.0f)
            verticalLineToRelative(12.0f)
            close()
            moveTo(16.0f, 6.0f)
            verticalLineToRelative(12.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(6.0f)
            horizontalLineToRelative(-2.0f)
            close()
        }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        materialIcon(name = "App.Filled.SkipPrevious") {
        materialPath {
            moveTo(6.0f, 6.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(12.0f)
            lineTo(6.0f, 18.0f)
            close()
            moveTo(9.5f, 12.0f)
            lineToRelative(8.5f, 6.0f)
            lineTo(18.0f, 6.0f)
            close()
        }
        }
    }

    val Translate: ImageVector by lazy {
        materialIcon(name = "App.Filled.Translate") {
        materialPath {
            moveTo(12.87f, 15.07f)
            lineToRelative(-2.54f, -2.51f)
            lineToRelative(0.03f, -0.03f)
            curveToRelative(1.74f, -1.94f, 2.98f, -4.17f, 3.71f, -6.53f)
            lineTo(17.0f, 6.0f)
            lineTo(17.0f, 4.0f)
            horizontalLineToRelative(-7.0f)
            lineTo(10.0f, 2.0f)
            lineTo(8.0f, 2.0f)
            verticalLineToRelative(2.0f)
            lineTo(1.0f, 4.0f)
            verticalLineToRelative(1.99f)
            horizontalLineToRelative(11.17f)
            curveTo(11.5f, 7.92f, 10.44f, 9.75f, 9.0f, 11.35f)
            curveTo(8.07f, 10.32f, 7.3f, 9.19f, 6.69f, 8.0f)
            horizontalLineToRelative(-2.0f)
            curveToRelative(0.73f, 1.63f, 1.73f, 3.17f, 2.98f, 4.56f)
            lineToRelative(-5.09f, 5.02f)
            lineTo(4.0f, 19.0f)
            lineToRelative(5.0f, -5.0f)
            lineToRelative(3.11f, 3.11f)
            lineToRelative(0.76f, -2.04f)
            close()
            moveTo(18.5f, 10.0f)
            horizontalLineToRelative(-2.0f)
            lineTo(12.0f, 22.0f)
            horizontalLineToRelative(2.0f)
            lineToRelative(1.12f, -3.0f)
            horizontalLineToRelative(4.75f)
            lineTo(21.0f, 22.0f)
            horizontalLineToRelative(2.0f)
            lineToRelative(-4.5f, -12.0f)
            close()
            moveTo(15.88f, 17.0f)
            lineToRelative(1.62f, -4.33f)
            lineTo(19.12f, 17.0f)
            horizontalLineToRelative(-3.24f)
            close()
        }
        }
    }

    val UploadFile: ImageVector by lazy {
        materialIcon(name = "App.Filled.UploadFile") {
        materialPath {
            moveTo(14.0f, 2.0f)
            lineTo(6.0f, 2.0f)
            curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
            lineTo(4.0f, 20.0f)
            curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 1.99f, 2.0f)
            lineTo(18.0f, 22.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(20.0f, 8.0f)
            lineToRelative(-6.0f, -6.0f)
            close()
            moveTo(18.0f, 20.0f)
            lineTo(6.0f, 20.0f)
            lineTo(6.0f, 4.0f)
            horizontalLineToRelative(7.0f)
            verticalLineToRelative(5.0f)
            horizontalLineToRelative(5.0f)
            verticalLineToRelative(11.0f)
            close()
            moveTo(8.0f, 15.01f)
            lineToRelative(1.41f, 1.41f)
            lineTo(11.0f, 14.84f)
            lineTo(11.0f, 19.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-4.16f)
            lineToRelative(1.59f, 1.59f)
            lineTo(16.0f, 15.01f)
            lineTo(12.01f, 11.0f)
            close()
        }
        }
    }

    val Visibility: ImageVector by lazy {
        materialIcon(name = "App.Filled.Visibility") {
        materialPath {
            moveTo(12.0f, 4.5f)
            curveTo(7.0f, 4.5f, 2.73f, 7.61f, 1.0f, 12.0f)
            curveToRelative(1.73f, 4.39f, 6.0f, 7.5f, 11.0f, 7.5f)
            reflectiveCurveToRelative(9.27f, -3.11f, 11.0f, -7.5f)
            curveToRelative(-1.73f, -4.39f, -6.0f, -7.5f, -11.0f, -7.5f)
            close()
            moveTo(12.0f, 17.0f)
            curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
            reflectiveCurveToRelative(2.24f, -5.0f, 5.0f, -5.0f)
            reflectiveCurveToRelative(5.0f, 2.24f, 5.0f, 5.0f)
            reflectiveCurveToRelative(-2.24f, 5.0f, -5.0f, 5.0f)
            close()
            moveTo(12.0f, 9.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
            reflectiveCurveToRelative(-1.34f, -3.0f, -3.0f, -3.0f)
            close()
        }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        materialIcon(name = "App.Filled.VisibilityOff") {
        materialPath {
            moveTo(12.0f, 7.0f)
            curveToRelative(2.76f, 0.0f, 5.0f, 2.24f, 5.0f, 5.0f)
            curveToRelative(0.0f, 0.65f, -0.13f, 1.26f, -0.36f, 1.83f)
            lineToRelative(2.92f, 2.92f)
            curveToRelative(1.51f, -1.26f, 2.7f, -2.89f, 3.43f, -4.75f)
            curveToRelative(-1.73f, -4.39f, -6.0f, -7.5f, -11.0f, -7.5f)
            curveToRelative(-1.4f, 0.0f, -2.74f, 0.25f, -3.98f, 0.7f)
            lineToRelative(2.16f, 2.16f)
            curveTo(10.74f, 7.13f, 11.35f, 7.0f, 12.0f, 7.0f)
            close()
            moveTo(2.0f, 4.27f)
            lineToRelative(2.28f, 2.28f)
            lineToRelative(0.46f, 0.46f)
            curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1.0f, 12.0f)
            curveToRelative(1.73f, 4.39f, 6.0f, 7.5f, 11.0f, 7.5f)
            curveToRelative(1.55f, 0.0f, 3.03f, -0.3f, 4.38f, -0.84f)
            lineToRelative(0.42f, 0.42f)
            lineTo(19.73f, 22.0f)
            lineTo(21.0f, 20.73f)
            lineTo(3.27f, 3.0f)
            lineTo(2.0f, 4.27f)
            close()
            moveTo(7.53f, 9.8f)
            lineToRelative(1.55f, 1.55f)
            curveToRelative(-0.05f, 0.21f, -0.08f, 0.43f, -0.08f, 0.65f)
            curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
            curveToRelative(0.22f, 0.0f, 0.44f, -0.03f, 0.65f, -0.08f)
            lineToRelative(1.55f, 1.55f)
            curveToRelative(-0.67f, 0.33f, -1.41f, 0.53f, -2.2f, 0.53f)
            curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
            curveToRelative(0.0f, -0.79f, 0.2f, -1.53f, 0.53f, -2.2f)
            close()
            moveTo(11.84f, 9.02f)
            lineToRelative(3.15f, 3.15f)
            lineToRelative(0.02f, -0.16f)
            curveToRelative(0.0f, -1.66f, -1.34f, -3.0f, -3.0f, -3.0f)
            lineToRelative(-0.17f, 0.01f)
            close()
        }
        }
    }

    val PlaylistAddMirrored: ImageVector by lazy {
        materialIcon(name = "App.AutoMirrored.Filled.PlaylistAdd", autoMirror = true) {
        materialPath {
            moveTo(14.0f, 10.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(11.0f)
            verticalLineTo(10.0f)
            close()
            moveTo(14.0f, 6.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(11.0f)
            verticalLineTo(6.0f)
            close()
            moveTo(18.0f, 14.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(18.0f)
            close()
            moveTo(3.0f, 16.0f)
            horizontalLineToRelative(7.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(3.0f)
            verticalLineTo(16.0f)
            close()
        }
        }
    }

    val QueueMusicMirrored: ImageVector by lazy {
        materialIcon(name = "App.AutoMirrored.Filled.QueueMusic", autoMirror = true) {
        materialPath {
            moveTo(15.0f, 6.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(12.0f)
            verticalLineTo(6.0f)
            close()
            moveTo(15.0f, 10.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(12.0f)
            verticalLineTo(10.0f)
            close()
            moveTo(3.0f, 16.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(3.0f)
            verticalLineTo(16.0f)
            close()
            moveTo(17.0f, 6.0f)
            verticalLineToRelative(8.18f)
            curveTo(16.69f, 14.07f, 16.35f, 14.0f, 16.0f, 14.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
            verticalLineTo(8.0f)
            horizontalLineToRelative(3.0f)
            verticalLineTo(6.0f)
            horizontalLineTo(17.0f)
            close()
        }
        }
    }

}
