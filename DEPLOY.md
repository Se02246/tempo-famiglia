# DEPLOY — Server Tempo Famiglia (Docker / Coolify) e release Play Store

> [!IMPORTANT]
> Dalla **v1.8** l'app Android **non contiene più alcun server preconfigurato**. Ogni genitore inserisce e verifica direttamente in app il proprio server HTTPS di sincronizzazione (es. `https://tempo.tuodominio.it`).

## Prerequisiti
1. Repository GitHub dedicato (es. `tempo-famiglia`) contenente questa cartella. *(Gli APK/AAB in `dist/`, i dati in `server/data/`, `android/local.properties`, keystore/chiavi, file `.env` e log sono già esclusi da `.gitignore`.)*
2. Un record DNS `A` (o `CNAME`) per il tuo sottodominio (es. `tempo.tuodominio.it`) puntato al server su cui ospiti il container.
3. **Nessun server SMTP richiesto:** accesso e recupero PIN funzionano esclusivamente tramite **codice gruppo** (`TF-XXXX-XXXX-XXXX`).

---

## Configurazione del server personale in Coolify

1. In Coolify, apri il progetto desiderato (oppure crea un nuovo progetto `Tempo Famiglia` separato).
2. Clicca **+ New Resource → Public/Private Repository (GitHub)** e seleziona il repository di Tempo Famiglia.
3. Impostazioni di build:
   - **Build Pack:** `Dockerfile`
   - **Base Directory:** `/server`
   - **Dockerfile Location:** `/Dockerfile` (risolve `server/Dockerfile`)
   - **Port Exposes:** `3000`
   - Il container gira come utente non-root `node` (`node:24-alpine`, zero dipendenze npm esterne).
4. **Dominio HTTPS:**
   - Imposta il tuo dominio (es. `https://tempo.tuodominio.it`).
   - Lascia attivo Let's Encrypt automatico (HTTPS obbligatorio; l'app rifiuta `http://` tranne loopback per test locali).
5. **Volume persistente:**
   - Monta un volume persistente sul percorso interno **`/data`** (qui il server scrive atomicamente `state.json` con gruppi dispositivi, hash HMAC-SHA256 salati dei codici gruppo, hash SHA-256 dei token, dispositivi e totali).
6. **Health check:**
   - Path: `/health`
   - Port: `3000`
   - Risposta attesa: `200 OK` con:
     ```json
     {
       "ok": true,
       "status": "ok",
       "app": "tempo-famiglia",
       "version": "1.0.0",
       "timeZone": "Europe/Rome",
       "today": "YYYY-MM-DD",
       "serverTimeMs": 0
     }
     ```

### Avvio rapido con Docker (senza Coolify)

```bash
cd server
docker build -t tempo-famiglia-server .
docker run -d --name tempo-famiglia \
  -p 127.0.0.1:3000:3000 \
  -e PORT=3000 -e DATA_DIR=/data \
  -v tempo_famiglia_data:/data \
  --restart unless-stopped \
  tempo-famiglia-server
```

Metti poi davanti un reverse proxy HTTPS (es. Caddy, Nginx o Traefik) che inoltri `https://tempo.tuodominio.it` a `http://127.0.0.1:3000`.

---

## Variabili d'ambiente (SOLO runtime)

| Variabile | Valore | Obbligatoria | Note |
| --- | --- | --- | --- |
| `PORT` | `3000` | Sì | Porta HTTP interna |
| `DATA_DIR` | `/data` | Sì | Deve coincidere col volume persistente |

> [!IMPORTANT]
> Non sono necessarie variabili `SMTP_*` né `MAIL_FROM*`.  
> Non inserire segreti reali in file `.md`, nel codice, in `Dockerfile` o nei log.  
> Gli endpoint email (`POST /api/auth/request-code`, `verify-code`, `pin-reset/*`) restituiscono `410 Gone`. L'endpoint legacy `POST /api/families` restituisce `403`.  
> I gruppi già presenti in `/data/state.json` continuano a funzionare con i loro dispositivi/token esistenti (gli endpoint `/api/families/*` restano invariati per retrocompatibilità).

---

## Verifiche post-deploy

