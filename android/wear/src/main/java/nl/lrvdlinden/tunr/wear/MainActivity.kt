package nl.lrvdlinden.tunr.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import nl.lrvdlinden.tunr.wear.ui.TunrWearApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchPlayer.connect(this)
        setContent { TunrWearApp() }
    }

    override fun onResume() {
        super.onResume()
        WearStats.pingIfDue(this)
        PhoneLink.refresh()
    }
}
