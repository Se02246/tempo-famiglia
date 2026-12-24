# Tempo Famiglia (v1.12)

Controllo genitori con **categorie sincronizzate tra più dispositivi Android**, pensato per affiancare Google Family Link **solo nel profilo secondario della bambina** (tablet e telefoni dei genitori).

> [!IMPORTANT]
> **Stato di verifica dell'APK:** l'APK debug in [`dist/tempo-famiglia-v1.12-debug.apk`](dist/tempo-famiglia-v1.12-debug.apk) (`versionCode 13`, `versionName 1.12`, `compileSdk`/`targetSdk 36` — Android 16) è **compilato, firmato e ispezionato staticamente**, ma **l'installazione reale (conferma Google Play Protect), il deploy Coolify e l'esecuzione a runtime su dispositivo reale/emulatore restano NON verificati**.

## Novità v1.12: contrasto sfondo/container potenziato e transizioni push/pop

- **Più contrasto chiaro/scuro:** in tema chiaro sfondo grigio-azzurro `#E6ECF4` con card bianche `#FFFFFF` + bordo sottile `#C9D3E3` (elevazione leggera); in tema scuro sfondo quasi nero `#080A0E` con container `#212836` e superfici annidate `#2C3446`. Coerente su tutte le schermate, bottom sheet, dialog, barra di navigazione, widget home e overlay di blocco, con contrasto testo WCAG AA verificato da test JVM.
- **Transizioni push/pop stile iOS + predictive back:** navigazione tra tab principali, drill-down statistiche e step di onboarding con `AnimatedContent`, scorrimento da destra in ingresso / verso destra in uscita, parallasse ~1/4 sulla pagina sottostante, easing Material 3 emphasized (300ms) e supporto `PredictiveBackHandler` per Android 14–16.
- **Versione aggiornata:** `versionCode 13`, `versionName 1.12`, `APP_VERSION = "1.12"`.

## Novità v1.11: restyling completo Material Design 3

- **Tema M3 ufficiale completo (light & dark):** `lightColorScheme`/`darkColorScheme` con seed blu identità `#1A73E8`, gerarchia superfici tonali (`surfaceContainerLowest`..`surfaceContainerHighest`), scala tipografica e forme ufficiali Material 3, colori estesi success/warning accessibili (`TempoTheme.extended`), supporto tema scuro di sistema e `enableEdgeToEdge` adattivo (`SystemBarStyle.auto`).
- **Componenti ufficiali Material 3 ovunque (zero nuove librerie esterne):** `TopAppBar`/`CenterAlignedTopAppBar`, `NavigationBar` con icone ufficiali `material-icons-core` e indicatore tonale, `SnackbarHost` + `Snackbar` per feedback, `ElevatedCard`/`Card`/`OutlinedCard`, `ListItem`, `ModalBottomSheet` (tempo extra, categoria predefinita, assegnazione app), `SingleChoiceSegmentedButtonRow`/`SegmentedButton`, `FilterChip`/`AssistChip`, `FilledTonalButton`/`Button`/`OutlinedButton`, `CircularProgressIndicator` (anello Oggi animato) e `LinearProgressIndicator`, `Switch`, `Slider`, `RadioButton`, `Checkbox`, `AlertDialog`, campo ricerca pill M3 con `LazyColumn` in *App*.
- **Accessibilità:** touch target ≥48dp, `contentDescription` sulle icone, contrasto AA su entrambi i temi e scaling font tramite `MaterialTheme.typography`.
- **Widget home e overlay di blocco allineati a M3:** widget con risorse `values/` e `values-night/` (`widget_bg` 24dp, barre 8dp, tipografia `sans-serif-medium`); overlay nativo allineato a M3 chiaro/scuro mantenendo intatta la logica stabile v1.10.
- **Versione aggiornata:** `versionCode 12`, `versionName 1.11`, `APP_VERSION = "1.11"`.

## Novità v1.10: rilevamento foreground robusto e ri-comparsa immediata del blocco

