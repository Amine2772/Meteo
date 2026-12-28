package fr.meteomeru.app.util

import android.content.Intent
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * In-process deep-link navigation bus bridging launcher shortcuts, Quick Settings Tile,
 * and WorkManager alert notifications into the running singleTop Compose screen.
 */
object AppNavigationBus {

    const val EXTRA_OPEN_CITY_ID = "extra_open_city_id"
    const val EXTRA_OPEN_SECTION = "extra_open_section"

    const val SECTION_SYNTHESE = "synthese"
    const val SECTION_RADAR = "radar"
    const val SECTION_ASTRO = "astro"

    private val ALLOWED_SECTIONS = setOf(SECTION_SYNTHESE, SECTION_RADAR, SECTION_ASTRO)
    private val SAFE_CITY_ID_REGEX = Regex("^[A-Za-z0-9_.-]{1,64}$")

    private val seqGenerator = AtomicLong(0L)

    @Immutable
    data class AppNavigationRequest(
        val cityId: String? = null,
        val sectionKey: String? = null,
        val seq: Long = seqGenerator.incrementAndGet()
    )

    private val _pendingRequest = MutableStateFlow<AppNavigationRequest?>(null)
    val pendingRequest: StateFlow<AppNavigationRequest?> = _pendingRequest.asStateFlow()

    fun dispatchFromIntent(intent: Intent?) {
        if (intent == null) return
        val rawCityId = runCatching { intent.getStringExtra(EXTRA_OPEN_CITY_ID) }.getOrNull()
        val rawSectionKey = runCatching { intent.getStringExtra(EXTRA_OPEN_SECTION) }.getOrNull()
        val cityId = rawCityId?.trim()?.takeIf { SAFE_CITY_ID_REGEX.matches(it) }
        val sectionKey = rawSectionKey?.trim()?.takeIf { it in ALLOWED_SECTIONS }
        if (cityId == null && sectionKey == null) return
        dispatch(cityId = cityId, sectionKey = sectionKey)
    }

    internal fun dispatch(cityId: String? = null, sectionKey: String? = null) {
        if (cityId == null && sectionKey == null) return
        _pendingRequest.value = AppNavigationRequest(
            cityId = cityId,
            sectionKey = sectionKey,
            seq = seqGenerator.incrementAndGet()
        )
    }

    fun consume(seq: Long) {
        val cur = _pendingRequest.value ?: return
        if (cur.seq == seq) {
            _pendingRequest.compareAndSet(cur, null)
        }
    }
}
