# Tempo Famiglia (v1.6)

Controllo genitori con **categorie sincronizzate tra più dispositivi Android**, pensato per affiancare Google Family Link **solo nel profilo secondario della bambina** (tablet e telefoni dei genitori).

> [!IMPORTANT]
> **Stato di verifica dell'APK:** l'APK debug in [`dist/tempo-famiglia-v1.6-debug.apk`](dist/tempo-famiglia-v1.6-debug.apk) (`versionCode 7`, `versionName 1.6`) è **compilato, firmato e ispezionato staticamente**, ma **l'installazione reale (conferma Google Play Protect), l'invio SMTP reale, il deploy Coolify e l'esecuzione a runtime su dispositivo reale/emulatore restano NON verificati**.

## Novità v1.6: recupero PIN via email, widget home e statistiche approfondite

- **Cambio PIN e "PIN dimenticato?" via email:**
  - Cambio PIN dietro PIN attuale (in *Controlli*, con lockout invariato).
  - Recupero PIN dimenticato tramite codice temporaneo a 6 cifre inviato all'email dell'account famiglia (`POST /api/auth/pin-reset/request-code` e `verify-code`, scopo `pin-reset` **strettamente separato** da `login`: un codice login non vale per reset PIN e viceversa). Il reset non crea nuovi dispositivi né modifica i token esistenti.
  - In modalità locale senza account non esiste alcun bypass del PIN: l'app spiega chiaramente che il recupero via email richiede un account collegato.
