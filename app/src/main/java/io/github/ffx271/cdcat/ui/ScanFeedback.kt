package io.github.ffx271.cdcat.ui

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Sound and vibration when a barcode is read. The beep uses the *media* volume: the notification
 * channel is often silenced (Do Not Disturb, quiet profiles), which made the old beep easy to miss.
 */
class ScanFeedback(private val view: View) {

    private val tones: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 80)
    } catch (e: RuntimeException) {
        null // Audio unavailable on this device; vibration still works.
    }
    private val handler = Handler(Looper.getMainLooper())

    /** Played the moment a barcode is read, before anything else happens. */
    fun barcodeRead(beep: Boolean) {
        if (beep) tones?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
        )
    }

    /** A lower double tone after the beep when the CD was already scanned. */
    fun duplicate(beep: Boolean) {
        if (beep) handler.postDelayed({ tones?.startTone(ToneGenerator.TONE_PROP_NACK, 180) }, 200)
        if (Build.VERSION.SDK_INT >= 30) view.performHapticFeedback(HapticFeedbackConstants.REJECT)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        tones?.release()
    }
}
