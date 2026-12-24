export const PRIVACY_LAST_UPDATED_IT = '24 dicembre 2026';
export const PRIVACY_LAST_UPDATED_EN = 'December 24, 2026';
export const PRIVACY_LAST_UPDATED = PRIVACY_LAST_UPDATED_IT;

export function resolvePrivacyLang(url, acceptLanguageHeader = '') {
  const queryLang = url?.searchParams?.get('lang')?.trim().toLowerCase() || '';
  if (queryLang === 'en' || queryLang.startsWith('en-')) return 'en';
  if (queryLang === 'it' || queryLang.startsWith('it-')) return 'it';

  if (typeof acceptLanguageHeader === 'string' && acceptLanguageHeader.trim()) {
    let bestEn = -1;
    let bestIt = -1;
    const parts = acceptLanguageHeader.split(',');
    for (const part of parts) {
      const [rawTag, ...params] = part.trim().split(';');
      const tag = (rawTag || '').trim().toLowerCase();
      let q = 1;
      for (const p of params) {
        const m = /^q=([0-9.]+)$/i.exec(p.trim());
        if (m) {
          const parsed = Number(m[1]);
          if (Number.isFinite(parsed)) q = parsed;
        }
      }
      if (tag === 'en' || tag.startsWith('en-')) bestEn = Math.max(bestEn, q);
      if (tag === 'it' || tag.startsWith('it-')) bestIt = Math.max(bestIt, q);
    }
    if (bestEn > bestIt && bestEn > 0) return 'en';
  }
  return 'it';
}

const SHARED_STYLES = `
    :root {
      color-scheme: light dark;
      --bg: #f6f8fb;
      --card: #ffffff;
      --text: #1c2430;
      --muted: #526071;
      --border: #dce3ec;
      --accent: #1a73e8;
      --note-bg: #eef4ff;
      --note-border: #b8d0fb;
    }
    @media (prefers-color-scheme: dark) {
      :root {
        --bg: #0f141b;
        --card: #171e27;
        --text: #e6ecf2;
        --muted: #a6b2c2;
        --border: #2a3544;
        --accent: #6ea8fe;
        --note-bg: #18263b;
        --note-border: #2f4d7a;
      }
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: var(--bg);
      color: var(--text);
      line-height: 1.6;
      padding: 24px 16px 48px;
    }
    main {
      max-width: 780px;
      margin: 0 auto;
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 14px;
      padding: 28px 24px;
    }
    header {
      border-bottom: 1px solid var(--border);
      padding-bottom: 16px;
      margin-bottom: 24px;
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
    }
    h1 {
      margin: 0 0 6px;
      font-size: 1.65rem;
      line-height: 1.25;
      color: var(--accent);
    }
    .updated {
      margin: 0;
      font-size: 0.92rem;
      color: var(--muted);
    }
    .lang-switch {
      font-size: 0.9rem;
      color: var(--muted);
      white-space: nowrap;
    }
    .lang-switch a {
      color: var(--accent);
      text-decoration: none;
      font-weight: 600;
    }
    h2 {
      margin: 26px 0 10px;
      font-size: 1.15rem;
      line-height: 1.3;
    }
    p { margin: 0 0 12px; }
    ul {
      margin: 0 0 12px;
      padding-left: 22px;
    }
    li { margin-bottom: 6px; }
    a { color: var(--accent); }
    code {
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
      font-size: 0.92em;
      padding: 1px 5px;
      border-radius: 4px;
      border: 1px solid var(--border);
    }
    .callout {
      background: var(--note-bg);
      border: 1px solid var(--note-border);
      border-radius: 10px;
      padding: 14px 16px;
      margin: 14px 0;
    }
    .callout p:last-child { margin-bottom: 0; }
    footer {
      margin-top: 28px;
      padding-top: 16px;
      border-top: 1px solid var(--border);
      font-size: 0.9rem;
      color: var(--muted);
    }
`;

