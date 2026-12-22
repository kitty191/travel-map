package com.tripmap.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight built-in vector icons replacing the ~45 MB material-icons-extended dependency.
 * All icons follow standard 24x24 Material Rounded geometry.
 */
object TripIcons {

    private fun materialIcon(name: String, block: PathBuilder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                fillAlpha = 1f,
                stroke = null,
                strokeAlpha = 1f,
                strokeLineWidth = 1f,
                strokeLineCap = StrokeCap.Butt,
                strokeLineJoin = StrokeJoin.Bevel,
                strokeLineMiter = 1f,
                pathFillType = PathFillType.NonZero,
                pathBuilder = block
            )
        }.build()
    }

    val ChevronRight: ImageVector by lazy {
        materialIcon("ChevronRight") {
            moveTo(9.29f, 6.71f)
            curveTo(8.9f, 7.1f, 8.9f, 7.73f, 9.29f, 8.12f)
            lineTo(13.17f, 12f)
            lineTo(9.29f, 15.88f)
            curveTo(8.9f, 16.27f, 8.9f, 16.9f, 9.29f, 17.29f)
            curveTo(9.68f, 17.68f, 10.31f, 17.68f, 10.7f, 17.29f)
            lineTo(15.29f, 12.7f)
            curveTo(15.68f, 12.31f, 15.68f, 11.68f, 15.29f, 11.29f)
            lineTo(10.7f, 6.7f)
            curveTo(10.32f, 6.32f, 9.68f, 6.32f, 9.29f, 6.71f)
            close()
        }
    }

    val Navigation: ImageVector by lazy {
        materialIcon("Navigation") {
            moveTo(12.93f, 4.26f)
            lineTo(19.08f, 19.25f)
            curveTo(19.42f, 20.08f, 18.57f, 20.91f, 17.75f, 20.55f)
            lineTo(12.4f, 18.18f)
            curveTo(12.15f, 18.07f, 11.86f, 18.07f, 11.6f, 18.18f)
            lineTo(6.25f, 20.55f)
            curveTo(5.43f, 20.91f, 4.58f, 20.08f, 4.92f, 19.25f)
            lineTo(11.07f, 4.26f)
            curveTo(11.41f, 3.43f, 12.58f, 3.43f, 12.93f, 4.26f)
            close()
        }
    }

    val PersonAdd: ImageVector by lazy {
        materialIcon("PersonAdd") {
            moveTo(15f, 12f)
            curveTo(17.21f, 12f, 19f, 10.21f, 19f, 8f)
            reflectiveCurveTo(17.21f, 4f, 15f, 4f)
            reflectiveCurveTo(11f, 5.79f, 11f, 8f)
            reflectiveCurveTo(12.79f, 12f, 15f, 12f)
            close()
            moveTo(6f, 10f)
            verticalLineTo(7f)
            horizontalLineTo(4f)
            verticalLineTo(10f)
            horizontalLineTo(1f)
            verticalLineTo(12f)
            horizontalLineTo(4f)
            verticalLineTo(15f)
            horizontalLineTo(6f)
            verticalLineTo(12f)
            horizontalLineTo(9f)
            verticalLineTo(10f)
            horizontalLineTo(6f)
            close()
            moveTo(15f, 14f)
            curveTo(12.33f, 14f, 7f, 15.34f, 7f, 18f)
            verticalLineTo(20f)
            horizontalLineTo(23f)
            verticalLineTo(18f)
            curveTo(23f, 15.34f, 17.67f, 14f, 15f, 14f)
            close()
        }
    }

    val LightMode: ImageVector by lazy {
        materialIcon("LightMode") {
            moveTo(12f, 7f)
            curveTo(9.24f, 7f, 7f, 9.24f, 7f, 12f)
            reflectiveCurveTo(9.24f, 17f, 12f, 17f)
            reflectiveCurveTo(17f, 14.76f, 17f, 12f)
            reflectiveCurveTo(14.76f, 7f, 12f, 7f)
            close()
            moveTo(11f, 2f)
            horizontalLineTo(13f)
            verticalLineTo(5f)
            horizontalLineTo(11f)
            close()
            moveTo(11f, 19f)
            horizontalLineTo(13f)
            verticalLineTo(22f)
            horizontalLineTo(11f)
            close()
            moveTo(2f, 11f)
            horizontalLineTo(5f)
            verticalLineTo(13f)
            horizontalLineTo(2f)
            close()
            moveTo(19f, 11f)
            horizontalLineTo(22f)
            verticalLineTo(13f)
            horizontalLineTo(19f)
            close()
            moveTo(4.93f, 6.34f)
            lineTo(6.34f, 4.93f)
            lineTo(8.46f, 7.05f)
            lineTo(7.05f, 8.46f)
            close()
            moveTo(15.54f, 16.95f)
            lineTo(16.95f, 15.54f)
            lineTo(19.07f, 17.66f)
            lineTo(17.66f, 19.07f)
            close()
            moveTo(17.66f, 4.93f)
            lineTo(19.07f, 6.34f)
            lineTo(16.95f, 8.46f)
            lineTo(15.54f, 7.05f)
            close()
            moveTo(7.05f, 15.54f)
            lineTo(8.46f, 16.95f)
            lineTo(6.34f, 19.07f)
            lineTo(4.93f, 17.66f)
            close()
        }
    }

    val DarkMode: ImageVector by lazy {
        materialIcon("DarkMode") {
            moveTo(11.01f, 3.05f)
            curveTo(6.51f, 3.54f, 3f, 7.36f, 3f, 12f)
            curveTo(3f, 16.97f, 7.03f, 21f, 12f, 21f)
            curveTo(16.63f, 21f, 20.45f, 17.5f, 20.95f, 13f)
            curveTo(21.02f, 12.37f, 20.38f, 11.9f, 19.8f, 12.16f)
            curveTo(18.93f, 12.55f, 17.96f, 12.77f, 16.95f, 12.77f)
            curveTo(13.09f, 12.77f, 9.95f, 9.63f, 9.95f, 5.77f)
            curveTo(9.95f, 4.89f, 10.12f, 4.05f, 10.42f, 3.28f)
            curveTo(10.64f, 2.71f, 11.61f, 2.98f, 11.01f, 3.05f)
            close()
        }
    }

    val MyLocation: ImageVector by lazy {
        materialIcon("MyLocation") {
            moveTo(12f, 8f)
            curveTo(9.79f, 8f, 8f, 9.79f, 8f, 12f)
            reflectiveCurveTo(9.79f, 16f, 12f, 16f)
            reflectiveCurveTo(16f, 14.21f, 16f, 12f)
            reflectiveCurveTo(14.21f, 8f, 12f, 8f)
            close()
            moveTo(20.94f, 11f)
            curveTo(20.48f, 6.83f, 17.17f, 3.52f, 13f, 3.06f)
            verticalLineTo(1f)
            horizontalLineTo(11f)
            verticalLineTo(3.06f)
            curveTo(6.83f, 3.52f, 3.52f, 6.83f, 3.06f, 11f)
            horizontalLineTo(1f)
            verticalLineTo(13f)
            horizontalLineTo(3.06f)
            curveTo(3.52f, 17.17f, 6.83f, 20.48f, 11f, 20.94f)
            verticalLineTo(23f)
            horizontalLineTo(13f)
            verticalLineTo(20.94f)
            curveTo(17.17f, 20.48f, 20.48f, 17.17f, 20.94f, 13f)
            horizontalLineTo(23f)
            verticalLineTo(11f)
            horizontalLineTo(20.94f)
            close()
            moveTo(12f, 19f)
            curveTo(8.13f, 19f, 5f, 15.87f, 5f, 12f)
            reflectiveCurveTo(8.13f, 5f, 12f, 5f)
            reflectiveCurveTo(19f, 8.13f, 19f, 12f)
            reflectiveCurveTo(15.87f, 19f, 12f, 19f)
            close()
        }
    }

    val Flag: ImageVector by lazy {
        materialIcon("Flag") {
            moveTo(14.4f, 6f)
            lineTo(14f, 4f)
            horizontalLineTo(5f)
            verticalLineTo(21f)
            horizontalLineTo(7f)
            verticalLineTo(14f)
            horizontalLineTo(12.6f)
            lineTo(13f, 16f)
            horizontalLineTo(20f)
            verticalLineTo(6f)
            horizontalLineTo(14.4f)
            close()
        }
    }

    val Schedule: ImageVector by lazy {
        materialIcon("Schedule") {
            moveTo(11.99f, 2f)
            curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveTo(6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 11.99f, 2f)
            close()
            moveTo(12f, 20f)
            curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f)
            reflectiveCurveTo(7.58f, 4f, 12f, 4f)
            reflectiveCurveTo(20f, 7.58f, 20f, 12f)
            reflectiveCurveTo(16.42f, 20f, 12f, 20f)
            close()
            moveTo(12.5f, 7f)
            horizontalLineTo(11f)
            verticalLineTo(13f)
            lineTo(16.25f, 16.15f)
            lineTo(17f, 14.92f)
            lineTo(12.5f, 12.25f)
            verticalLineTo(7f)
            close()
        }
    }

    val ExpandLess: ImageVector by lazy {
        materialIcon("ExpandLess") {
            moveTo(11.29f, 8.71f)
            lineTo(6.7f, 13.3f)
            curveTo(6.31f, 13.69f, 6.31f, 14.32f, 6.7f, 14.71f)
            curveTo(7.09f, 15.1f, 7.72f, 15.1f, 8.11f, 14.71f)
            lineTo(12f, 10.83f)
            lineTo(15.88f, 14.71f)
            curveTo(16.27f, 15.1f, 16.9f, 15.1f, 17.29f, 14.71f)
            curveTo(17.68f, 14.32f, 17.68f, 13.69f, 17.29f, 13.3f)
            lineTo(12.7f, 8.71f)
            curveTo(12.32f, 8.32f, 11.68f, 8.32f, 11.29f, 8.71f)
            close()
        }
    }

    val ExpandMore: ImageVector by lazy {
        materialIcon("ExpandMore") {
            moveTo(15.88f, 9.29f)
            lineTo(12f, 13.17f)
            lineTo(8.12f, 9.29f)
            curveTo(7.73f, 8.9f, 7.1f, 8.9f, 6.71f, 9.29f)
            curveTo(6.32f, 9.68f, 6.32f, 10.31f, 6.71f, 10.7f)
            lineTo(11.3f, 15.29f)
            curveTo(11.69f, 15.68f, 12.32f, 15.68f, 12.71f, 15.29f)
            lineTo(17.3f, 10.7f)
            curveTo(17.69f, 10.31f, 17.69f, 9.68f, 17.3f, 9.29f)
            curveTo(16.91f, 8.91f, 16.27f, 8.9f, 15.88f, 9.29f)
            close()
        }
    }

    val ArrowUpward: ImageVector by lazy {
        materialIcon("ArrowUpward") {
            moveTo(4f, 12f)
            lineTo(5.41f, 13.41f)
            lineTo(11f, 7.83f)
            verticalLineTo(20f)
            horizontalLineTo(13f)
            verticalLineTo(7.83f)
            lineTo(18.58f, 13.42f)
            lineTo(20f, 12f)
            lineTo(12f, 4f)
            close()
        }
    }

    val ArrowDownward: ImageVector by lazy {
        materialIcon("ArrowDownward") {
            moveTo(20f, 12f)
            lineTo(18.59f, 10.59f)
            lineTo(13f, 16.17f)
            verticalLineTo(4f)
            horizontalLineTo(11f)
            verticalLineTo(16.17f)
            lineTo(5.42f, 10.58f)
            lineTo(4f, 12f)
            lineTo(12f, 20f)
            close()
        }
    }

    val DeleteOutline: ImageVector by lazy {
        materialIcon("DeleteOutline") {
            moveTo(6f, 19f)
            curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f)
            horizontalLineTo(16f)
            curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f)
            verticalLineTo(7f)
            horizontalLineTo(6f)
            verticalLineTo(19f)
            close()
            moveTo(8f, 9f)
            horizontalLineTo(16f)
            verticalLineTo(19f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            close()
            moveTo(15.5f, 4f)
            lineTo(14.5f, 3f)
            horizontalLineTo(9.5f)
            lineTo(8.5f, 4f)
            horizontalLineTo(5f)
            verticalLineTo(6f)
            horizontalLineTo(19f)
            verticalLineTo(4f)
            horizontalLineTo(15.5f)
            close()
        }
    }

    val DirectionsTransit: ImageVector by lazy {
        materialIcon("DirectionsTransit") {
            moveTo(12f, 2f)
            curveTo(8f, 2f, 4f, 2.5f, 4f, 6f)
            verticalLineTo(15.5f)
            curveTo(4f, 17.43f, 5.57f, 19f, 7.5f, 19f)
            lineTo(6f, 20.5f)
            verticalLineTo(21f)
            horizontalLineTo(18f)
            verticalLineTo(20.5f)
            lineTo(16.5f, 19f)
            curveTo(18.43f, 19f, 20f, 17.43f, 20f, 15.5f)
            verticalLineTo(6f)
            curveTo(20f, 2.5f, 16.42f, 2f, 12f, 2f)
            close()
            moveTo(7.5f, 17f)
            curveTo(6.67f, 17f, 6f, 16.33f, 6f, 15.5f)
            reflectiveCurveTo(6.67f, 14f, 7.5f, 14f)
            reflectiveCurveTo(9f, 14.67f, 9f, 15.5f)
            reflectiveCurveTo(8.33f, 17f, 7.5f, 17f)
            close()
            moveTo(11f, 10f)
            horizontalLineTo(6f)
            verticalLineTo(6f)
            horizontalLineTo(11f)
            verticalLineTo(10f)
            close()
            moveTo(16.5f, 17f)
            curveTo(15.67f, 17f, 15f, 16.33f, 15f, 15.5f)
            reflectiveCurveTo(15.67f, 14f, 16.5f, 14f)
            reflectiveCurveTo(18f, 14.67f, 18f, 15.5f)
            reflectiveCurveTo(17.33f, 17f, 16.5f, 17f)
            close()
            moveTo(18f, 10f)
            horizontalLineTo(13f)
            verticalLineTo(6f)
            horizontalLineTo(18f)
            verticalLineTo(10f)
            close()
        }
    }

    val DirectionsCar: ImageVector by lazy {
        materialIcon("DirectionsCar") {
            moveTo(18.92f, 6.01f)
            curveTo(18.72f, 5.42f, 18.16f, 5f, 17.5f, 5f)
            horizontalLineTo(6.5f)
            curveTo(5.84f, 5f, 5.29f, 5.42f, 5.08f, 6.01f)
            lineTo(3f, 12f)
            verticalLineTo(20f)
            curveTo(3f, 20.55f, 3.45f, 21f, 4f, 21f)
            horizontalLineTo(5f)
            curveTo(5.55f, 21f, 6f, 20.55f, 6f, 20f)
            verticalLineTo(19f)
            horizontalLineTo(18f)
            verticalLineTo(20f)
            curveTo(18f, 20.55f, 18.45f, 21f, 19f, 21f)
            horizontalLineTo(20f)
            curveTo(20.55f, 21f, 21f, 20.55f, 21f, 20f)
            verticalLineTo(12f)
            lineTo(18.92f, 6.01f)
            close()
            moveTo(6.5f, 16f)
            curveTo(5.67f, 16f, 5f, 15.33f, 5f, 14.5f)
            reflectiveCurveTo(5.67f, 13f, 6.5f, 13f)
            reflectiveCurveTo(8f, 13.67f, 8f, 14.5f)
            reflectiveCurveTo(7.33f, 16f, 6.5f, 16f)
            close()
            moveTo(17.5f, 16f)
            curveTo(16.67f, 16f, 16f, 15.33f, 16f, 14.5f)
            reflectiveCurveTo(16.67f, 13f, 17.5f, 13f)
            reflectiveCurveTo(19f, 13.67f, 19f, 14.5f)
            reflectiveCurveTo(18.33f, 16f, 17.5f, 16f)
            close()
            moveTo(5f, 11f)
            lineTo(6.5f, 6.5f)
            horizontalLineTo(17.5f)
            lineTo(19f, 11f)
            horizontalLineTo(5f)
            close()
        }
    }

    val DirectionsWalk: ImageVector by lazy {
        materialIcon("DirectionsWalk") {
            moveTo(13.5f, 5.5f)
            curveTo(14.6f, 5.5f, 15.5f, 4.6f, 15.5f, 3.5f)
            reflectiveCurveTo(14.6f, 1.5f, 13.5f, 1.5f)
            reflectiveCurveTo(11.5f, 2.4f, 11.5f, 3.5f)
            reflectiveCurveTo(12.4f, 5.5f, 13.5f, 5.5f)
            close()
            moveTo(9.8f, 8.9f)
            lineTo(7f, 23f)
            horizontalLineTo(9.1f)
            lineTo(10.9f, 15f)
            lineTo(13f, 17f)
            verticalLineTo(23f)
            horizontalLineTo(15f)
            verticalLineTo(15.5f)
            lineTo(12.9f, 13.5f)
            lineTo(13.5f, 10.5f)
            curveTo(14.8f, 12f, 16.8f, 13f, 19f, 13f)
            verticalLineTo(11f)
            curveTo(17.1f, 11f, 15.5f, 10f, 14.7f, 8.6f)
            lineTo(13.7f, 7f)
            curveTo(13.3f, 6.4f, 12.7f, 6f, 12f, 6f)
            curveTo(11.7f, 6f, 11.5f, 6.1f, 11.2f, 6.1f)
            lineTo(6f, 8.3f)
            verticalLineTo(13f)
            horizontalLineTo(8f)
            verticalLineTo(9.6f)
            lineTo(9.8f, 8.9f)
            close()
        }
    }

    val DirectionsBike: ImageVector by lazy {
        materialIcon("DirectionsBike") {
            moveTo(15.5f, 5.5f)
            curveTo(16.6f, 5.5f, 17.5f, 4.6f, 17.5f, 3.5f)
            reflectiveCurveTo(16.6f, 1.5f, 15.5f, 1.5f)
            reflectiveCurveTo(13.5f, 2.4f, 13.5f, 3.5f)
            reflectiveCurveTo(14.4f, 5.5f, 15.5f, 5.5f)
            close()
            moveTo(5f, 12f)
            curveTo(2.2f, 12f, 0f, 14.2f, 0f, 17f)
            reflectiveCurveTo(2.2f, 22f, 5f, 22f)
            reflectiveCurveTo(10f, 19.8f, 10f, 17f)
            reflectiveCurveTo(7.8f, 12f, 5f, 12f)
            close()
            moveTo(5f, 20.5f)
            curveTo(3.1f, 20.5f, 1.5f, 18.9f, 1.5f, 17f)
            reflectiveCurveTo(3.1f, 13.5f, 5f, 13.5f)
            reflectiveCurveTo(8.5f, 15.1f, 8.5f, 17f)
            reflectiveCurveTo(6.9f, 20.5f, 5f, 20.5f)
            close()
            moveTo(10.8f, 10.5f)
            lineTo(13.2f, 8.1f)
            lineTo(14f, 8.9f)
            curveTo(15.3f, 10.2f, 17f, 11f, 19f, 11f)
            verticalLineTo(9f)
            curveTo(17.5f, 9f, 16.3f, 8.4f, 15.4f, 7.5f)
            lineTo(13.5f, 5.6f)
            curveTo(13.1f, 5.2f, 12.6f, 5f, 12f, 5f)
            curveTo(11.4f, 5f, 10.9f, 5.2f, 10.6f, 5.6f)
            lineTo(7.8f, 8.4f)
            curveTo(7.4f, 8.8f, 7.2f, 9.3f, 7.2f, 9.8f)
            curveTo(7.2f, 10.4f, 7.4f, 10.9f, 7.8f, 11.2f)
            lineTo(11f, 14f)
            verticalLineTo(19f)
            horizontalLineTo(13f)
            verticalLineTo(12.8f)
            lineTo(10.8f, 10.5f)
            close()
            moveTo(19f, 12f)
            curveTo(16.2f, 12f, 14f, 14.2f, 14f, 17f)
            reflectiveCurveTo(16.2f, 22f, 19f, 22f)
            reflectiveCurveTo(24f, 19.8f, 24f, 17f)
            reflectiveCurveTo(21.8f, 12f, 19f, 12f)
            close()
            moveTo(19f, 20.5f)
            curveTo(17.1f, 20.5f, 15.5f, 18.9f, 15.5f, 17f)
            reflectiveCurveTo(17.1f, 13.5f, 19f, 13.5f)
            reflectiveCurveTo(22.5f, 15.1f, 22.5f, 17f)
            reflectiveCurveTo(20.9f, 20.5f, 19f, 20.5f)
            close()
        }
    }

    val ContentCopy: ImageVector by lazy {
        materialIcon("ContentCopy") {
            moveTo(16f, 1f)
            horizontalLineTo(4f)
            curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f)
            verticalLineTo(17f)
            horizontalLineTo(4f)
            verticalLineTo(3f)
            horizontalLineTo(16f)
            verticalLineTo(1f)
            close()
            moveTo(19f, 5f)
            horizontalLineTo(8f)
            curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f)
            verticalLineTo(21f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f)
            horizontalLineTo(19f)
            curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f)
            verticalLineTo(7f)
            curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f)
            close()
            moveTo(19f, 21f)
            horizontalLineTo(8f)
            verticalLineTo(7f)
            horizontalLineTo(19f)
            verticalLineTo(21f)
            close()
        }
    }
}
