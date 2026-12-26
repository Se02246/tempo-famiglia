# Changelog

## v1.27 (versionCode 28) — 2026-12-25
- **Titoli sezione visibili ovunque in chiaro e scuro (Round 32):** disabilitato anche a runtime `window.decorView.isForceDarkAllowed = false` in `MainActivity`, fornito `LocalContentColor provides colorScheme.onBackground` in `TempoFamigliaTheme`, rafforzato `SectionHeader` con guardia sulla luminanza dello sfondo + `color` esplicito e `style.copy(color = ...)` + `LocalContentColor`, esplicitato lo sfondo e i colori di `TopAppBar`, `SegmentedButton`, righe `ListItem` e testi in `StatsDetailView` e `TodayScreen`, e impostato `contentColor = MaterialTheme.colorScheme.onBackground` su tutti gli `Scaffold`.
- **Denominatore periodo chiaro nelle barre limite:** introdotti `PeriodLimitSummary`, `computeCategoryPeriodLimitSummary` e `computeDevicePeriodLimitSummary` in `StatsEngine` e aggiornati i riferimenti di `BreakdownBarMetrics` affinché la barra espliciti il periodo e la quota giornaliera quando uniforme (es. `2% del limite di 7 giorni (2h 55m · 25m/giorno)` in italiano e `2% of 7-day limit (2h 55m · 25m/day)` in inglese, con varianti dedicate per 1 giorno e limiti variabili per giorno).
- **Verifica e hardening attribuzione giorno (Europe/Rome + delta locali):** unificata `romeDayKeyForEpochMs` in `StatsEngine`, reso `UsageAccumulator` immune allo slittamento del resto sub-secondo a cavallo di mezzanotte (`rolloverDayIfNeeded`), controllato il cambio giorno anche in `MonitorController.flushPending()`, aggiunto `StatsEngine.mergeCachedReportWithLiveUsage` in `AppRepository` per ri-ancorare eventuali cache stantie a oggi e includere `remoteTotals`, delta locali non sincronizzati e `pendingDelta` senza doppi conteggi, e aggiornato `syncNowBlocking()` per rinfrescare le statistiche dopo push di delta o cambio giorno.
- **Test di regressione:** aggiunti test JVM dedicati al Round 32 su contrasto/visibilità titoli sezione, matematica e stringhe it/en dei denominatori di periodo, e attribuzione confine giorno Europe/Rome (CET/CEST) con delta live; aggiunto test server equivalente per il confine giorno Europe/Rome.

## v1.26 (versionCode 27) — 2026-12-25
- **Scala grafico proporzionale senza colonna fantasma (Round 31):** aggiunti preset fini a minuti pari in `StatsEngine.niceYAxisMaxSeconds` (es. 3m su scala 4m anziché 30m) e `barHeightFraction` condiviso tra grafico interattivo (`InteractiveStatsChart`) e `PeriodBarChart`. Rimossa la colonna grigia a tutta altezza sullo slot selezionato (`scrubLineColor`); la selezione evidenzia ora solo il bordo della barra reale e un indicatore discreto sull'asse X.
- **Etichette giorni complete:** sostituiti i troncamenti `'Ogg'`/`'Ier'` (`'Tod'`/`'Yes'`) con etichette complete (`Oggi`, `Ieri`, `dd/MM` in italiano; `Today`, `dd/MM` in inglese) tramite `StatsEngine.formatChartDayLabel`, con spaziatura dedicata sull'asse X per periodi brevi e lunghi.
- **Contrasto titoli sezione tema chiaro/scuro:** disabilitato `android:forceDarkAllowed` in `themes.xml` e `values-night/themes.xml`, aggiunti token espliciti `sectionHeaderText`/`sectionHeaderScope` in `TempoExtendedColors`, `contentColor = MaterialTheme.colorScheme.onBackground` sugli `Scaffold` e `color` espliciti su `TopAppBar`, `SectionHeader`, righe breakdown e pannello dettaglio grafico (con `heading()` accessibile).
- **Barre dispositivo/categoria proporzionali ed etichettate:** introdotti `BreakdownBarMetrics`, `computeCategoryDeviceBar` e `computeDeviceCategoryBar` con riferimento esplicito sotto ogni barra (limite di periodo, quota categoria, quota uso totale del dispositivo o stato illimitato senza barra piena ingannevole).
- **Coerenza numeri tra categoria, dettaglio giorno e dispositivo:** nuovi builder `buildCategoryChartPoints`, `buildDeviceChartPoints` e `buildAppChartPoints` in `StatsEngine` (e hardening di `filterReport` nel fallback senza record) affinché il dettaglio giorno della categoria mostri solo i minuti di quella categoria per ciascun dispositivo (mai il totale globale del dispositivo). Piegato `pendingDelta` in memoria anche nei report locali di `AppRepository`.
- **Test di regressione:** aggiunti test JVM dedicati al Round 31 su scala grafico, assenza colonna fantasma, etichette giorni, contrasto titoli chiaro/scuro, barre proporzionali, coerenza numeri e stringhe it/en.

