# Tempo Famiglia

> **English:** Category-based screen time limits synced across devices, for yourself or for your child. Full English localization, self-control & parental control modes, multi-group manager, and self-hosted sync server. See [README.en.md](README.en.md).

**Limiti di tempo per categoria sincronizzati tra dispositivi, per te o per tuo figlio.**

Google Family Link imposta limiti giornalieri per dispositivo e per singola app, ma non ha le categorie: se dai 1 ora di giochi, diventa 1 ora sul tablet + 1 ora sul telefono. Tempo Famiglia aggiunge le categorie con un contatore unico sincronizzato tra i dispositivi dello stesso gruppo — utile sia per **ridurre il proprio tempo schermo** (es. disintossicazione social) sia per **gestire i dispositivi di un minore**.

La sincronizzazione passa da un **server personale**: i dati restano tuoi, nessun server centrale, nessuna pubblicità, codice open source (licenza MIT).

## Indice

- [Crea il tuo server in 10 minuti](#crea-il-tuo-server-in-10-minuti-guida-per-i-genitori)
- [Installa l'app](#installa-lapp)
- [Categorie di default](#categorie-di-default)
- [Cosa puoi configurare](#cosa-puoi-configurare)
- [Privacy e sicurezza](#privacy-e-sicurezza)
- [Limiti da conoscere](#limiti-da-conoscere)
- [Per sviluppatori](#per-sviluppatori)

## Crea il tuo server in 10 minuti (guida per i genitori)

**Perché ti conviene**

- Limiti per categoria davvero condivisi tra tutti i dispositivi dello stesso gruppo.
- I dati restano sul tuo server: nessun server centrale, nessuna pubblicità.
- Cambi un limite da un dispositivo e vale subito su tutti.
- Gratis e open source: lo installi dove vuoi.
- **Più gruppi sullo stesso server:** ogni codice `TF-…` è un gruppo separato (es. "I miei dispositivi" e "Dispositivi di mio figlio").

**Cosa ti serve**: un piccolo server o hosting con Docker (un VPS economico, un mini-PC, Coolify, ecc.) e un dominio o sottodominio con HTTPS, es. `https://tempo.tuodominio.it`.

**Passi**

1. Clona questa repository sul server:
   ```bash
   git clone https://github.com/Se02246/tempo-famiglia.git
   ```
2. Avvia il server di sincronizzazione con Docker dalla cartella `server/` (il `Dockerfile` è già pronto). Con Coolify: nuova risorsa da questa repository, Base Directory `/server`, porta `3000`, volume persistente su `/data`. Dettagli in [DEPLOY.md](DEPLOY.md).
3. Collega il tuo dominio HTTPS al servizio. Verifica che `https://tempo.tuodominio.it/health` risponda `{"ok":true,...}`.
4. Apri Tempo Famiglia sul primo dispositivo, scegli modalità e ruolo, inserisci l'indirizzo del server, tocca **Verifica server**, poi **Crea un gruppo dispositivi**: ricevi un codice gruppo `TF-XXXX-XXXX-XXXX`, conservalo in un posto sicuro.
5. Sugli altri dispositivi inserisci lo stesso indirizzo e tocca **Collega con codice gruppo**.

Senza server l'app funziona comunque in modalità locale su un dispositivo controllato, senza sincronizzazione tra dispositivi. Per il **Dispositivo del genitore** (controllo remoto e gestione multi-gruppo) serve il server personale.

## Installa l'app

Al primo avvio l'app chiede **"Per chi vuoi usare l'app su questo dispositivo?"**:

- **Per me** — controllo il mio tempo: questo dispositivo è controllato e tu imposti i limiti (es. meno social). Il **PIN è opzionale**, ma consigliato come piccolo attrito. Può funzionare in locale oppure collegato al tuo gruppo dispositivi.
- **Per un minore** — parental control, con sottoscelta:
  - **Dispositivo del minore** (controllato): attiva i 4 permessi di monitoraggio, conteggia il tempo e applica i blocchi delle app a tempo scaduto. Su dispositivi condivisi va configurato solo nel profilo del minore.
  - **Dispositivo del genitore** (controllo remoto): **nessun permesso di monitoraggio**, nessun servizio in primo piano, nessun conteggio e nessun blocco su questo dispositivo. Può collegarsi a **più gruppi** sullo stesso server o su server diversi, con selettore gruppo e schermata **"Cosa vuoi gestire?"** all'avvio.

La modalità scelta può essere cambiata in seguito da **Controlli → Modalità di questo dispositivo**. Un dispositivo controllato appartiene sempre a un solo gruppo.

1. Installa Tempo Famiglia dal Play Store (o l'APK, se stai facendo test).
2. Apri l'app e scegli **Per me** oppure **Per un minore** (con sottoscelta ruolo).
3. Completa la configurazione: profilo, nome dispositivo, PIN (obbligatorio per minore, opzionale per sé), server e codice gruppo.
4. **Solo sui dispositivi controllati**, attiva i 4 permessi guidati:

| Permesso | A cosa serve |
| --- | --- |
| Dati di utilizzo | Rileva l'app in primo piano e conteggia i minuti per categoria |
| Sovrapposizione schermo | Mostra la schermata di blocco a tutto schermo |
| Notifiche | Notifica del servizio attivo e avvisi "tempo quasi finito" |
| Batteria senza restrizioni | Evita che Android chiuda il controllo in background |

Family Link (o altri strumenti di supervisione) resta attivo per account, approvazioni e un limite giornaliero di sicurezza: Tempo Famiglia aggiunge le categorie sincronizzate.

## Categorie di default

Al primo avvio tutte le categorie di default sono **illimitate**: servono solo a pre-assegnare le app conosciute alla categoria giusta. L'utente imposta liberamente i limiti, aggiunge o rimuove app e categorie:

- **Giochi** (illimitata): Fortnite, Minecraft, Roblox.
- **Intrattenimento** (illimitata): YouTube, Netflix, Prime Video, Disney+.
- **Social** (illimitata): Instagram, Facebook, Threads, TikTok, X.
- **Utility** (illimitata): WhatsApp, Calcolatrice, Telefono, Messaggi, Impostazioni, Orologio, Fotocamera.

Le app non installate restano assegnate e si attivano automaticamente se installate in seguito.

## Cosa puoi configurare

Tutto è modificabile nell'app (dietro PIN, se impostato), niente è fisso nel codice:

- **Categorie**: crea, rinomina, colora, assegna le app; limite giornaliero e per giorno della settimana, o illimitato.
- **Categoria predefinita** per le app nuove o senza categoria, e app sempre libere.
- **Limite giornaliero totale** su tutti i dispositivi e **limite per singolo dispositivo**.
- **Orario di riposo** con giorni e categorie esentate.
- **Tempo extra** per oggi (+15, +30 o personalizzato), anche dalla schermata di blocco.
- **Statistiche interattive e storico permanente** (7, 30, 90 giorni e tutto): grafici leggibili con tocco/scrub, confronto con periodo precedente, ricerca per periodo, esportazione CSV/JSON e cancellazione manuale dietro PIN.
- **Widget** nella schermata iniziale con il tempo residuo per categoria.
- **Lingua italiano e inglese** automatica in base alle impostazioni del dispositivo (e pagina `/privacy` bilingue con `?lang=en` / `Accept-Language`).

## Privacy e sicurezza

- I dati vanno solo sul **tuo** server: nome app, categoria, minuti di utilizzo, ruolo e nome dispositivo. Niente contenuti dello schermo, niente posizione, niente dati di altri profili utente sul dispositivo.
- In modalità **Dispositivo del genitore** non viene richiesto alcun permesso di monitoraggio e non viene raccolto alcun dato d'uso locale.
- Comunicazione solo HTTPS; codici gruppo e token cifrati con Android Keystore (separati per gruppo) e salvati come hash sul server.
- PIN con protezione anti brute-force; recupero PIN tramite codice gruppo.
- Nessun AccessibilityService, nessun Device Admin: solo i permessi elencati sopra (e solo sui dispositivi controllati).
- Storico permanente degli aggregati giornalieri (pochi KB/giorno per categoria, dispositivo e app): resta sul **tuo** server e localmente finché non lo cancelli dall'app dietro PIN; esportabile in CSV/JSON.

## Limiti da conoscere

- Senza Device Owner/MDM non è a prova di manomissione totale: da un dispositivo controllato si possono revocare permessi o disinstallare l'app. Family Link e il PIN sono la rete di sicurezza.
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

Compilazione app e test JVM:

```bash
./android/scripts/run-unit-tests.sh
./android/scripts/build-manual.sh
```

Test server:

```bash
cd server
npm test
```

Il server espone `GET /health`, `GET /privacy` (IT/EN) e le API di configurazione/uso autenticate con token dispositivo; accesso solo con codice gruppo, nessuna email richiesta.

</details>

## Licenza

[MIT](LICENSE) — puoi usare, modificare e installare liberamente app e server.
