package fr.meteomeru.app.ui.screens

import androidx.compose.runtime.Immutable
import fr.meteomeru.app.util.DashboardModulesConfig

/**
 * Pure, deterministic index calculator for WeatherScreen's LazyColumn sections and QuickJumpAnchorBar
 * ScrollSpy. Extracted so portrait/wide, day/night, and customizable dashboard module combinations
 * stay 100% mathematically aligned and unit-testable.
 */
@Immutable
data class DashboardSectionLayout(
    val baseOffset: Int,
    val graphsIndex: Int,
    val mobilityIndex: Int,
    val section3Index: Int,
    val section4Index: Int?,
    val maxSectionIndex: Int,
    val totalItemCount: Int
) {
    fun resolveSectionForItem(firstVisibleItemIndex: Int): Int {
        return when {
            firstVisibleItemIndex < graphsIndex -> 0
            firstVisibleItemIndex < mobilityIndex -> 1
            firstVisibleItemIndex < section3Index -> 2
            section4Index == null -> 3
            firstVisibleItemIndex < section4Index -> 3
            else -> 4
        }.coerceIn(0, maxSectionIndex)
    }

    fun targetItemForSection(sectionIndex: Int): Int {
        return when (sectionIndex.coerceIn(0, maxSectionIndex)) {
            0 -> 0
            1 -> graphsIndex
            2 -> mobilityIndex
            3 -> section3Index
            else -> section4Index ?: section3Index
        }
    }

    /**
     * Pure continuous section coordinate in `[0f, maxSectionIndex]` for seamless scroll-linked
     * Liquid Glass merging directly between adjacent section pills.
     */
    fun resolveContinuousSection(
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        firstItemSizePx: Int,
        canScrollForward: Boolean,
        canScrollBackward: Boolean
    ): Float {
        if (!canScrollForward && canScrollBackward) {
            return maxSectionIndex.toFloat()
        }
        val safeItemSize = firstItemSizePx.coerceAtLeast(1)
        val itemFrac = (firstVisibleItemScrollOffset.toFloat() / safeItemSize).coerceIn(0f, 1f)
        val itemPos = firstVisibleItemIndex + itemFrac
        val s = resolveSectionForItem(firstVisibleItemIndex)
        if (s >= maxSectionIndex) return maxSectionIndex.toFloat()
        val startItem = targetItemForSection(s)
        val nextStartItem = targetItemForSection(s + 1)
        val span = (nextStartItem - startItem).coerceAtLeast(1)
        val progress = ((itemPos - startItem) / span).coerceIn(0f, 1f)
        // Smooth transition ramp as user approaches the next section
        val t = ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f)
        val eased = t * t * (3f - 2f * t)
        return (s + eased).coerceIn(0f, maxSectionIndex.toFloat())
    }

    companion object {
        fun compute(
            hasGpsBanner: Boolean,
            showOfflineCacheBanner: Boolean,
            isWideLayout: Boolean,
            isNightLayout: Boolean,
            hasRainNextHour: Boolean,
            hasClimateArchive: Boolean,
            modules: DashboardModulesConfig
        ): DashboardSectionLayout {
            // CityTabBar is pinned once above HorizontalPager; optional GPS banner & offline cache banner lead LazyColumn
            val baseOffset = (if (hasGpsBanner) 1 else 0) + (if (showOfflineCacheBanner) 1 else 0)

            // Section 0 (Synthèse): Hero/Briefing + optional RainNextHour + Alerts + ModelSelector + Hourly
            val section0Count = (if (isWideLayout) 4 else 5) + (if (hasRainNextHour) 1 else 0)
            val graphsIndex = baseOffset + section0Count

            // Section 1 (Graphiques): Curves + optional Radar + Daily + optional ERA5 Archive
            val section1Count = 2 +
                (if (modules.showRadar) 1 else 0) +
                (if (modules.showClimateArchive && hasClimateArchive) 1 else 0)
            val mobilityIndex = graphsIndex + section1Count

            // Section 2 (Mobilité & Activités): Wind + Precip/Hum + Dew/Vis + optional Planner + optional Inversion + optional Home/Forest
            val homeForestCount = if (modules.showHomeAndForest) {
                if (isWideLayout) 1 else 2
            } else 0
            val mobilityCount = 3 +
                (if (modules.showActivityPlanner) 1 else 0) +
                (if (modules.showThermalInversion) 1 else 0) +
                homeForestCount

            val astroCount = if (modules.showAstroSpace) {
                if (isWideLayout) 1 else 2
            } else 0
            val airCount = (if (isWideLayout) 1 else 2) +
                (if (modules.showPollen) 1 else 0)

            val section3Index = mobilityIndex + mobilityCount
            val (section4Index, maxSectionIndex) = if (!modules.showAstroSpace) {
                null to 3
            } else if (isNightLayout) {
                (section3Index + astroCount) to 4
            } else {
                (section3Index + airCount) to 4
            }

            // Total items including trailing FooterInfoCard
            val totalItemCount = section3Index + astroCount + airCount + 1

            return DashboardSectionLayout(
                baseOffset = baseOffset,
                graphsIndex = graphsIndex,
                mobilityIndex = mobilityIndex,
                section3Index = section3Index,
                section4Index = section4Index,
                maxSectionIndex = maxSectionIndex,
                totalItemCount = totalItemCount
            )
        }
    }
}
