/* Experimental EPD controller for the Meebook S6 (haoqing/s6, Rockchip RK3326).
 *
 * This second pilot enables all refresh modes after the first on-device test
 * confirmed that View.requestEpdMode(EPD_FULL) works on the S6. It probes the
 * legacy Rockchip EPD API once and becomes a no-op if the framework does not
 * expose it. It is intentionally independent of RK3026EPDController so it
 * cannot change refresh handling on other devices.
 *
 * KOReader passes epdMode == null for the six-argument einkUpdate() path, so
 * setEpdMode() resolves the mode name from the numeric waveform instead of
 * dereferencing epdMode with !!. All optional reflection results are checked
 * and every refresh failure is logged rather than escaping to Lua/JNI.
 */

package org.koreader.launcher.device.epd

import android.util.Log
import android.view.View
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.Locale
import org.koreader.launcher.device.EPDInterface

class MeebookS6EPDController : EPDInterface {
    private data class LegacyApi(
        val enumClass: Class<Enum<*>>,
        val method: Method,
    )

    private val legacyApi: LegacyApi? = resolveLegacyApi()

    init {
        if (legacyApi != null) {
            Log.i(TAG, "Meebook S6: legacy View.requestEpdMode(EINK_MODE, boolean) available")
        } else {
            Log.w(TAG, "Meebook S6: legacy Rockchip EPD API unavailable; refresh requests will be ignored")
        }
    }

    override fun getPlatform(): String = if (legacyApi != null) "rockchip" else "none"

    override fun getMode(): String = if (legacyApi != null) "all" else "none"

    override fun getWaveformFull(): Int = EINK_MODE_FULL

    override fun getWaveformPartial(): Int = EINK_MODE_PARTIAL

    override fun getWaveformFullUi(): Int = EINK_MODE_FULL_UI

    override fun getWaveformPartialUi(): Int = EINK_MODE_PARTIAL_UI

    override fun getWaveformFast(): Int = EINK_MODE_FAST

    override fun getWaveformDelay(): Int = EINK_WAVEFORM_DELAY

    override fun getWaveformDelayUi(): Int = EINK_WAVEFORM_DELAY

    override fun getWaveformDelayFast(): Int = EINK_WAVEFORM_DELAY

    override fun needsView(): Boolean = false

    override fun setEpdMode(targetView: View,
                            mode: Int, delay: Long,
                            x: Int, y: Int, width: Int, height: Int, epdMode: String?)
    {
        val requested = epdMode?.trim()?.uppercase(Locale.US)
        val modeName = if (requested != null && requested in EPD_MODES) {
            requested
        } else {
            modeNameForWaveform(mode)
        }
        val api = legacyApi
        if (api == null) {
            Log.w(TAG, String.format(Locale.US,
                "Meebook S6: dropping refresh epdMode=%s mode=%d (%s): legacy API unavailable",
                epdMode, mode, modeName))
            return
        }

        Log.v(TAG, String.format(Locale.US,
            "Meebook S6: requesting %s (mode=%d, epdMode=%s)", modeName, mode, epdMode))
        try {
            val constant = api.enumClass.enumConstants
                ?.firstOrNull { it.name == modeName }
            if (constant == null) {
                Log.e(TAG, "Meebook S6: EINK_MODE.$modeName is missing; refresh dropped")
                return
            }
            api.method.invoke(targetView, constant, true)
            Log.v(TAG, "Meebook S6: requestEpdMode($modeName) returned")
        } catch (e: InvocationTargetException) {
            Log.e(TAG, "Meebook S6: requestEpdMode($modeName) threw", e.cause ?: e)
        } catch (e: Exception) {
            Log.e(TAG, "Meebook S6: requestEpdMode($modeName) failed", e)
        } catch (e: LinkageError) {
            Log.e(TAG, "Meebook S6: requestEpdMode($modeName) failed", e)
        }
    }

    override fun resume() {}
    override fun pause() {}

    private fun modeNameForWaveform(mode: Int): String {
        return when (mode) {
            EINK_MODE_PARTIAL -> "EPD_PART"
            EINK_MODE_FAST -> "EPD_A2"
            EINK_MODE_FULL_UI -> "EPD_AUTO"
            else -> "EPD_FULL"
        }
    }

    companion object {
        private const val TAG = "EPD"

        private const val EINK_MODE_FULL = 1
        private const val EINK_MODE_PARTIAL = 2
        private const val EINK_MODE_FAST = 3
        private const val EINK_MODE_FULL_UI = 4
        private const val EINK_MODE_PARTIAL_UI = 4
        private const val EINK_WAVEFORM_DELAY = 0

        private val EPD_MODES = setOf(
            "EPD_FULL", "EPD_PART", "EPD_A2", "EPD_AUTO",
            "EPD_FULL_GL16", "EPD_PART_GL16",
        )

        @Suppress("UNCHECKED_CAST")
        private fun resolveLegacyApi(): LegacyApi? {
            return try {
                val enumClass = Class.forName("android.view.View\$EINK_MODE") as Class<Enum<*>>
                val method = View::class.java.getMethod(
                    "requestEpdMode", enumClass, Boolean::class.javaPrimitiveType)
                val constants = enumClass.enumConstants
                    ?.joinToString { it.name } ?: "none"
                Log.i(TAG, "Meebook S6: resolved View\$EINK_MODE [$constants]")
                LegacyApi(enumClass, method)
            } catch (e: Exception) {
                Log.w(TAG, "Meebook S6: cannot resolve legacy Rockchip EPD API", e)
                null
            } catch (e: LinkageError) {
                Log.w(TAG, "Meebook S6: cannot resolve legacy Rockchip EPD API", e)
                null
            }
        }
    }
}
