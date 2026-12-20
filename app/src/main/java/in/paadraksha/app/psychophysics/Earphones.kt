package `in`.paadraksha.app.psychophysics

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * The masking noise must reach the patient's ears and nothing else. Played through the phone's
 * speaker it would not mask the motor for the patient, would be heard by everyone in the room, and
 * would shake the phone that is measuring its own vibration. So the nerve test needs earphones.
 */
object Earphones {
    /**
     * Output types that count as earphones. A Bluetooth audio device may be a speaker rather than
     * earphones; Android cannot tell the two apart, so the worker's own check is still needed.
     */
    fun isEarphoneType(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_HEARING_AID,
        -> true
        else -> false
    }

    fun connected(types: Iterable<Int>): Boolean = types.any { isEarphoneType(it) }

    fun connected(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching { connected(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }) }.getOrDefault(false)
    }
}