function renderItalianPrivacy() {
  return `<!DOCTYPE html>
<html lang="it">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Informativa sulla privacy — Tempo Famiglia</title>
  <style>${SHARED_STYLES}</style>
</head>
<body>
  <main>
    <header>
      <div>
        <h1>Informativa sulla privacy — Tempo Famiglia</h1>
        <p class="updated">Ultimo aggiornamento: ${PRIVACY_LAST_UPDATED_IT}</p>
      </div>
      <nav class="lang-switch" aria-label="Lingua">
        <strong>IT</strong> · <a href="?lang=en">EN</a>
      </nav>
    </header>

    <section>
      <h2>1. Titolare del trattamento e architettura</h2>
      <p>
        Il titolare del trattamento è lo sviluppatore o gestore che ospita questa istanza del server
        <strong>Tempo Famiglia</strong>.
      </p>
      <p>
        <strong>Tempo Famiglia</strong> offre limiti di tempo per categoria sincronizzati tra dispositivi,
        per te stesso o per tuo figlio. L'app Android si collega esclusivamente al server HTTPS scelto e
        verificato dall'utente (oppure funziona in modalità solo locale sul dispositivo).
        <strong>Nessun server centrale dello sviluppatore riceve dati</strong> dagli utenti.
      </p>
    </section>

    <section>
      <h2>2. Dati trattati sul server dell'utente</h2>
      <p>Quando la sincronizzazione è attiva, sul server ospitato dall'utente vengono memorizzati esclusivamente:</p>
      <ul>
        <li><strong>Codice gruppo:</strong> ogni gruppo dispositivi è separato e identificato da un codice conservato <strong>solo come hash</strong> crittografico salato (HMAC-SHA256), mai in chiaro.</li>
        <li><strong>Dispositivo:</strong> identificativo pseudonimo del dispositivo, ruolo scelto (dispositivo controllato o <strong>Dispositivo del genitore</strong>) e nome assegnato dall'utente.</li>
        <li><strong>Utilizzo delle app:</strong> nomi pacchetto delle app (<code>packageName</code>), categoria assegnata e minuti di utilizzo per giorno (raccolti solo sui dispositivi controllati).</li>
        <li><strong>Configurazione:</strong> categorie (di default illimitate e liberamente modificabili), limiti giornalieri, per categoria, per dispositivo, eventuali regolazioni e orario di riposo.</li>
        <li><strong>Stato dei permessi:</strong> indicatori booleani sui permessi essenziali attivi sui dispositivi controllati.</li>
      </ul>
      <div class="callout">
        <p>
          <strong>Cosa non viene mai raccolto:</strong> nessun contenuto dello schermo, messaggi o cronologia di
          navigazione, nessuna posizione geografica, nessuna registrazione audio o video e nessun dato di
          altri profili utente sul dispositivo.
        </p>
      </div>
    </section>

    <section>
      <h2>3. Modalità d'uso e dati memorizzati localmente</h2>
      <ul>
        <li><strong>Per me (dispositivo controllato):</strong> aiuta a limitare il proprio tempo schermo (es. social detox). Usa i permessi di monitoraggio localmente; il PIN è opzionale ma consigliato come attrito.</li>
        <li><strong>Dispositivo del minore (controllato):</strong> è il dispositivo (o profilo del minore) supervisionato. Utilizza i permessi di monitoraggio per contare il tempo e applicare i blocchi e richiede il PIN genitore.</li>
        <li><strong>Dispositivo del genitore (controllo remoto):</strong> può collegarsi a uno o più gruppi dispositivi sullo stesso server (o su server diversi). <strong>Non richiede permessi di monitoraggio</strong>, <strong>non avvia il servizio in primo piano</strong>, non effettua alcun conteggio e non applica blocchi sul dispositivo del genitore.</li>
        <li><strong>PIN locale:</strong> se impostato, salvato solo come <strong>hash</strong> crittografico salato (PBKDF2), mai in chiaro.</li>
        <li><strong>Token dispositivo e codice gruppo:</strong> cifrati localmente tramite <strong>Android Keystore</strong> (AES/GCM), separati per ogni gruppo gestito.</li>
      </ul>
    </section>

    <section>
      <h2>4. Permessi Android e finalità (solo dispositivi controllati)</h2>
      <p>I seguenti permessi vengono utilizzati esclusivamente sui dispositivi configurati in modalità controllata (<strong>Per me</strong> o <strong>Dispositivo del minore</strong>):</p>
      <ul>
        <li><strong>Statistiche di utilizzo:</strong> rilevare l'app in primo piano e contare i minuti per categoria.</li>
        <li><strong>Sovrapposizione:</strong> mostrare la schermata di blocco al raggiungimento dei limiti o in orario di riposo.</li>
        <li><strong>Notifiche:</strong> mostrare lo stato discreto del servizio attivo e gli avvisi sul tempo residuo.</li>
        <li><strong>Servizio in primo piano:</strong> garantire il conteggio continuo durante l'utilizzo del dispositivo.</li>
        <li><strong>Avvio automatico:</strong> riprendere il controllo automaticamente dopo il riavvio del dispositivo.</li>
        <li><strong>Batteria senza restrizioni:</strong> assicurare l'affidabilità del monitoraggio in background evitando sospensioni del sistema.</li>
      </ul>
    </section>

    <section>
      <h2>5. Pubblicità, analitica e condivisione</h2>
      <p>
        Tempo Famiglia non prevede <strong>nessuna pubblicità</strong>, <strong>nessuna analitica di terze parti</strong>
        e <strong>nessuna vendita o condivisione di dati</strong> con terzi. I dati sono utilizzati esclusivamente per
        il funzionamento dei limiti di tempo per categoria scelti dall'utente.
      </p>
    </section>

    <section>
      <h2>6. Conservazione e cancellazione dei dati</h2>
      <ul>
        <li><strong>Statistiche e storico permanente:</strong> gli aggregati giornalieri di utilizzo (categoria, dispositivo e app — pochi KB al giorno) restano conservati <strong>sul server dell'utente (e localmente sul dispositivo) senza scadenza automatica</strong> finché l'utente non li cancella manualmente dall'app dietro PIN. È sempre possibile esportare lo storico in formato <strong>CSV</strong> o <strong>JSON</strong>.</li>
        <li><strong>Cancellazione gruppo dispositivi:</strong> è possibile scollegare un singolo dispositivo o gruppo dall'app oppure richiedere la cancellazione dell'intero gruppo dispositivi e dei relativi dati al gestore del server.</li>
        <li><strong>Dati locali:</strong> la <strong>disinstallazione</strong> dell'app rimuove tutti i dati locali memorizzati sul dispositivo.</li>
      </ul>
    </section>

    <section>
      <h2>7. Contatti</h2>
      <div class="callout">
        <p>
          Per domande, segnalazioni o richieste relative alla privacy e alla cancellazione dei dati:
        </p>
        <p>
          <strong>Email di contatto:</strong> <a href="mailto:sebastianomereu02@gmail.com">sebastianomereu02@gmail.com</a>
        </p>
      </div>
    </section>

    <footer>
      <p>Tempo Famiglia — Informativa sulla privacy pubblica del server personale · Ultimo aggiornamento: ${PRIVACY_LAST_UPDATED_IT}.</p>
    </footer>
  </main>
</body>
</html>
`;
}

