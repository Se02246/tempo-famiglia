# DEPLOY — Server Tempo Famiglia su Coolify (Hetzner)

> [!WARNING]
> **Non ancora deployato.** Eseguire questa procedura solo dopo approvazione esplicita di Sebastiano e conferma del sottodominio definitivo (proposto: `https://tempo.ordermaster.it`). Tenere il servizio completamente separato da Order Master e Muse Catering.

## Prerequisiti
1. Repository GitHub dedicato (es. `tempo-famiglia`) contenente questa cartella. *(Gli APK in `dist/*.apk`, i dati in `server/data/`, i file `.env` e i log sono già esclusi da `.gitignore`.)*
2. Un record DNS `A` (o `CNAME`) per il sottodominio scelto (es. `tempo.ordermaster.it`) puntato all'IP del server Hetzner/Coolify.
3. **Nessun server SMTP richiesto:** dalla v1.7 l'accesso e il recupero PIN funzionano esclusivamente tramite **codice famiglia** (`TF-XXXX-XXXX-XXXX`).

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
   - Monta un volume persistente sul percorso interno **`/data`** (qui il server scrive atomicamente `state.json` con famiglie, hash HMAC-SHA256 salati dei codici famiglia, hash SHA-256 dei token, dispositivi e totali).
6. **Health check:**
   - Path: `/health`
   - Port: `3000`
   - Risposta attesa: `200 OK` con `{ "ok": true, "status": "ok", "timeZone": "Europe/Rome", ... }`.

---

## Variabili d'ambiente (SOLO runtime)

| Variabile | Valore | Obbligatoria | Note |
| --- | --- | --- | --- |
| `PORT` | `3000` | Sì | Porta HTTP interna |
| `DATA_DIR` | `/data` | Sì | Deve coincidere col volume persistente |

> [!IMPORTANT]
> Non sono più necessarie variabili `SMTP_*` né `MAIL_FROM*` (il server parte e funziona senza).  
> Non inserire segreti reali in file `.md`, nel codice, in `Dockerfile` o nei log.  
> Gli endpoint email (`POST /api/auth/request-code`, `verify-code`, `pin-reset/*`) restituiscono `410 Gone`. L'endpoint legacy `POST /api/families` restituisce `403`.  
> Le famiglie già presenti in `/data/state.json` (create in precedenza via email) continuano a funzionare senza migrazione con i loro dispositivi/token esistenti.

---

## Allineamento dominio nell'app Android

Se Sebastiano conferma un sottodominio diverso da `https://tempo.ordermaster.it`, aggiorna **solo una riga** in:
- [`android/app/src/main/java/it/mereu/tempofamiglia/data/ServerDefaults.kt`](android/app/src/main/java/it/mereu/tempofamiglia/data/ServerDefaults.kt)

Poi ricostruisci l'APK (Gradle o `android/scripts/build-manual.sh`).

---

## Verifiche post-deploy

1. Controlla `GET https://<tuo-sottodominio>/health` → deve restituire `200` con `"ok": true`.
2. Verifica `POST https://<tuo-sottodominio>/api/families` → deve restituire `403`.
3. Verifica `POST https://<tuo-sottodominio>/api/auth/request-code` → deve restituire `410`.
4. Installa l'APK **v1.7** **nel solo profilo secondario della bambina** sul primo dispositivo, scegli **Crea una nuova famiglia** e conserva il codice `TF-XXXX-XXXX-XXXX` mostrato.
5. Sul secondo dispositivo scegli **Collega con codice famiglia**, inserisci il codice (anche minuscolo o senza trattini) e verifica che i due dispositivi condividano lo stesso gruppo famiglia e la somma dei minuti.
6. Fai un redeploy/restart del container in Coolify e verifica che i dati in `/data/state.json` persistano intatti.