- **Ricostruzione foreground su finestra ampia (5 min):** `MonitorController.pollForegroundFromUsageStats()` non scarta più gli eventi con timestamp precedente/uguale all'ultimo visto (`ts <= lastEventTimestampMs`) e ricostruisce ogni ~2s lo stato da zero sull'intera finestra di `queryEvents` (`ForegroundEventResolver`), con deduplica per `(timestamp, package, className, tipo)`, ordinamento `STOPPED`/`PAUSED` prima di `RESUMED` a parità di timestamp, gestione multi-activity/PiP (uno `STOPPED` ritardato di un'activity precedente non cancella l'app attiva) e reset su `SCREEN_NON_INTERACTIVE`.
- **Fallback incrociato `queryUsageStats`:** se `queryEvents` omette un `RESUMED` recente, `ForegroundEventResolver` usa `lastTimeUsed` più recente solo se strettamente successivo all'ultimo evento visto e recente (senza resuscitare app messe in pausa/chiuse e mantenendo intatto il conteggio monotono di `UsageAccumulator`).
- **Visibilità reale dell'overlay:** `BlockOverlayManager` traccia attach/detach effettivi della view (`OnAttachStateChangeListener`, sequenza atomica dei comandi) e `OverlayStateMachine` restituisce sempre `Show` quando un'app bloccata è in foreground e l'overlay non è visibile, anche se package/motivo/categoria coincidono con lo stato precedente.
- **Versione aggiornata:** `versionCode 11`, `versionName 1.10`, `APP_VERSION = "1.10"`.

## Novità v1.9: target API 36 (Android 16) per Google Play Console

- **`compileSdk` e `targetSdk` aggiornati a 36 (Android 16):** richiesto da Google Play Console per l'upload dell'AAB (`versionCode 10`, `versionName 1.9`, `APP_VERSION = "1.9"`). In `android/gradle.properties` è impostato `android.suppressUnsupportedCompileSdk=36` per la compatibilità con AGP 8.7.3 (consigliabile AGP 8.9.1+ in Android Studio).
- **Edge-to-edge (obbligatorio su API 36):** `enableEdgeToEdge(...)` spostato all'inizio di `MainActivity.onCreate()` e aggiunto `safeDrawingPadding()` alle schermate di onboarding (fuori da `Scaffold`) per evitare sovrapposizioni con status bar, cutout, navigation bar e tastiera.
- **Predictive back (attivo di default su API 36):** aggiunto `BackHandler` in `TempoFamigliaApp` per gestire il tasto/gesto Indietro nelle schermate di dettaglio statistiche lasciando al sistema la navigazione predictive back-to-home sui tab principali.
- **Foreground service (`specialUse`) hardened:** `MonitorForegroundService.startForegroundSafe()` restituisce `Boolean` e interrompe pulitamente il servizio (`stopSelf()` / `START_NOT_STICKY`) se la promozione in foreground fallisce, prevenendo `ForegroundServiceDidNotStartInTimeException`.
- Overlay (`TYPE_APPLICATION_OVERLAY`), notifiche (`POST_NOTIFICATIONS` + `FLAG_IMMUTABLE`) e ridimensionamento schermi grandi erano già conformi ad Android 16.

## Novità v1.8: server personale inserito e verificato dall'utente (app pubblicabile)

- **Nessun server hardcoded nell'app:** rimosso ogni indirizzo personale predefinito; le nuove installazioni partono con campo server vuoto, mentre i dispositivi già collegati conservano automaticamente il server salvato.
- **Onboarding con verifica `/health`:** prima di creare o collegare una famiglia l'utente inserisce l'indirizzo HTTPS del proprio server di sincronizzazione (es. `https://tempo.tuodominio.it`, con validazione HTTPS, divieto di credenziali/query/frammenti e normalizzazione automatica) e preme **Verifica server** (`GET /health`). Creazione e collegamento si abilitano dopo la verifica riuscita.
- **Schermata Dispositivi aggiornata:** mostra il server collegato; per cambiarlo occorre prima scollegare il dispositivo (**Esci da questo dispositivo**), poi modificare il server dietro PIN con la stessa validazione e verifica `/health`.
- **Risposta `/health` arricchita sul server:** restituisce anche `app: "tempo-famiglia"` e `version`.
- **Configurazione release pronta (senza chiavi nel repo):** `android/app/build.gradle.kts` supporta la firma release tramite variabili d'ambiente o `android/local.properties` non committato (vedi [`DEPLOY.md`](DEPLOY.md)).