function renderEnglishPrivacy() {
  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Privacy Policy — Tempo Famiglia</title>
  <style>${SHARED_STYLES}</style>
</head>
<body>
  <main>
    <header>
      <div>
        <h1>Privacy Policy — Tempo Famiglia</h1>
        <p class="updated">Last updated: ${PRIVACY_LAST_UPDATED_EN}</p>
      </div>
      <nav class="lang-switch" aria-label="Language">
        <a href="?lang=it">IT</a> · <strong>EN</strong>
      </nav>
    </header>

    <section>
      <h2>1. Data controller and architecture</h2>
      <p>
        The data controller is the developer or administrator hosting this <strong>Tempo Famiglia</strong> server instance.
      </p>
      <p>
        <strong>Tempo Famiglia</strong> provides category time limits synced across devices, for yourself or for your child.
        The Android app connects exclusively to the HTTPS server chosen and verified by the user
        (or runs in local-only mode on the device).
        <strong>No central developer server receives user data</strong>.
      </p>
    </section>

    <section>
      <h2>2. Data processed on the user's server</h2>
      <p>When sync is enabled, only the following data is stored on the self-hosted server:</p>
      <ul>
        <li><strong>Group code:</strong> each device group is isolated and identified by a code stored <strong>only as a salted cryptographic hash</strong> (HMAC-SHA256), never in plaintext.</li>
        <li><strong>Device:</strong> pseudonymous device identifier, selected role (monitored device or <strong>Parent's device</strong>), and user-chosen device name.</li>
        <li><strong>App usage:</strong> app package names (<code>packageName</code>), assigned category, and minutes used per day (collected only on monitored devices).</li>
        <li><strong>Configuration:</strong> categories (unlimited by default and freely editable), daily limits, per-category limits, per-device limits, temporary adjustments, and downtime schedule.</li>
        <li><strong>Permission status:</strong> boolean flags indicating whether core permissions are active on monitored devices.</li>
      </ul>
      <div class="callout">
        <p>
          <strong>What is never collected:</strong> no screen contents, messages or browsing history, no geographic location,
          no audio or video recordings, and no data from other user profiles on the device.
        </p>
      </div>
    </section>

    <section>
      <h2>3. Usage modes and locally stored data</h2>
      <ul>
        <li><strong>For me (monitored device):</strong> helps manage your own screen time (e.g. social detox). Uses monitoring permissions locally; the PIN is optional but recommended as friction.</li>
        <li><strong>Child's device (monitored):</strong> the supervised device (or child profile). Uses monitoring permissions to track time and enforce blocks, and requires a parent PIN.</li>
        <li><strong>Parent's device (remote control):</strong> can connect to one or more device groups on the same or different servers. <strong>Requires no monitoring permissions</strong>, <strong>runs no foreground service</strong>, tracks no local usage, and applies no blocks on the parent's device.</li>
        <li><strong>Local PIN:</strong> when set, stored only as a salted cryptographic <strong>hash</strong> (PBKDF2), never in plaintext.</li>
        <li><strong>Device tokens and group codes:</strong> encrypted locally via <strong>Android Keystore</strong> (AES/GCM), stored separately for each managed group.</li>
      </ul>
    </section>

    <section>
      <h2>4. Android permissions and purpose (monitored devices only)</h2>
      <p>The following permissions are used exclusively when the device is configured in a monitored mode (<strong>For me</strong> or <strong>Child's device</strong>):</p>
      <ul>
        <li><strong>Usage access:</strong> detect the foreground app and count minutes used per category.</li>
        <li><strong>Display over other apps:</strong> show the blocking screen when limits are reached or during downtime.</li>
        <li><strong>Notifications:</strong> show the discreet active service notification and remaining time alerts.</li>
        <li><strong>Foreground service:</strong> ensure continuous tracking while the device is in use.</li>
        <li><strong>Run at startup:</strong> resume monitoring automatically after device reboot.</li>
        <li><strong>Unrestricted battery:</strong> keep background tracking reliable by preventing system suspension.</li>
      </ul>
    </section>

    <section>
      <h2>5. Advertising, analytics, and sharing</h2>
      <p>
        Tempo Famiglia contains <strong>no ads</strong>, <strong>no third-party analytics</strong>,
        and <strong>no sale or sharing of data</strong> with third parties. Data is used exclusively
        to provide the category time limits configured by the user.
      </p>
    </section>

    <section>
      <h2>6. Data retention and deletion</h2>
      <ul>
        <li><strong>Usage statistics and permanent history:</strong> daily usage aggregates (category, device, and app — a few KB per day) are stored <strong>permanently on the user's server (and locally on device) with no automatic expiration</strong> until manually deleted from the app behind the PIN. You can export your history at any time in <strong>CSV</strong> or <strong>JSON</strong> format.</li>
        <li><strong>Device group deletion:</strong> you can unlink individual devices or groups from the app, or request full deletion of a device group and its data from the server administrator.</li>
        <li><strong>Local data:</strong> <strong>uninstalling</strong> the app removes all local data stored on the device.</li>
      </ul>
    </section>

    <section>
      <h2>7. Contact</h2>
      <div class="callout">
        <p>
          For questions, reports, or requests regarding privacy and data deletion:
        </p>
        <p>
          <strong>Contact email:</strong> <a href="mailto:sebastianomereu02@gmail.com">sebastianomereu02@gmail.com</a>
        </p>
      </div>
    </section>

    <footer>
      <p>Tempo Famiglia — Public privacy policy for the self-hosted server · Last updated: ${PRIVACY_LAST_UPDATED_EN}.</p>
    </footer>
  </main>
</body>
</html>
`;
}

export function renderPrivacyHtml(lang = 'it') {
  return lang === 'en' ? renderEnglishPrivacy() : renderItalianPrivacy();
}
