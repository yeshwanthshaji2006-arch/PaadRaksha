package `in`.paadraksha.app.psychophysics

import android.media.AudioDeviceInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A6: the nerve test may start only when an earphone-type output is connected. */
class EarphonesTest {
    @Test fun phoneSpeakerAndEarpieceAreNotEarphones() {
        assertFalse(Earphones.connected(emptyList()))
        assertFalse(Earphones.connected(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_TELEPHONY)))
        assertFalse(Earphones.isEarphoneType(AudioDeviceInfo.TYPE_HDMI))
    }

    @Test fun wiredUsbAndBluetoothEarphonesCount() {
        for (t in listOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
        )) assertTrue("type $t", Earphones.connected(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, t)))
    }
}