## v1.25 (versionCode 26) — 2026-12-25
- **Ripristino layout barre v1.23 (Round 30):** rimossi segmenti, legende e barre bitmap introdotti in v1.24 (`UsageLimitBar`) in *Oggi*, *Controlli*, pagine dettaglio *Controlli*, *App*, *Statistiche* e *Widget home*, ripristinando le barre a pillola pulite pre-round29 e mantenendo invariati gli interruttori e i riepiloghi *conta/non conta* della v1.23.
- **Fix causa bug gap ("parte verde + spazio + barra vuota"):** in v1.23 `HorizontalUsageBar` usava `LinearProgressIndicator` di Material 3 1.3.1 senza `gapSize = 0.dp` (default `4.dp`, che apriva uno spazio vuoto tra riempimento attivo e traccia). Ora `HorizontalUsageBar` disegna su un `Canvas` continuo a pillola (`CircleShape`) con animazione fluida e zero gap.
- **Avanzamento proporzionale in tempo reale:** nuovo modello puro `UsageProgressPolicy` applicato ovunque (totale, dispositivo, categoria, app, widget — corretto anche l'uso di `countedSeconds` nelle categorie del widget). Esposto `pendingDelta` atomico da `UsageAccumulator` in `LocalStore`/`AppRepository`/`TempoFamigliaApp` senza doppi conteggi, aggiornamento live del widget ogni 5s durante l'uso e flush immediato su `MainActivity.onResume()`.
- **Test di regressione e pulizia:** rimossi token tema, colori e stringhe esclusive del Round 29; aggiunti test JVM di regressione per avanzamento proporzionale, delta live senza doppio conteggio, widget e assenza del gap.

## v1.24 (versionCode 25) — 2026-12-25
- **Barre uso/limite continue e leggibili (Round 29):** sostituiti tutti gli indicatori con gap di Material 3 (`LinearProgressIndicator`) con il nuovo componente unico `UsageLimitBar` (e `HorizontalUsageBar` continuo su `Canvas` + `gapSize = 0.dp` in `UsageRing`). Un'unica barra a pillola continua senza spazi inspiegati, con segmenti etichettati **usato che conta**, **usato esente** (con tratteggio diagonale distintivo) e **residuo**, legenda sotto con colori e tempi, percentuale e residuo sempre leggibili in testo.
- **Stessa semantica e stati coerenti ovunque:** nuovo modello puro `UsageBarPolicy` (`UsageBarStatus`: `DISABLED`, `UNLIMITED`, `NORMAL`, `WARNING`, `BLOCKED`) applicato in *Oggi* (totale, dispositivi, categorie, senza categoria, top app con limite), *Controlli* (schede indice e pagine dettaglio totale/dispositivi/categorie, con uso `countedSeconds` corretto sulle categorie), *App* (app con limite proprio), *Statistiche* (hero di categoria, dispositivo e app) e *Widget home*.
- **Widget home aggiornato con barre segmentate:** `TempoWidgetProvider` disegna bitmap continue arrotondate senza gap con colori di stato AA (`widget_bar_*` chiaro/scuro), segmento esente tratteggiato, etichette inline sulla barra totale, legenda colorata sotto il totale e riga percentuale/residuo/esente su dispositivi e categorie.
- **Colori AA e testi bilingue:** aggiunti token `barTrack`/`onBarTrack`/`barTrackBorder` in `Theme.kt` e `widget_bar_*` in `values/colors.xml` e `values-night/colors.xml` (contrasto WCAG AA ≥ 4.5:1 verificato da test), più stringhe complete it/en. Aggiunti test JVM dedicati al Round 29.

## v1.23 (versionCode 24) — 2026-12-25
- **Illimitato: conta o non conta (Round 28):** quando un'app, una categoria o un dispositivo è impostato su **Illimitato**, compare la scheda chiara *«Registra l'utilizzo quando illimitato»* con interruttori positivi (*Conta nel tempo totale*, *Conta nel tempo dispositivo*, *Conta nella categoria* se assegnata) costruiti sopra le esenzioni esistenti (`globalExemptCategoryIds`, `globalExemptPackages`, `deviceExemptCategoryIds`, `deviceExemptPackages`), estese in modo retrocompatibile con `globalExemptDeviceIds` e `categoryExemptPackages`.
- **Stato sempre visibile nei riepiloghi:** *App*, *Categorie*, *Dispositivi* e *Oggi* mostrano esplicitamente se l'elemento illimitato conta o è esente (*«Illimitato, conta nel totale»* / *«Illimitato, esente dal totale»* e varianti per categoria/app).
- **Nessun cambio semantica e migrazione compatibile:** le esenzioni esistenti, le app sempre libere e gli altri limiti restano invariati; tutti i salvataggi sono protetti da PIN in modalità minore. Supporto completo lato server (`server/src/store.js`, `server/src/server.js`, `server/src/limits.js`) e `JsonCodec`.
- **Test e testi bilingue:** aggiunti test JVM e server dedicati al Round 28; testi e plurali aggiornati in italiano e inglese.

## v1.22 (versionCode 23) — 2026-12-24
- **Uso totale e dispositivo su tutte le app (Round 27):** tempo totale e tempo per dispositivo ora conteggiano tutte le app in primo piano, comprese le app senza categoria e quelle appena installate, escludendo solo home/launcher (rilevati anche dinamicamente tramite query `CATEGORY_HOME` in `<queries>` senza nuovi permessi), system UI non interattiva e Tempo Famiglia stessa.
- **Conteggio categorie separato ed esenzioni invariate:** le categorie continuano a sommare solo le app assegnate; le esenzioni da totale/dispositivo/notte restano intatte e le app sempre-libere vengono mostrate nell'uso ma escluse dal blocco e dai limiti da cui sono esenti.
- **Blocco coerente per app senza categoria:** raggiunto il limite totale o dispositivo, vengono bloccate anche le app non esenti senza categoria; home/launcher e Tempo Famiglia restano sempre sbloccate.
- **Voce «Senza categoria» in statistiche, grafici, storico ed export:** l'uso non categorizzato compare come voce dedicata (`Senza categoria` / `Uncategorized`) in Oggi, grafici impilati, legenda, dettaglio giorno/dispositivo/categoria/app, filtri dello storico completo ed esportazioni CSV/JSON.
- **Delta server indipendenti dalla categoria e migrazione compatibile:** `POST /api/usage/deltas` distingue `categoryId: null` esplicito senza doppioni, `limits.js` espone `uncategorizedSeconds` e `__uncategorized__` in statistiche/storico/export, e `migrateFamilyHistory` riconcilia in modo idempotente sia `schemaVersion: 2` sia eventuali discrepanze parziali `schemaVersion: 3`.
- **Test e testi bilingue:** aggiunti test JVM e server dedicati al Round 27; aggiornati i testi in italiano e inglese.

## v1.21 (versionCode 22) — 2026-12-24
- **Grafici statistiche leggibili e interattivi (Round 26):** nuovo componente Compose custom `InteractiveStatsChart` con asse Y arrotondato e griglia orizzontale, barre impilate per categoria con legenda percentuale cliccabile, linea tratteggiata della media giornaliera, etichette leggibili in chiaro/scuro, tocco e scrub orizzontale con riquadro dettaglio (categoria/dispositivo/giorno), pulsanti passo avanti/indietro, selezione periodo `7g / 30g / 90g / Tutto` (`StatsPeriodSelector`) e confronto con il periodo precedente (badge delta e curva tratteggiata). Drill-down coerenti su giorno, categoria, dispositivo, app e intervallo.
- **Storico permanente senza scadenza 90 giorni:** rimossa la retention automatica di 90 giorni sia sul server (`store.js`, `limits.js`) sia in locale (`StatsEngine.kt`, `LocalStore.kt`); introdotte migrazioni idempotenti dei dati esistenti (`schemaVersion: 3` lato server e migrazione una-tantum delta legacy lato app). Gli aggregati giornalieri (pochi KB/giorno) restano sul server dell'utente e sul dispositivo finché non vengono cancellati manualmente.
- **Vista Storico completo, esportazione e cancellazione dietro PIN:** nuova pagina *Storico completo* (`StatsDestination.History`) con ricerca periodo (`7g`, `30g`, `90g`, `1 anno`, `Tutto`, date personalizzate), filtri categoria/dispositivo, grafico interattivo, lista paginata, esportazione CSV/JSON tramite Storage Access Framework (zero nuovi permessi) e cancellazione manuale dello storico (periodo o tutto) protetta da verifica PIN fresca.
- **Nuove API server e documentazione:** `GET /api/stats` accetta `days`, `from`/`to` o `range=all` con blocco `previousPeriod`; aggiunti `GET /api/stats/export?format=csv|json` e `DELETE /api/stats/history`. Aggiornati `/privacy` (it/en), `README.md` e `README.en.md`.
- **Nessun nuovo permesso e nessuna nuova libreria esterna:** invariato `AndroidManifest.xml`; testi completi in italiano e inglese; test server e JVM aggiornati e verdi.

## v1.20 (versionCode 21) — 2026-12-24
- **App esenti di notte / downtime (Round 24):** aggiunto selettore «App esenti di notte» nella pagina *Orario notturno* accanto alle categorie esenti; le singole app esenti (`downtime.exemptPackages`) non vengono bloccate dal riposo notturno ma restano soggette agli altri limiti (totale, dispositivo, categoria, app). L'editor app e le righe in *App* mostrano lo stato di esenzione notturna (diretta, tramite categoria o «sempre libera»). Supporto completo in `JsonCodec` e server (`PUT/GET /api/config`) con testi it/en.
- **Controlli a schede con pagine dettaglio (Round 25):** la schermata *Controlli* diventa un indice compatto di 7 schede dinamiche con nome, ambito, valore attuale/uso e chevron (*Limite totale*, *Limite per dispositivo*, *Categorie*, *Orario notturno*, *Tempo extra oggi*, *Profilo e PIN*, *Gruppi e server*). Toccare una scheda apre la relativa pagina dettaglio dedicata (`ControlsDetailScreen`) con breadcrumb, intestazione `DetailPageHeader`, transizioni push/pop esistenti e predictive back coerente.
- **Fix pulsante Extra (Oggi):** rimosso il doppio `+` dal testo (`+ Extra` → `Extra`) e uniformati icona `+` e testo `"Extra"` su tutti i pulsanti di tempo extra rapido in *Oggi*.
- **Nessun nuovo permesso e nessun cambio di comportamento dei limiti:** invariato `AndroidManifest.xml`; aggiunti test JVM per esenzioni notturne, stack di navigazione `ControlsSection` e stringhe it/en, più test server per `downtime.exemptPackages`.

## v1.18 (versionCode 19) — 2026-12-24
- **Slider limiti unificati 0–24h (Round 22):** rimossi tutti gli interruttori "Illimitato" (totale, dispositivo, categoria, limite singola app). Unico componente `UnifiedLimitSlider` basato su `LimitSliderPolicy` (69 stop da 0 a 1440 min): `24h = Illimitato` (`null`), `0 = Bloccato` (`0m`), valori intermedi in ore/minuti. Migrazione automatica e idempotente dei valori esistenti via `JsonCodec` e `LocalStore`.
- **Gerarchia tempo chiara in Oggi e Controlli:** tre livelli espliciti e separati visivamente (**1 · Tempo totale** con barra grande 16dp, **2 · Dispositivi** con barra media 10dp e limite effettivo/provenienza, **3 · Categorie** con barra fine 5dp), più banner a una riga che spiega che il blocco scatta al primo limite raggiunto tra totale, dispositivo e categoria.
- **Widget ridimensionabile a sezioni:** `tempo_widget_info.xml` con `minWidth`/`minHeight`/`minResizeWidth`/`minResizeHeight` e `targetCellWidth`/`targetCellHeight`; `TempoWidgetProvider` risponde a `onAppWidgetOptionsChanged` e mostra solo il tempo totale (piccolo/stretto), totale + dispositivi con questo dispositivo in evidenza (medio), oppure totale + dispositivi + categorie (grande).
- **Intestazioni pagina, breadcrumb e ambito controlli:** introdotto `DetailPageHeader` (icona 56dp, breadcrumb, titolo, sottotitolo esplicito, badge ambito) su tutte le pagine dettaglio statistiche e dialoghi/sheet di modifica; ogni sezione di `Controlli` dichiara esplicitamente l'ambito (*Vale per tutti i dispositivi* / *Solo questo dispositivo* / *Categoria …*); aggiunti chevron sulle righe che aprono pagine o editor.
- **Nessun nuovo permesso e testi it/en completi:** invariato `AndroidManifest.xml`, aggiornati `values/strings.xml` e `values-en/strings.xml`, aggiunti test JVM per policy slider, migrazione, widget responsive e stringhe Round 22.

## v1.17 (versionCode 18) — 2026-12-24
- **Etichette limite dispositivo chiare (Round 21, it/en):** rinominate le opzioni del modale limite dispositivo e il titolo della sezione generale in `Controlli` per evitare ambiguità tra "Predefinito" e "Limitato": **Usa il limite generale** (*Use general limit*), **Limite personalizzato per questo dispositivo** (*Custom limit for this device*) e **Illimitato su questo dispositivo** (*Unlimited on this device*).
- **Valore effettivo e provenienza sempre visibili:** sia nel modale (aggiornato dal vivo alla selezione) sia nelle righe dispositivo in `Controlli` sono ora mostrati esplicitamente il limite effettivo risultante (inclusi eventuali minuti extra concessi oggi e nota se si applica anche il limite giornaliero totale) e la sua provenienza.
- **Nessun cambio di comportamento e nessun nuovo permesso:** invariate la logica del motore limiti e le autorizzazioni in `AndroidManifest.xml`; aggiunti test JVM per risoluzione/provenienza e coerenza delle stringhe it/en.

## v1.15 (versionCode 16) — 2026-12-24
- **Traduzione inglese completa (Round 18):** estratti tutti i testi UI Kotlin, notifiche, overlay di blocco, widget e dialoghi in `res/values/strings.xml` (italiano, default) e `res/values-en/strings.xml` (inglese completo), inclusi `<plurals>` e placeholder posizionali.
- **Privacy e README bilingue:** endpoint server `/privacy` disponibile in italiano e inglese (`?lang=en` / `Accept-Language`, header `Vary: Accept-Language`); aggiunto `README.en.md` collegato da `README.md`.
- **Per me / Per un minore (Round 19):** nuovo primo passo onboarding *"Per chi vuoi usare l'app su questo dispositivo?"* con percorso **Per me** (controllo personale, dispositivo controllato, PIN opzionale consigliato come attrito) e **Per un minore** (sottoscelta dispositivo del minore controllato / dispositivo del genitore remoto). Linguaggio coerente tra le due modalità; rimossi riferimenti superati.
- **Più gruppi sullo stesso server:** il dispositivo genitore/gestore supporta più gruppi indipendenti (token e codici cifrati separatamente con Android Keystore, cache isolata per gruppo), schermata *"Cosa vuoi gestire?"* all'avvio con 2+ gruppi, selettore rapido in alto su Oggi e gestione completa in Dispositivi. I dispositivi controllati restano vincolati a un solo gruppo.
- **4 categorie di default tutte illimitate:** `Giochi`, `Intrattenimento` (ex `Film`), `Social`, `Utility`, tutte con `dailyLimitMinutes = null` e pacchetti reali verificati pre-assegnati (sia app che server). Migrazione trasparente `film` → `intrattenimento` solo per il vecchio seed non modificato.
- **Nessun nuovo permesso:** invariati i permessi in `AndroidManifest.xml`; aggiornata solo la descrizione del servizio in primo piano per renderla generica.


Storico delle versioni di Tempo Famiglia (dettagli tecnici).

## Novità v1.13: card benefici server personale e link alla guida

- **Card «Perché un server personale?»:** aggiunta sia nell'onboarding (passo *Server e famiglia*) sia nella schermata *Dispositivi* (sezione server) con i 4 benefici principali in linguaggio semplice, stile M3 ad alto contrasto (chiaro/scuro) e supporto accessibilità (`heading()`, touch target ≥48dp, `contentDescription`).
- **Pulsante «Guida: crea il tuo server»:** apre direttamente nel browser (`Intent.ACTION_VIEW`) la [guida nel README](https://github.com/Se02246/tempo-famiglia#crea-il-tuo-server-in-10-minuti-guida-per-i-genitori), con testo secondario che chiarisce il funzionamento locale senza server e senza sincronizzazione.
- **Permessi invariati:** nessuna modifica a `AndroidManifest.xml`, nessuna funzionalità persa.
- **Versione aggiornata:** `versionCode 14`, `versionName 1.13`, `APP_VERSION = "1.13"`.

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

