package com.example.engine

import com.example.model.ClipTransform
import com.example.model.TimelineClip

data class ClipExportLayout(
    val centerOffsetPxX: Float,
    val centerOffsetPxY: Float,
    val targetPixelWidth: Float,
    val targetPixelHeight: Float,
    val rotationDeg: Float,
    val opacity: Float,
    val resolutionScaleRatio: Float
)

object ExportLayoutCalculator {

    /**
     * Automatically recalculates every clip's position, pixel dimensions, and scale factor
     * when the chosen Export resolution differs (larger, smaller, or different aspect ratio)
     * from the project's default canvas resolution.
     */
    fun computeClipExportLayout(
        clip: TimelineClip,
        transform: ClipTransform,
        projectWidth: Int,
        projectHeight: Int,
        exportWidth: Int,
        exportHeight: Int
    ): ClipExportLayout {
        val safeProjW = projectWidth.coerceAtLeast(1).toFloat()
        val safeProjH = projectHeight.coerceAtLeast(1).toFloat()
        val safeExpW = exportWidth.coerceAtLeast(1).toFloat()
        val safeExpH = exportHeight.coerceAtLeast(1).toFloat()

        // Relative normalized offsets map directly to the export frame dimensions
        val offsetPxX = transform.offsetX * safeExpW
        val offsetPxY = transform.offsetY * safeExpH

        // Scale using the uncropped source frame so cropping slices edges off without zooming
        val origW = clip.sourceWidth.coerceAtLeast(1).toFloat()
        val origH = clip.sourceHeight.coerceAtLeast(1).toFloat()
        val (cropW, cropH) = transform.effectiveSize(clip.sourceWidth, clip.sourceHeight)
        val exportFitScale = minOf(safeExpW / origW, safeExpH / origH)
        val projFitScale = minOf(safeProjW / origW, safeProjH / origH).coerceAtLeast(0.0001f)

        val targetW = cropW * exportFitScale * transform.scale
        val targetH = cropH * exportFitScale * transform.scale
        val ratio = exportFitScale / projFitScale

        return ClipExportLayout(
            centerOffsetPxX = offsetPxX,
            centerOffsetPxY = offsetPxY,
            targetPixelWidth = targetW,
            targetPixelHeight = targetH,
            rotationDeg = transform.rotationDeg,
            opacity = transform.opacity,
            resolutionScaleRatio = ratio
        )
    }
}
