package it.mereu.tempofamiglia

import android.Manifest
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.engine.MonitorController
import it.mereu.tempofamiglia.engine.MonitorForegroundService
import it.mereu.tempofamiglia.ui.TempoFamigliaApp
import it.mereu.tempofamiglia.ui.theme.TempoFamigliaTheme
import it.mereu.tempofamiglia.widget.TempoWidgetProvider

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* stato aggiornato al prossimo tick */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.decorView.isForceDarkAllowed = false
        }

        val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bgColor = if (isDark) AndroidColor.parseColor("#FF080A0E") else AndroidColor.parseColor("#FFE6ECF4")
        val textColor = if (isDark) AndroidColor.parseColor("#FFECEEF5") else AndroidColor.parseColor("#FF16191D")
        val accentColor = if (isDark) AndroidColor.parseColor("#FFA8C7FA") else AndroidColor.parseColor("#FF1A73E8")

        // Rete di sicurezza: salva eventuali crash non catturati e li mostra al prossimo avvio
        val crashPrefs = getSharedPreferences("tempo_famiglia_crash", MODE_PRIVATE)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                crashPrefs.edit().putString(
                    "ultimo",
                    error.javaClass.name + "\n" + (error.message ?: "") + "\n\n" +
                        error.stackTrace.take(12).joinToString("\n") { it.toString() }
                ).commit()
            }
            previousHandler?.uncaughtException(thread, error)
        }

        val lastCrash = crashPrefs.getString("ultimo", null)
        if (lastCrash != null) {
            crashPrefs.edit().remove("ultimo").apply()
            val errorView = TextView(this).apply {
                text = getString(R.string.crash_screen_message, lastCrash)
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(48, 48, 48, 48)
                setTextColor(textColor)
                setBackgroundColor(bgColor)
                setOnClickListener { recreate() }
            }
            setContentView(errorView)
            return
        }

        // Prima schermata nativa leggera: zero Compose/storage prima del primo frame
        val splash = TextView(this).apply {
            text = getString(R.string.splash_loading)
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(accentColor)
            setBackgroundColor(bgColor)
        }
        setContentView(splash)

        Handler(Looper.getMainLooper()).postDelayed({
            try {
                startApp()
            } catch (t: Throwable) {
                val detail = t.javaClass.name + "\n" + (t.message ?: "") +
                    "\n\n" + t.stackTrace.take(10).joinToString("\n") { it.toString() }
                splash.text = getString(R.string.startup_error_message, detail)
                splash.textSize = 13f
                splash.setTextColor(textColor)
                splash.setPadding(48, 48, 48, 48)
                setContentView(splash)
            }
        }, 200)
    }

    override fun onResume() {
        super.onResume()
        val appCtx = applicationContext
        val repo = runCatching { AppRepository.get(appCtx) }.getOrNull() ?: return
        repo.store.refreshDayKey()
        if (repo.state.value.isFirstRunCompleted) {
            Thread {
                runCatching {
                    MonitorController.flushPendingIfInitialized()
                    TempoWidgetProvider.refreshAll(appCtx)
                }
            }.start()
        }
    }

    private fun startApp() {
        val repo = AppRepository.get(applicationContext)

        // Avvio protetto del foreground service SOLO in modalità dispositivo del figlio dopo onboarding
        val snap = repo.state.value
        if (DeviceRolePolicy.shouldRunMonitoringService(snap.deviceRole, snap.isFirstRunCompleted)) {
            runCatching {
                MonitorForegroundService.startSafely(applicationContext)
            }
        } else {
            MonitorForegroundService.cancelWatchdog(applicationContext)
        }

        setContent {
            TempoFamigliaTheme {
                TempoFamigliaApp(
                    repo = repo,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }
                )
            }
        }
    }
}
