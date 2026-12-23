# DEPLOY — Server Tempo Famiglia su Coolify (Hetzner)

> [!WARNING]
> **Non ancora deployato.** Eseguire questa procedura solo dopo approvazione esplicita di Sebastiano e conferma del sottodominio definitivo (proposto: `https://tempo.ordermaster.it`). Tenere il servizio completamente separato da Order Master e Muse Catering.

## Prerequisiti
1. Repository GitHub dedicato (es. `tempo-famiglia`) contenente questa cartella. *(Gli APK in `dist/*.apk`, i dati in `server/data/`, i file `.env` e i log sono già esclusi da `.gitignore`.)*
2. Un record DNS `A` (o `CNAME`) per il sottodominio scelto (es. `tempo.ordermaster.it`) puntato all'IP del server Hetzner/Coolify.
3. Un account/server **SMTP** valido per l'invio dei codici di accesso email a 6 cifre (es. Brevo, Resend SMTP, Postmark, Google Workspace/Gmail app password o mailbox dedicata).

---

## Configurazione del servizio in Coolify

1. In Coolify, apri il progetto desiderato (oppure crea un nuovo progetto `Tempo Famiglia` separato).
2. Clicca **+ New Resource → Public/Private Repository (GitHub)** e seleziona il repository di Tempo Famiglia.
3. Impostazioni di build:
   - **Build Pack:** `Dockerfile`
   - **Base Directory:** `/server`
   - **Dockerfile Location:** `/Dockerfile` (risolve `server/Dockerfile`)
   - **Port Exposes:** `3000`
   - Il container gira già come utente non-root `node` (`node:24-alpine`, zero dipendenze npm esterne).
4. **Dominio HTTPS:**
   - Imposta `https://tempo.ordermaster.it` (oppure il sottodominio confermato da Sebastiano).
   - Lascia attivo Let's Encrypt automatico di Coolify (forza HTTPS).
5. **Volume persistente:**
   - Monta un volume persistente sul percorso interno **`/data`** (qui il server scrive atomicamente `state.json` con famiglie, hash SHA-256 dei token, hash salati degli OTP, dispositivi e totali).
6. **Health check:**
   - Path: `/health`
   - Port: `3000`
   - Risposta attesa: `200 OK` con `{ "ok": true, "status": "ok", "timeZone": "Europe/Rome", ... }`.

---

## Variabili d'ambiente (SOLO runtime, mai in build, mai nel repo)

Configura queste variabili nella sezione **Environment Variables** di Coolify come variabili **runtime** (non build args):

| Variabile | Valore | Obbligatoria | Note |
| --- | --- | --- | --- |
| `PORT` | `3000` | Sì | Porta HTTP interna |
| `DATA_DIR` | `/data` | Sì | Deve coincidere col volume persistente |
| `SMTP_HOST` | `<host-smtp>` | Sì | Es. `smtp.provider.it` |
| `SMTP_PORT` | `587` (oppure `465`) | Sì | `465` con TLS implicito, `587` con STARTTLS |
| `SMTP_SECURE` | `false` (su `587`) / `true` (su `465`) | Sì | `true` = TLS implicito; `false` = STARTTLS |
| `SMTP_USER` | `<utente-smtp>` | Sì (se richiesto dal provider) | Segreta — non committare |
| `SMTP_PASS` | `<password-smtp>` | Sì (se richiesto dal provider) | Segreta — non committare |
| `MAIL_FROM` | `<mittente@tuodominio.it>` | Sì | Indirizzo verificato sul provider SMTP |
| `MAIL_FROM_NAME` | `Tempo Famiglia` | No | Nome visualizzato nell'email |

> [!IMPORTANT]
> Non inserire credenziali reali in file `.md`, nel codice, in `Dockerfile` o nei log. Configurale solo nella UI di Coolify.  
> La creazione anonima tramite `POST /api/families` è **disabilitata permanentemente** (`403`) anche se `ALLOW_NEW_FAMILIES=1` fosse impostata.  
> Le stesse variabili `SMTP_*` e `MAIL_FROM*` alimentano sia l'accesso email (`login`) sia il recupero PIN dimenticato (`pin-reset`, oggetto *"Codice per cambiare il PIN di Tempo Famiglia"*), con codici isolati per scopo.

---

## Allineamento dominio nell'app Android

Se Sebastiano conferma un sottodominio diverso da `https://tempo.ordermaster.it`, aggiorna **solo una riga** in:
- [`android/app/src/main/java/it/mereu/tempofamiglia/data/ServerDefaults.kt`](android/app/src/main/java/it/mereu/tempofamiglia/data/ServerDefaults.kt)

Poi ricostruisci l'APK (Gradle o `android/scripts/build-manual.sh`).

---

## Verifiche post-deploy

1. Controlla `GET https://<tuo-sottodominio>/health` → deve restituire `200` con `"ok": true`.
2. Verifica `POST https://<tuo-sottodominio>/api/families` → deve restituire `403`.
3. Installa l'APK v1.5 **nel solo profilo secondario della bambina** sul primo dispositivo, inserisci email del genitore → verifica arrivo email reale *"Il tuo codice Tempo Famiglia"* → inserisci codice a 6 cifre.
4. Ripeti lo stesso accesso email sul secondo dispositivo e verifica che i due dispositivi condividano lo stesso gruppo famiglia e la somma dei minuti.
5. Fai un redeploy/restart del container in Coolify e verifica che i dati in `/data/state.json` persistano intatti.
