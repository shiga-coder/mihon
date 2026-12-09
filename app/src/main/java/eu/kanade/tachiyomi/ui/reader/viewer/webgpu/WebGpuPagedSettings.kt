package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences

/**
 * Settings only the paged WebGPU viewers use.
 */
data class WebGpuPagedSettings(
    val page: Page,
    val spread: Spread,
    val zoomLoupe: Boolean,
    val common: WebGpuSettings,
) {

    /**
     * What is drawn over the seam of a dual page spread, which never remakes the pages.
     */
    data class Spread(
        val divider: Boolean,
        val shadow: Boolean,
    )

    /**
     * What the pages are made with, so a change remakes them.
     */
    data class Page(
        val dualPageView: ReaderPreferences.DualPageView,
        val dualPageShift: Boolean,
        val transitionAnimation: ReaderPreferences.TransitionAnimation,
        val transitionAnimationDual: ReaderPreferences.TransitionAnimation,
        val cutoutMode: ReaderPreferences.CutoutMode,
        val cutoutModeDual: ReaderPreferences.CutoutMode,
        val cropInsteadOfZoom: Boolean,
    )
}
