package it.mereu.tempofamiglia

import android.Manifest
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
import it.mereu.tempofamiglia.engine.MonitorForegroundService
import it.mereu.tempofamiglia.ui.TempoFamigliaApp
import it.mereu.tempofamiglia.ui.theme.TempoFamigliaTheme

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* stato aggiornato al prossimo tick */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
                text = "Tempo Famiglia ha riscontrato un errore:\n\n$lastCrash\n\nTocca per riprovare."
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(48, 48, 48, 48)
                setTextColor(AndroidColor.rgb(0x20, 0x21, 0x24))
                setBackgroundColor(AndroidColor.WHITE)
                setOnClickListener { recreate() }
            }
            setContentView(errorView)
            return
        }

        // Prima schermata nativa leggera: zero Compose/storage prima del primo frame
        val splash = TextView(this).apply {
            text = "Tempo Famiglia…"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(AndroidColor.rgb(0x1A, 0x73, 0xE8))
            setBackgroundColor(AndroidColor.WHITE)
        }
        setContentView(splash)

        Handler(Looper.getMainLooper()).postDelayed({
            try {
                startApp()
            } catch (t: Throwable) {
                splash.text = "Tempo Famiglia non è riuscito ad avviarsi.\n\n" +
                    t.javaClass.name + "\n" + (t.message ?: "") +
                    "\n\n" + t.stackTrace.take(10).joinToString("\n") { it.toString() }
                splash.textSize = 13f
                splash.setTextColor(AndroidColor.rgb(0x20, 0x21, 0x24))
                splash.setPadding(48, 48, 48, 48)
                setContentView(splash)
            }
        }, 200)
    }

    private fun startApp() {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )

        val repo = AppRepository.get(applicationContext)

        // Avvio protetto del foreground service (nessun crash se l'utente non ha ancora dato permessi)
        runCatching {
            MonitorForegroundService.startSafely(applicationContext)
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