## Pubblicazione e server personale

Tempo Famiglia è progettata per essere pubblicabile sul Play Store senza includere server o credenziali personali nel codice: **ogni famiglia usa il proprio server di sincronizzazione**.

> *"Serve un server Tempo Famiglia tuo: è lui che sincronizza i dispositivi. Stesso server e stesso codice famiglia su tutti i dispositivi."*

**Requisiti minimi per ospitare il server personale:**
1. Avvia il container da `server/Dockerfile` su **Docker** o **Coolify** (porta interna `3000`, `DATA_DIR=/data`, `PORT=3000`, zero dipendenze npm e nessun SMTP).
2. Esponi il servizio su un **dominio HTTPS** valido (es. `https://tempo.tuodominio.it` con certificato Let's Encrypt).
3. Monta un **volume persistente su `/data`** per conservare `state.json`.
4. Verifica `GET https://tempo.tuodominio.it/health` → deve rispondere `200 OK` con `"ok": true`, `"app": "tempo-famiglia"` e `"version"`.
5. Verifica `GET https://tempo.tuodominio.it/privacy` → è la pagina pubblica della **privacy policy** (`text/html`, senza risorse esterne) da indicare in Google Play Console sul proprio dominio (contatto configurato in [`server/src/privacy.js`](server/src/privacy.js): `sebastianomereu02@gmail.com`).
6. Inserisci l'URL del server nell'app su tutti i dispositivi della famiglia e usa lo stesso codice famiglia.

Per la guida completa (Coolify, Docker, verifiche post-deploy e firma AAB per Google Play Store) consulta [`DEPLOY.md`](DEPLOY.md).

## Novità introdotte in v1.7: accesso solo con codice famiglia (niente email, niente SMTP)

- **Abbandonato l'accesso email/OTP:** il server **non** richiede più alcuna variabile `SMTP_*` né `MAIL_FROM*`. Gli endpoint email (`POST /api/auth/request-code`, `verify-code`, `pin-reset/*`) rispondono `410 Gone` con messaggio chiaro.
- **Nuovi endpoint codice famiglia:**
  - `POST /api/families/create` — crea una nuova famiglia distinta (con rate limit per IP), registra il dispositivo chiamante e restituisce **una sola volta** il `familyCode` nel formato `TF-XXXX-XXXX-XXXX` (alfabeto senza caratteri ambigui `0/O`, `1/I/L`, ~59,5 bit di entropia). Sul server viene conservato **solo** l'hash HMAC-SHA256 salato per famiglia.
  - `POST /api/families/join` — collega un dispositivo alla famiglia (tollera minuscole, spazi e trattini); rate limit per IP (ultimo `X-Forwarded-For`) e per codice tentato, confronto timing-safe e risposta generica `401`.
  - `POST /api/families/regenerate-code` — autenticato con Bearer token: genera un nuovo codice e invalida il precedente mantenendo attivi i dispositivi già collegati.
  - `POST /api/families/verify-code` — verifica un codice senza collegare dispositivi (usato per il recupero del PIN locale), con rate limit stretto e risposta generica `{ ok: true | false }`.
- **Onboarding e schermata Dispositivi aggiornati:**
  - Onboarding senza campi email: dopo profilo e PIN genitore si sceglie **"Crea una nuova famiglia"** (mostra il codice generato in schermata dedicata con pulsante Copia e avviso di conservarlo) oppure **"Collega con codice famiglia"**, oltre alla scelta secondaria **"Usa senza account su questo dispositivo"**.
  - Schermata **Dispositivi**: mostra lo stato collegamento e il codice famiglia salvato localmente in **storage cifrato Android Keystore** (mascherato `TF-••••-••••-••••`; **Mostra** e **Copia** dietro PIN), pulsante **Rigenera codice** (dietro PIN con conferma) ed **Esci da questo dispositivo**.
  - Recupero **PIN dimenticato?**: verifica il codice famiglia tramite `verify-code` e permette di impostare un nuovo PIN locale. In modalità locale resta nessun bypass del PIN.

## Novità introdotte in v1.6: widget home e statistiche approfondite

- **Cambio PIN e "PIN dimenticato?" (in v1.7 via codice famiglia):**
  - Cambio PIN dietro PIN attuale (in *Controlli*, con lockout invariato).
  - Recupero PIN dimenticato tramite verifica del **codice famiglia** (`POST /api/families/verify-code`, senza creare nuovi dispositivi né alterare i token esistenti).
  - In modalità locale senza famiglia collegata non esiste alcun bypass del PIN: l'app spiega chiaramente che il recupero richiede una famiglia collegata.
- **Vista libera per la bambina (nessuna password all'apertura):** l'app **non** è bloccata da password in apertura, così la bambina può vedere liberamente i propri tempi rimanenti e regolarsi; tutte le modifiche restano dietro PIN genitore.
- **Widget schermata iniziale (`TempoWidgetProvider`):**
  - Mostra nome bambino, stato (`Sincronizzato` / `Locale` / `Offline · ultimi dati noti`), eventuali limiti globale/dispositivo, fino a 4 categorie attive con tempo rimanente/usato e barra di progresso (ordinate per priorità: bloccate → meno tempo rimasto), eventuale conteggio `+N altre categorie` e ora ultimo aggiornamento.
  - **Come aggiungerlo alla home:** tieni premuto su un punto libero della schermata iniziale → *Widget* → cerca **Tempo Famiglia** → trascina il widget sulla home (ridimensionabile). Toccarlo apre direttamente la schermata **Oggi**.
  - **Frequenza reale di aggiornamento:** aggiornamento periodico Android (`updatePeriodMillis = 30 min`, minimo consentito dal sistema) **più** aggiornamento immediato dal servizio a ogni flush/conteggio rilevante (~15s mentre un'app gestita è aperta), cambio configurazione, sincronizzazione, blocco e sblocco — senza sveglie aggressive aggiuntive.
- **Statistiche approfondite (retention 90 giorni) e schermata Oggi tutta toccabile:**
  - Aggregati giornalieri per `giorno × dispositivo × package × categoria` (mantiene la **categoria effettiva registrata al momento dell'uso**; ripiega sulla categoria corrente per eventuali dati legacy), con potatura automatica oltre **90 giorni** sia lato server sia lato locale (`stats_agg.json`).
  - Endpoint server `GET /api/stats?days=7|30|90`; in modalità locale/offline l'app usa gli aggregati locali e lo dichiara esplicitamente in UI.
  - **Tutto toccabile in sola lettura:** card categoria → dettaglio categoria (`7g`/`30g`, grafico barre, app della categoria, ripartizione per dispositivo); card dispositivo → dettaglio dispositivo; sezione *Statistiche e storico* (`7g`/`30g` + lista giorni *Oggi*, *Ieri*, date) → dettaglio giorno; riga app → storico giornaliero e ripartizione per dispositivo dell'app.

## Server personale e sincronizzazione (aggiornato in v1.8)

- **Nessun server preconfigurato:** l'app non include più alcun URL personale. [`ServerDefaults.kt`](android/app/src/main/java/it/mereu/tempofamiglia/data/ServerDefaults.kt) contiene solo il segnaposto di esempio (`https://tempo.tuodominio.it`) e il testo esplicativo per la UI.
- **Inserimento e verifica obbligatoria:** in onboarding e in **Dispositivi** l'utente inserisce il proprio server HTTPS e lo verifica tramite `GET /health` prima di salvare, creare una famiglia o collegare un dispositivo.
- **Solo codice famiglia (nessuna email, nessuna password, nessun SMTP):**
  - `POST /api/families/create`, `POST /api/families/join`, `POST /api/families/regenerate-code` e `POST /api/families/verify-code` con codice `TF-XXXX-XXXX-XXXX` salvato solo come **hash HMAC-SHA256 salato** per famiglia.
  - Gli endpoint email (`POST /api/auth/request-code`, `verify-code`, `pin-reset/*`) restituiscono `410 Gone`; `POST /api/families` (legacy) restituisce `403`.
  - Le famiglie create in precedenza restano compatibili con i propri dispositivi/token esistenti.
  - Schermata **Dispositivi**: mostra il server collegato (cambio server solo da scollegati e dietro PIN), stato collegamento, codice famiglia cifrato (mascherato con **Mostra/Copia** dietro PIN), **Rigenera codice** (dietro PIN con conferma) ed **Esci da questo dispositivo**.
  - Modalità locale (**"Usa senza account su questo dispositivo"**) sempre disponibile come scelta secondaria senza bisogno di alcun server.
- **Pronto per GitHub + Coolify + Play Store:** vedi [`DEPLOY.md`](DEPLOY.md) e `.gitignore` aggiornato (niente APK, AAB, keystore, segreti `.env`, dati server o log committati).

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
- **Privacy:** raccoglie ed invia solo `packageName`, categoria, secondi/minuti di utilizzo, ID dispositivo pseudonimo e stato booleano dei 4 permessi essenziali. Zero contenuti dello schermo, zero posizione, zero dati del profilo primario. Il server espone inoltre la pagina pubblica `GET /privacy` (`https://<tuo-dominio>/privacy`), da indicare come URL delle norme sulla privacy su Google Play Console (contatto privacy in [`server/src/privacy.js`](server/src/privacy.js): `sebastianomereu02@gmail.com`).
- **Esenzioni orario di riposo:** durante il downtime vengono bloccate tutte le app **tranne** sistema/emergenze/Impostazioni, Google Family Link (`com.google.android.apps.kids.*`) e le categorie esentate manualmente.

---

## Architettura

```text
parental-control-categorie/
├── android/                  # Kotlin + Jetpack Compose Material 3 (minSdk 29, targetSdk 36, v1.12 / code 13)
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
    └── tempo-famiglia-v1.12-debug.apk
```

---

## Installazione (SOLO nel profilo secondario della bambina)

> [!CAUTION]
> **Cosa NON fare nel profilo primario dei genitori:**
> - **NON** installare Tempo Famiglia nel profilo primario.
> - **NON** usare comandi ADB tipo "installa per tutti gli utenti" (`--user all`).
> - **NON** attivare Dati di utilizzo o Sovrapposizione per questa app nel profilo dei genitori.

1. **Passa al profilo secondario** della bambina.
2. Trasferisci `dist/tempo-famiglia-v1.12-debug.apk` in quel profilo e installalo.
3. Se **Google Family Link** chiede approvazione per origini sconosciute, autorizza temporaneamente dal telefono del genitore e richiudi l'opzione subito dopo l'installazione.
4. Apri **Tempo Famiglia**, imposta nome bambina, nome dispositivo, **PIN genitore**, inserisci e verifica il tuo server HTTPS (es. `https://tempo.tuodominio.it`) e scegli **"Crea una nuova famiglia"**, **"Collega con codice famiglia"** oppure la modalità locale.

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

Per la procedura passo-passo di deploy su Coolify da repository GitHub (Dockerfile in `server/`, volume persistente `/data`, HTTPS e verifiche post-deploy — **SMTP non più necessario**) consulta [`DEPLOY.md`](DEPLOY.md).

Una volta online il server, basta installare Tempo Famiglia nel profilo secondario del primo dispositivo, scegliere **Crea una nuova famiglia** e salvare il codice `TF-XXXX-XXXX-XXXX`, poi inserirlo sugli altri dispositivi con **Collega con codice famiglia**.

Test locali server (Node 24):
```bash
cd server
npm test
```

---

## Limiti reali senza Device Owner / MDM

- **Disinstallazione / arresto forzato / revoca permessi:** senza *Device Admin* né *Device Owner* un utente che entra nelle Impostazioni del profilo può revocare i permessi, fermare l'app o disinstallarla. La mitigazione è data da Family Link, PIN in app e segnalazione dei permessi mancanti via heartbeat al server.
- **Ritardo blocco (~2–3s):** il polling `UsageStatsManager` ogni ~2s garantisce compatibilità con Play Protect, ma non è istantaneo come `AccessibilityService`.
- **Riavvio su Android 14/15/16:** se la ROM blocca l'avvio automatico del Foreground Service al boot (`ForegroundServiceStartNotAllowedException`), `BootAndWatchdogReceiver` cattura l'eccezione senza crash, ripianifica il watchdog e mostra una notifica di riattivazione.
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