1. Controlla `GET https://tempo.tuodominio.it/health` → deve restituire `200` con `"ok": true`, `"app": "tempo-famiglia"` e `"version"`.
2. Controlla `GET https://tempo.tuodominio.it/privacy` → deve restituire `200` (`text/html; charset=utf-8`) con la privacy policy pubblica.
3. Verifica `POST https://tempo.tuodominio.it/api/families` → deve restituire `403`.
4. Verifica `POST https://tempo.tuodominio.it/api/auth/request-code` → deve restituire `410`.
5. Installa l'app **v1.14** sul primo dispositivo. Al primo avvio scegli il ruolo: **Dispositivo del figlio** (controllato, con permessi di monitoraggio) oppure **Dispositivo del genitore** (controllo remoto senza monitoraggio; richiede il server personale).
6. In onboarding inserisci `https://tempo.tuodominio.it`, premi **Verifica server** (esito atteso: `Server raggiungibile (tempo-famiglia v...)`), poi scegli **Crea un gruppo dispositivi** e conserva il codice gruppo `TF-XXXX-XXXX-XXXX` mostrato.
7. Sul secondo dispositivo (del figlio o del genitore) inserisci lo **stesso** indirizzo server, verifica `/health`, scegli **Collega con codice gruppo** e verifica la condivisione di categorie, limiti e minuti.
8. Verifica che sul **Dispositivo del genitore** non siano richiesti permessi di monitoraggio né avviato il servizio in primo piano, e che le modifiche fatte dal genitore si propaghino ai dispositivi del figlio.
9. Fai un riavvio/redeploy del container e verifica che i dati in `/data/state.json` persistano intatti.

---

## Build release e AAB firmato per Google Play Store

`android/app/build.gradle.kts` legge la configurazione di firma release **solo dall'esterno del repository** (nessuna chiave o password va mai committata).

### 1. Crea la keystore di upload FUORI dal repository

```bash
mkdir -p "$HOME/.android-keys"
keytool -genkeypair -v \
  -storetype PKCS12 \
  -keystore "$HOME/.android-keys/tempo-famiglia-upload.jks" \
  -alias tempo-famiglia-upload \
  -keyalg RSA -keysize 2048 -validity 10000
```

> Conserva una copia di backup sicura della keystore e delle password fuori dal repo.

### 2. Fornisci i parametri di firma a Gradle

**Opzione A — Variabili d'ambiente (consigliata in CI/CD):**

```bash
export TEMPO_RELEASE_STORE_FILE="$HOME/.android-keys/tempo-famiglia-upload.jks"
export TEMPO_RELEASE_STORE_PASSWORD="<password-store>"
export TEMPO_RELEASE_KEY_ALIAS="tempo-famiglia-upload"
export TEMPO_RELEASE_KEY_PASSWORD="<password-chiave>"
```

**Opzione B — `android/local.properties` (già in `.gitignore`, NON committare):**

```properties
release.storeFile=/percorso/assoluto/tempo-famiglia-upload.jks
release.storePassword=<password-store>
release.keyAlias=tempo-famiglia-upload
release.keyPassword=<password-chiave>
```

Le variabili d'ambiente hanno priorità su `android/local.properties`. Se i parametri mancano (o il file keystore non esiste), la build release resta non firmata senza errori di configurazione.

### 3. Genera l'App Bundle (`.aab`)

> [!IMPORTANT]
> Dalla **v1.9** il progetto usa **`compileSdk = 36` e `targetSdk = 36` (Android 16)**, come richiesto da Google Play Console. Assicurati di avere installato **Android SDK Platform 36 (`android-36`)** in Android Studio / SDK Manager. In `android/gradle.properties` è presente `android.suppressUnsupportedCompileSdk=36` per compilare con AGP 8.7.3 (opzionalmente si può aggiornare ad AGP 8.9.1+ e Gradle 8.11+).

```bash
cd android
gradle testDebugUnitTest bundleRelease
```

L'artifact firmato verrà generato in:
`android/app/build/outputs/bundle/release/app-release.aab`

### 4. Caricamento su Google Play Console

1. Crea l'app con package `it.mereu.tempofamiglia`.
2. Attiva **Play App Signing** (Google custodisce la chiave di distribuzione; la tua keystore resta la chiave di upload).
3. Carica `app-release.aab` in *Test interni* / *Produzione* (dalla v1.14: `versionCode 15`, `versionName 1.14`, **target API 36 / Android 16**).
4. Nella scheda dello store e nella guida utente indica chiaramente che per la sincronizzazione multi-dispositivo serve un server personale Tempo Famiglia HTTPS.
5. Come URL **Norme sulla privacy** in Google Play Console indica `https://<tuo-dominio>/privacy` (es. `https://tempo.tuodominio.it/privacy`), esposto direttamente dal server (`GET /privacy`, con contatto privacy `sebastianomereu02@gmail.com` configurato in [`server/src/privacy.js`](server/src/privacy.js)).
