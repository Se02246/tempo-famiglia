export const PRIVACY_LAST_UPDATED = '23 dicembre 2026';

export function renderPrivacyHtml() {
  return `<!DOCTYPE html>
<html lang="it">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Informativa sulla privacy — Tempo Famiglia</title>
  <style>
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
  </style>
</head>
<body>
  <main>
    <header>
      <h1>Informativa sulla privacy — Tempo Famiglia</h1>
      <p class="updated">Ultimo aggiornamento: ${PRIVACY_LAST_UPDATED}</p>
    </header>

    <section>
      <h2>1. Titolare del trattamento e architettura</h2>
      <p>
        Il titolare del trattamento è lo sviluppatore o gestore che ospita questa istanza del server
        <strong>Tempo Famiglia</strong>.
      </p>
      <p>
        L'app Android <strong>Tempo Famiglia</strong> si collega esclusivamente al server HTTPS scelto e
        verificato dall'utente (oppure funziona in modalità solo locale sul dispositivo).
        <strong>Nessun server centrale dello sviluppatore riceve dati</strong> dagli utenti.
      </p>
    </section>

    <section>
      <h2>2. Dati trattati sul server dell'utente</h2>
      <p>Quando la sincronizzazione è attiva, sul server ospitato dall'utente vengono memorizzati esclusivamente:</p>
      <ul>
        <li><strong>Codice famiglia:</strong> conservato <strong>solo come hash</strong> crittografico salato (HMAC-SHA256), mai in chiaro.</li>
        <li><strong>Dispositivo:</strong> identificativo pseudonimo del dispositivo e nome scelto dal genitore.</li>
        <li><strong>Utilizzo delle app:</strong> nomi pacchetto delle app (<code>packageName</code>), categoria assegnata e minuti di utilizzo per giorno.</li>
        <li><strong>Configurazione:</strong> limiti giornalieri, per categoria, per dispositivo, eventuali regolazioni e orario di riposo.</li>
        <li><strong>Stato dei permessi:</strong> indicatori booleani sui permessi essenziali attivi sul dispositivo.</li>
      </ul>
      <div class="callout">
        <p>
          <strong>Cosa non viene mai raccolto:</strong> nessun contenuto dello schermo, messaggi o cronologia di
          navigazione, nessuna posizione geografica, nessuna registrazione audio o video e nessun dato del
          profilo primario dei genitori.
        </p>
      </div>
    </section>

    <section>
      <h2>3. Dati memorizzati sul dispositivo</h2>
      <ul>
        <li><strong>PIN genitore:</strong> salvato solo come <strong>hash</strong> crittografico salato, mai in chiaro.</li>
        <li><strong>Token dispositivo e codice famiglia:</strong> cifrati localmente tramite <strong>Android Keystore</strong> (AES/GCM).</li>
        <li><strong>Registro locale dell'utilizzo:</strong> aggregati di utilizzo e configurazione necessari al funzionamento anche offline o in modalità locale.</li>
      </ul>
    </section>

    <section>
      <h2>4. Permessi Android e finalità</h2>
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
        il funzionamento del controllo parentale scelto dalla famiglia.
      </p>
    </section>

    <section>
      <h2>6. Conservazione e cancellazione dei dati</h2>
      <ul>
        <li><strong>Statistiche di utilizzo:</strong> conservate per <strong>90 giorni</strong>, dopodiché avviene la <strong>cancellazione automatica</strong> sia lato server sia lato locale.</li>
        <li><strong>Cancellazione famiglia e dispositivi:</strong> è possibile rimuovere un singolo dispositivo dall'app oppure richiedere la cancellazione dell'intera famiglia e dei relativi dispositivi al gestore del server.</li>
        <li><strong>Dati locali:</strong> la <strong>disinstallazione</strong> dell'app rimuove tutti i dati locali memorizzati sul dispositivo.</li>
      </ul>
    </section>

    <section>
      <h2>7. Contatti</h2>
      <div class="callout">
        <p>
          <strong>Email di contatto:</strong> <code>privacy@tuodominio.it</code>
        </p>
        <p>
          <em>Nota per chi ospita il server:</em> <code>privacy@tuodominio.it</code> è un indirizzo segnaposto
          da sostituire e personalizzare con il proprio recapito reale prima di pubblicare l'URL su Google Play Console.
        </p>
      </div>
    </section>

    <footer>
      <p>Tempo Famiglia — Informativa sulla privacy pubblica del server personale · Ultimo aggiornamento: ${PRIVACY_LAST_UPDATED}.</p>
    </footer>
  </main>
</body>
</html>
`;
}