- **Vista libera per la bambina (nessuna password all'apertura):** l'app **non** è bloccata da password in apertura, così la bambina può vedere liberamente i propri tempi rimanenti e regolarsi; tutte le modifiche restano dietro PIN genitore.
- **Widget schermata iniziale (`TempoWidgetProvider`):**
  - Mostra nome bambino, stato (`Sincronizzato` / `Locale` / `Offline · ultimi dati noti`), eventuali limiti globale/dispositivo, fino a 4 categorie attive con tempo rimanente/usato e barra di progresso (ordinate per priorità: bloccate → meno tempo rimasto), eventuale conteggio `+N altre categorie` e ora ultimo aggiornamento.
  - **Come aggiungerlo alla home:** tieni premuto su un punto libero della schermata iniziale → *Widget* → cerca **Tempo Famiglia** → trascina il widget sulla home (ridimensionabile). Toccarlo apre direttamente la schermata **Oggi**.
  - **Frequenza reale di aggiornamento:** aggiornamento periodico Android (`updatePeriodMillis = 30 min`, minimo consentito dal sistema) **più** aggiornamento immediato dal servizio a ogni flush/conteggio rilevante (~15s mentre un'app gestita è aperta), cambio configurazione, sincronizzazione, blocco e sblocco — senza sveglie aggressive aggiuntive.
- **Statistiche approfondite (retention 90 giorni) e schermata Oggi tutta toccabile:**
  - Aggregati giornalieri per `giorno × dispositivo × package × categoria` (mantiene la **categoria effettiva registrata al momento dell'uso**; ripiega sulla categoria corrente per eventuali dati legacy), con potatura automatica oltre **90 giorni** sia lato server sia lato locale (`stats_agg.json`).
  - Endpoint server `GET /api/stats?days=7|30|90`; in modalità locale/offline l'app usa gli aggregati locali e lo dichiara esplicitamente in UI.
  - **Tutto toccabile in sola lettura:** card categoria → dettaglio categoria (`7g`/`30g`, grafico barre, app della categoria, ripartizione per dispositivo); card dispositivo → dettaglio dispositivo; sezione *Statistiche e storico* (`7g`/`30g` + lista giorni *Oggi*, *Ieri*, date) → dettaglio giorno; riga app → storico giornaliero e ripartizione per dispositivo dell'app.

## Accesso email senza password e server preconfigurato (introdotti in v1.5)

- **Connessione automatica al server:** l'URL predefinito è centralizzato in una sola riga in [`ServerDefaults.kt`](android/app/src/main/java/it/mereu/tempofamiglia/data/ServerDefaults.kt) (`https://tempo.ordermaster.it`, da confermare con Sebastiano prima del deploy). L'onboarding non chiede più alcun link/URL.
- **Accesso email + codice OTP a 6 cifre (niente password):**
  - `POST /api/auth/request-code` e `POST /api/auth/verify-code` con codici salvati solo come **hash PBKDF2 salato** (scadenza 10 min, uso singolo, max 5 tentativi, rate limit per email e per trailing IP `X-Forwarded-For`, risposta generica anti-enumerazione).
  - La **stessa email** su più dispositivi collega automaticamente la **stessa famiglia**, sincronizzando categorie, limiti, utilizzi e stato permessi. Email diverse creano famiglie isolate.
  - `POST /api/families` (creazione anonima) è **chiuso permanentemente** (`403`, anche se `ALLOW_NEW_FAMILIES=1`).
  - Schermata **Dispositivi**: mostra email account, pulsante **Esci da questo dispositivo** (revoca locale + server se raggiungibile), ri-accesso email+codice e sezione **Impostazioni avanzate (emergenza)** dietro PIN per modificare manualmente l'URL server solo se necessario.
  - Modalità locale (**"Usa senza account su questo dispositivo"**) sempre disponibile come scelta secondaria.
- **Pronto per GitHub + Coolify:** vedi [`DEPLOY.md`](DEPLOY.md) e `.gitignore` aggiornato (niente APK, segreti `.env`, dati server o log committati).

## Limite giornaliero totale + limite per singolo dispositivo (introdotti in v1.4)

In **Controlli** (dietro PIN genitore) e **Oggi** i limiti sono ora separati e chiari:
- **Limite giornaliero totale** (`globalDailyLimitMinutes`): esplicitamente indicato come **"Somma dell'uso su tutti i dispositivi"** (tablet + telefono mamma + telefono papà).
- **Limite per dispositivo**:
  - `deviceDailyLimitMinutes`: limite predefinito uguale per ogni singolo dispositivo (di default `null` = illimitato), con **varianti per giorno della settimana** (`devicePerDayLimits`, Lun..Dom);
  - `deviceLimitOverrides`: personalizzazione per singolo dispositivo con 3 modalità distinte: **Predefinito** (chiave assente), **Illimitato** (valore `null` esplicito anche se c'è un predefinito) oppure **minuti personalizzati**;
  - quando *questo* dispositivo raggiunge il proprio limite, si bloccano solo le app su **questo** dispositivo (overlay **"Limite di questo dispositivo raggiunto"** con tempo extra protetto da PIN), senza bloccare gli altri dispositivi;
  - funziona anche in **modalità locale** (senza server) per il dispositivo corrente;
  - retrocompatibile con configurazioni vecchie prive dei nuovi campi.

## Categoria predefinita per le app nuove (introdotta in v1.3, mantenuta in v1.4)

In **Controlli → Categoria predefinita** (dietro PIN genitore) è ora possibile scegliere una categoria per tutte le app nuove o senza assegnazione esplicita (di default **Nessuna**, così il comportamento resta invariato finché non la imposti):
- ordine di risoluzione effettiva:
  1. **Assegnazione esplicita a una categoria** (es. `Fortnite → Giochi`);
  2. **Esenzione esplicita "Nessuna (sempre libera)"** (`exemptPackages`: mai limitata dalla predefinita);
  3. **Categoria predefinita** (`defaultCategoryId`, se impostata, esistente e attiva);
  4. **Nessuna**.
- Una nuova app installata rientra automaticamente nella categoria predefinita **dal primo utilizzo**, senza doverla registrare nella lista App.
- Se la categoria predefinita viene **eliminata**, l'impostazione torna a **Nessuna**; se viene **disattiva**, le app che la seguono non vengono limitate da essa e l'UI lo mostra chiaramente.
- Le tastiere di sistema (`com.google.android.inputmethod.*`, `com.samsung.android.honeyboard.*`), le app di sistema/emergenza e Family Link sono sempre esenti.
- **Compatibilità:** configurazioni vecchie prive di `defaultCategoryId` / `exemptPackages` vengono lette senza errori come `null` / lista vuota.

## Compatibilità Google Play Protect (introdotta in v1.2, mantenuta in v1.3)

Sulla v1.1 **Google Play Protect** ha bloccato l'installazione sul telefono di Sebastiano (protezione antifrode per APK fuori dal Play Store che dichiarano permessi sensibili, in particolare `AccessibilityService` e secondariamente `Device Admin`).

Nella **v1.2** sono stati quindi rimossi:
- **`TempoAccessibilityService`** (e relativa configurazione XML/manifest);
- **`TempoDeviceAdminReceiver`** (e relativa configurazione XML/manifest).

Il rilevamento dell'app in primo piano avviene ora **solo tramite `UsageStatsManager`** con polling ogni **~2 secondi** (allineato al tick del servizio), gestendo correttamente gli eventi `ACTIVITY_RESUMED` / `ACTIVITY_PAUSED` / `ACTIVITY_STOPPED`.

### Compromessi reali della v1.2
- **Ritardo di rilevamento/blocco:** circa **2–3 secondi** dall'apertura di un'app bloccata (invece che istantaneo come con `AccessibilityService`).
- **Anti-disinstallazione:** senza *Amministratore Dispositivo* un utente che accede alle Impostazioni di sistema del profilo secondario può disinstallare l'app. La mitigazione resta affidata a **Google Family Link** (controllo su app/profilo), al **PIN genitore** in app e al rilevamento dei permessi mancanti/dispositivi silenziosi via heartbeat sul server.

---

## Cosa fa Tempo Famiglia

Google Family Link offre limiti giornalieri **per dispositivo** e limiti per singola app condivisi, ma **non** offre categorie/gruppi di app con contatore unico tra più dispositivi.

**Tempo Famiglia** aggiunge quel livello:
- seed iniziale completamente modificabile/cancellabile: **Giochi** (`Fortnite`, `Minecraft`, `Roblox`) = 60 min totali sommati tra tablet + telefono mamma + telefono papà; **Film** (`Netflix`, `Prime Video`) = 180 min totali;
- raggiunta la soglia di categoria, si bloccano **tutte** le app della categoria su **tutti** i dispositivi sincronizzati;
- tutto è modificabile dietro **PIN genitore** (hash salato PBKDF2 + blocco anti brute-force): categorie, colori, icone, limiti giornalieri e per giorno della settimana, limite globale, orario di riposo, limiti per singola app, tempo extra e azzeramento giornaliero.

---

## Sicurezza e privacy

- **Solo HTTPS in produzione:** `usesCleartextTraffic="false"` e `network_security_config.xml` che consente HTTP in chiaro **solo** verso `localhost`/`127.0.0.1` per test locali. `SyncClient` rifiuta URL `http://` verso host non-loopback.
- **Token dispositivo cifrato:** salvato con **Android Keystore** (`AES/GCM/NoPadding`, chiave non esportabile); lato server viene salvato **solo l'hash SHA-256**.
- **Anti brute-force sul PIN genitore:** dopo 5 errori consecutivi scatta un blocco temporaneo di 30s, che raddoppia fino a max 15 minuti (persistito, mostrato in app e nell'overlay).
- **Permessi minimi:** niente `AccessibilityService`, niente `Device Admin`, niente `QUERY_ALL_PACKAGES` (usa `<queries>` `ACTION_MAIN` + `CATEGORY_LAUNCHER`).
- **Privacy:** raccoglie ed invia solo `packageName`, categoria, secondi/minuti di utilizzo, ID dispositivo pseudonimo e stato booleano dei 4 permessi essenziali. Zero contenuti dello schermo, zero posizione, zero dati del profilo primario.
- **Esenzioni orario di riposo:** durante il downtime vengono bloccate tutte le app **tranne** sistema/emergenze/Impostazioni, Google Family Link (`com.google.android.apps.kids.*`) e le categorie esentate manualmente.

---

## Architettura

```text
parental-control-categorie/
├── android/                  # Kotlin + Jetpack Compose Material 3 (minSdk 29, targetSdk 35, v1.6 / code 7)
│   ├── app/src/main/java/it/mereu/tempofamiglia/
│   │   ├── domain/           # Logica pura JVM: modelli, LimitEngine, ConfigMutations, PinCrypto, PinLockoutPolicy, OverlayStateMachine, UrlPolicy, UsageAccumulator, ForegroundEventResolver
│   │   ├── data/             # JsonCodec, TokenCrypto (Keystore AES-GCM), LocalStore (atomico), SyncClient (HTTPS-only), AppRepository
│   │   ├── engine/           # MonitorForegroundService (specialUse + watchdog 15m), MonitorController (UsageStatsManager ~2s), BlockOverlayManager, BootAndWatchdogReceiver, PermissionHelper
│   │   ├── ui/               # Tema Family-Link-style, componenti Canvas, Onboarding, Oggi, Controlli, App, Dispositivi
│   │   └── MainActivity.kt   # Avvio leggero nativo + schermata errore leggibile
│   ├── app/src/main/res/xml/ # network_security_config.xml (niente accessibility/device_admin)
│   ├── app/src/test/         # Unit test JVM (LimitEngineTest.kt)
│   └── scripts/              # build-manual.sh e run-unit-tests.sh
├── server/                   # Server REST Node 24 (zero dipendenze esterne) + Dockerfile + test node --test
└── dist/
    └── tempo-famiglia-v1.6-debug.apk
```

---

## Installazione (SOLO nel profilo secondario della bambina)

> [!CAUTION]
> **Cosa NON fare nel profilo primario dei genitori:**
> - **NON** installare Tempo Famiglia nel profilo primario.
> - **NON** usare comandi ADB tipo "installa per tutti gli utenti" (`--user all`).
> - **NON** attivare Dati di utilizzo o Sovrapposizione per questa app nel profilo dei genitori.

1. **Passa al profilo secondario** della bambina.
2. Trasferisci `dist/tempo-famiglia-v1.6-debug.apk` in quel profilo e installalo.
3. Se **Google Family Link** chiede approvazione per origini sconosciute, autorizza temporaneamente dal telefono del genitore e richiudi l'opzione subito dopo l'installazione.
4. Apri **Tempo Famiglia**, imposta nome bambina, nome dispositivo, **PIN genitore** e scegli modalità locale / nuova famiglia / abbinamento con codice a 6 cifre.

---

## Checklist permessi guidata (4 permessi)

Dentro l'app (*Oggi → banner avviso* oppure *Controlli → Checklist permessi e protezione*), attiva i permessi **solo nel profilo secondario**:

| Permesso | A cosa serve | Obbligatorio |
| --- | --- | --- |
| **Dati di utilizzo** | Rileva l'app in primo piano (~2s) e conteggia i minuti per categoria | Sì |
| **Sovrapposizione schermo** | Mostra la schermata di blocco a tutto schermo | Sì |
| **Notifiche** | Notifica discreta del servizio attivo e avvisi "quasi finito" | Sì |
| **Batteria senza restrizioni** | Evita che Android o Samsung One UI chiudano il controllo in background | Sì |

Su **Samsung Galaxy Tab S8 / One UI**, verifica in *Impostazioni → App → Tempo Famiglia → Batteria → Senza restrizioni* e aggiungila alle app mai sospese in *Assistenza dispositivo*. Il servizio pianifica un watchdog `AlarmManager` ogni 15 minuti.

---

## Abbinamento dispositivi e deploy server (Coolify / Hetzner)

Per la procedura passo-passo di deploy su Coolify da repository GitHub (Dockerfile in `server/`, volume persistente `/data`, variabili SMTP runtime-only, HTTPS e verifiche post-deploy) consulta [`DEPLOY.md`](DEPLOY.md).

Una volta online il server, non serve generare codici di abbinamento: basta installare Tempo Famiglia nel profilo secondario di ciascun dispositivo e accedere con la **stessa email genitore** tramite codice OTP a 6 cifre.

Test locali server (Node 24):
```bash
cd server
npm test
```

---

## Limiti reali senza Device Owner / MDM

- **Disinstallazione / arresto forzato / revoca permessi:** senza *Device Admin* né *Device Owner* un utente che entra nelle Impostazioni del profilo può revocare i permessi, fermare l'app o disinstallarla. La mitigazione è data da Family Link, PIN in app e segnalazione dei permessi mancanti via heartbeat al server.
- **Ritardo blocco (~2–3s):** il polling `UsageStatsManager` ogni ~2s garantisce compatibilità con Play Protect, ma non è istantaneo come `AccessibilityService`.
- **Riavvio su Android 14/15:** se la ROM blocca l'avvio automatico del Foreground Service al boot (`ForegroundServiceStartNotAllowedException`), `BootAndWatchdogReceiver` cattura l'eccezione senza crash, ripianifica il watchdog e mostra una notifica di riattivazione.
- **Perché NON usiamo Device Owner / MDM:** richiede reset di fabbrica, controlla l'intero dispositivo e confligge con Family Link e col profilo primario dei genitori.

---

## Compilazione da sorgente

- **Gradle standard** (macchina locale con Android Studio / Gradle):
  ```bash
  cd android
  gradle testDebugUnitTest assembleDebug
  ```
- **Ambiente sandbox senza daemon Gradle**:
  ```bash
  ./android/scripts/run-unit-tests.sh
  ./android/scripts/build-manual.sh
  ```
