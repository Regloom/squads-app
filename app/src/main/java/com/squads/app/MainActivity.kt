package com.squads.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.squads.app.data.calendar.CalendarSyncScheduler
import com.squads.app.data.mail.MailNotifier
import com.squads.app.data.mail.MailSyncScheduler
import com.squads.app.ui.SquadsApp
import com.squads.app.ui.theme.SquadsTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var calendarSync: CalendarSyncScheduler

    @Inject lateinit var mailSync: MailSyncScheduler

    private val pendingMailId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        extractPendingMailId(intent)

        setContent {
            val openMailId by pendingMailId.collectAsState()
            SquadsTheme {
                SquadsApp(
                    pendingMailId = openMailId,
                    onPendingMailConsumed = { pendingMailId.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPendingMailId(intent)
    }

    override fun onStart() {
        super.onStart()
        calendarSync.onAppStart()
        mailSync.onAppStart()
    }

    private fun extractPendingMailId(intent: Intent?) {
        val mailId = intent?.getStringExtra(MailNotifier.EXTRA_OPEN_MAIL_ID)
        if (!mailId.isNullOrBlank()) {
            pendingMailId.value = mailId
        }
    }
}
