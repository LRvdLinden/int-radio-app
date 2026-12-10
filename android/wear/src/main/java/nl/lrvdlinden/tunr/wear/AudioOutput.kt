package nl.lrvdlinden.tunr.wear

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.Settings

/**
 * Wear OS speelt media alleen via Bluetooth-audio. Geen koptelefoon/speaker verbonden → de gebruiker naar de
 * Bluetooth-instellingen sturen om er een te koppelen (zoals de Wear OS-richtlijnen voorschrijven).
 */
object AudioOutput {
    fun hasSuitableOutput(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val ok = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        )
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in ok }
    }

    /** Bluetooth-instellingen van Wear OS: alleen verbinden, sluit vanzelf na verbinden */
    fun openBluetoothSettings(context: Context) {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("EXTRA_CONNECTION_ONLY", true)
            .putExtra("EXTRA_CLOSE_ON_CONNECT", true)
            .putExtra("android.bluetooth.devicepicker.extra.FILTER_TYPE", 1)
        runCatching { context.startActivity(intent) }
    }
}
