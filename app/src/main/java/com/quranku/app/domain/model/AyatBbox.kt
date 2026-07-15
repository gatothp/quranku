package com.quranku.app.domain.model

/**
 * One bounding-box record from bbox.json.
 * All coordinates are in original PNG pixel space (1200 × 1754 px).
 *
 * @param id     Unique id within the page.
 * @param x      Left edge of the bounding box in original-image pixels.
 * @param y      Top edge of the bounding box in original-image pixels.
 * @param width  Width of the bounding box in original-image pixels.
 * @param height Height of the bounding box in original-image pixels.
 * @param surat  Surat number (1–114).
 * @param ayat   Ayat number within the surat (≥ 1).
 *
 * Requirements: 2.1
 */
data class AyatBbox(
    val id: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val surat: Int,
    val ayat: Int
)

// AyatRef is defined in QuranIndex.kt — no duplicate needed here.
