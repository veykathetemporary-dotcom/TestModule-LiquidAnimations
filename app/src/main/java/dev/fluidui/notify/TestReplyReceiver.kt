package dev.fluidui.notify

import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class TestReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reply = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(KEY)
            ?.toString()
            ?.takeIf { it.isNotBlank() }
        Toast.makeText(
            context,
            if (reply == null) "No reply text received." else "Reply received: $reply",
            Toast.LENGTH_LONG,
        ).show()
    }

    companion object {
        const val KEY = "fluid_test_reply"
    }
}
