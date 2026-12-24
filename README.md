# Tempo Famiglia

**Limiti di tempo per categoria, sincronizzati su tutti i dispositivi di tuo figlio.**

Google Family Link imposta limiti giornalieri per dispositivo e per singola app, ma non ha le categorie: se dai 1 ora di giochi, diventa 1 ora sul tablet + 1 ora sul telefono. Tempo Famiglia aggiunge le categorie con un contatore unico: **Giochi 1 ora totale** tra tablet e telefoni, **Film 3 ore totali**, e quando il tempo finisce si bloccano tutte le app della categoria, ovunque. Tutto modificabile dal genitore con PIN.

La sincronizzazione passa da un **server personale**: i dati restano tuoi, nessun server centrale, nessuna pubblicità, codice open source (licenza MIT).

## Indice

- [Crea il tuo server in 10 minuti](#crea-il-tuo-server-in-10-minuti-guida-per-i-genitori)
- [Installa l'app](#installa-lapp)
- [Cosa puoi configurare](#cosa-puoi-configurare)
- [Privacy e sicurezza](#privacy-e-sicurezza)
- [Limiti da conoscere](#limiti-da-conoscere)
- [Per sviluppatori](#per-sviluppatori)

## Crea il tuo server in 10 minuti (guida per i genitori)

**Perché ti conviene**

- Limiti per categoria davvero condivisi tra tutti i dispositivi.
- I dati di tuo figlio restano sul tuo server: nessun server centrale, nessuna pubblicità.
- Cambi un limite da un dispositivo e vale subito su tutti.
- Gratis e open source: lo installi dove vuoi.

**Cosa ti serve**: un piccolo server o hosting con Docker (un VPS economico, un mini-PC, Coolify, ecc.) e un dominio o sottodominio con HTTPS, es. `https://tempo.tuodominio.it`.

**Passi**

1. Clona questa repository sul server:
   ```bash
   git clone https://github.com/Se02246/tempo-famiglia.git
   ```
2. Avvia il server di sincronizzazione con Docker dalla cartella `server/` (il `Dockerfile` è già pronto). Con Coolify: nuova risorsa da questa repository, Base Directory `/server`, porta `3000`, volume persistente su `/data`. Dettagli in [DEPLOY.md](DEPLOY.md).
3. Collega il tuo dominio HTTPS al servizio. Verifica che `https://tempo.tuodominio.it/health` risponda `{"ok":true,...}`.
4. Apri Tempo Famiglia sul primo dispositivo, inserisci l'indirizzo del server, tocca **Verifica server**, poi **Crea una nuova famiglia**: ricevi un codice `TF-XXXX-XXXX-XXXX`, conservalo in un posto sicuro.
5. Sugli altri dispositivi inserisci lo stesso indirizzo e tocca **Collega con codice famiglia**.

Senza server l'app funziona comunque in modalità locale su un singolo dispositivo, senza sincronizzazione tra dispositivi.

## Installa l'app

Tempo Famiglia va installata **solo nel profilo secondario di tuo figlio** (quello supervisionato da Family Link) su tablet e telefoni dei genitori, mai nel profilo primario.

1. Passa al profilo secondario.
2. Installa Tempo Famiglia dal Play Store (o l'APK, se stai facendo test).
3. Apri l'app e segui la configurazione: nome, PIN genitore, server e codice famiglia.
4. Attiva i 4 permessi guidati, solo in quel profilo:

| Permesso | A cosa serve |
| --- | --- |
| Dati di utilizzo | Rileva l'app in primo piano e conteggia i minuti per categoria |
| Sovrapposizione schermo | Mostra la schermata di blocco a tutto schermo |
| Notifiche | Notifica del servizio attivo e avvisi "tempo quasi finito" |
| Batteria senza restrizioni | Evita che Android chiuda il controllo in background |

Su Samsung, verifica anche *Impostazioni → App → Tempo Famiglia → Batteria → Senza restrizioni* e aggiungila alle app mai sospese.

Family Link resta attivo per account, approvazioni e un limite giornaliero di sicurezza: Tempo Famiglia aggiunge solo le categorie sincronizzate.

## Cosa puoi configurare

Tutto è modificabile nell'app dietro PIN genitore, niente è fisso nel codice:

- **Categorie**: crea, rinomina, colora, assegna le app; limite giornaliero e per giorno della settimana, o illimitato.
- **Categoria predefinita** per le app nuove o senza categoria, e app sempre libere.
- **Limite giornaliero totale** su tutti i dispositivi e **limite per singolo dispositivo**.
- **Orario di riposo** con giorni e categorie esentate.
- **Tempo extra** per oggi (+15, +30 o personalizzato), anche dalla schermata di blocco con PIN.
- **Statistiche** di oggi e storico fino a 90 giorni, per categoria, dispositivo, giorno e app.
- **Widget** nella schermata iniziale con il tempo residuo per categoria.
- Il bambino vede sempre i suoi tempi e può regolarsi: l'app non si blocca all'apertura, si bloccano solo le app a tempo scaduto.

## Privacy e sicurezza

- I dati vanno solo sul **tuo** server: nome app, categoria, minuti di utilizzo, nome dispositivo scelto dal genitore. Niente contenuti dello schermo, niente posizione, niente dati del profilo primario.
- Comunicazione solo HTTPS; codice famiglia e token salvati cifrati sul dispositivo e come hash sul server.
- PIN genitore con protezione anti brute-force; recupero PIN tramite codice famiglia.
- Nessun AccessibilityService, nessun Device Admin: solo i permessi elencati sopra.
- Storico conservato 90 giorni, poi cancellato automaticamente.

## Limiti da conoscere

- Senza Device Owner/MDM non è a prova di manomissione totale: dal profilo secondario si possono revocare permessi o disinstallare l'app. Family Link e il PIN sono la rete di sicurezza.
- Il blocco compare entro circa 2–3 secondi dall'apertura di un'app a tempo scaduto.
- Se più dispositivi sono offline contemporaneamente, il totale può superare il limite di pochi minuti prima della sincronizzazione.

## Per sviluppatori

<details>
<summary>Architettura, compilazione e test</summary>

```text
tempo-famiglia/
├── android/   # App Kotlin + Jetpack Compose Material 3 (minSdk 29, targetSdk 36)
├── server/    # Server di sincronizzazione Node 24, zero dipendenze, Dockerfile
├── DEPLOY.md  # Deploy passo passo (Coolify/Docker)
└── CHANGELOG.md
```

Compilazione app (Android Studio o Gradle):

```bash
cd android
gradle testDebugUnitTest assembleDebug
```

Test server:

```bash
cd server
npm test
```

Il server espone `GET /health`, `GET /privacy` e le API di configurazione/uso autenticate con token dispositivo; accesso solo con codice famiglia, nessuna email richiesta.

</details>

## Licenza

[MIT](LICENSE) — puoi usare, modificare e installare liberamente app e server.
