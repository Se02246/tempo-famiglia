import net from 'node:net';
import tls from 'node:tls';
import crypto from 'node:crypto';

function sanitizeHeaderValue(value) {
  return String(value || '').replace(/[\r\n]+/g, ' ').trim();
}

function encodeMimeHeader(text) {
  const clean = sanitizeHeaderValue(text);
  return /[^\x20-\x7E]/.test(clean)
    ? `=?UTF-8?B?${Buffer.from(clean, 'utf8').toString('base64')}?=`
    : clean;
}

function wrapBase64(b64) {
  return b64.replace(/(.{76})/g, '$1\r\n').trimEnd();
}

function readSmtpResponse(socket, state) {
  return new Promise((resolve, reject) => {
    const tryConsume = () => {
      const lines = state.buffer.split(/\r?\n/);
      // Ultima riga ancora incompleta
      state.buffer = lines.pop() ?? '';
      for (const line of lines) {
        if (!line) continue;
        state.lines.push(line);
        // Risposta SMTP terminata quando il 4° carattere è spazio (es. "250 OK") o riga di 3 cifre
        if (/^\d{3}( |$)/.test(line)) {
          const code = Number(line.slice(0, 3));
          const full = state.lines.join('\n');
          state.lines = [];
          cleanup();
          resolve({ code, message: full });
          return true;
        }
      }
      return false;
    };

    const onData = (chunk) => {
      state.buffer += chunk.toString('utf8');
      tryConsume();
    };
    const onError = (err) => {
      cleanup();
      reject(err);
    };
    const onClose = () => {
      cleanup();
      reject(new Error('Connessione SMTP chiusa inattesamente.'));
    };
    const cleanup = () => {
      socket.off('data', onData);
      socket.off('error', onError);
      socket.off('close', onClose);
    };

    socket.on('data', onData);
    socket.on('error', onError);
    socket.on('close', onClose);
    tryConsume();
  });
}

async function sendCommand(socket, state, command, expectedCodes) {
  if (command !== null) {
    socket.write(`${command}\r\n`);
  }
  const resp = await readSmtpResponse(socket, state);
  if (expectedCodes && !expectedCodes.includes(resp.code)) {
    throw new Error(`Errore SMTP (codice ${resp.code})`);
  }
  return resp;
}

export function buildOtpEmailMessage({ from, fromName, to, code, ttlMinutes = 10, purpose = 'login' }) {
  const safeFrom = sanitizeHeaderValue(from);
  const safeTo = sanitizeHeaderValue(to);
  const safeName = encodeMimeHeader(fromName || 'Tempo Famiglia');
  const isPinReset = purpose === 'pin-reset';
  const subject = encodeMimeHeader(
    isPinReset
      ? 'Codice per cambiare il PIN di Tempo Famiglia'
      : 'Il tuo codice Tempo Famiglia'
  );
  const msgId = `<${crypto.randomBytes(12).toString('hex')}@${safeFrom.split('@')[1] || 'tempofamiglia.local'}>`;
  const dateHeader = new Date().toUTCString();

  const plainBody = isPinReset
    ? [
        'Ciao,',
        '',
        `hai richiesto di cambiare il PIN genitore di Tempo Famiglia. Il tuo codice temporaneo è: ${code}`,
        '',
        `Il codice scade tra ${ttlMinutes} minuti ed è utilizzabile una sola volta.`,
        'Se non hai richiesto tu questa modifica, ignora questa email: il PIN attuale resterà invariato.',
        '',
        '— Tempo Famiglia',
      ].join('\r\n')
    : [
        'Ciao,',
        '',
        `il tuo codice di accesso per Tempo Famiglia è: ${code}`,
        '',
        `Il codice scade tra ${ttlMinutes} minuti ed è utilizzabile una sola volta.`,
        'Se non hai richiesto tu questo codice, ignora questa email.',
        '',
        '— Tempo Famiglia',
      ].join('\r\n');

  const bodyB64 = wrapBase64(Buffer.from(plainBody, 'utf8').toString('base64'));
  return [
    `From: ${safeName} <${safeFrom}>`,
    `To: <${safeTo}>`,
    `Subject: ${subject}`,
    `Date: ${dateHeader}`,
    `Message-ID: ${msgId}`,
    'MIME-Version: 1.0',
    'Content-Type: text/plain; charset=UTF-8',
    'Content-Transfer-Encoding: base64',
    '',
    bodyB64,
    '',
  ].join('\r\n');
}

/**
 * Client SMTP minimale senza dipendenze esterne (node:net + node:tls).
 * Legge la configurazione SOLO da variabili d'ambiente e non logga mai password o codici OTP.
 */
export function createSmtpMailer(env = process.env) {
  const host = sanitizeHeaderValue(env.SMTP_HOST);
  const secure = ['true', '1', 'yes'].includes(String(env.SMTP_SECURE || '').trim().toLowerCase());
  const port = Number(env.SMTP_PORT || (secure ? 465 : 587));
  const user = String(env.SMTP_USER || '').trim();
  const pass = String(env.SMTP_PASS || '');
  const from = sanitizeHeaderValue(env.MAIL_FROM);
  const fromName = sanitizeHeaderValue(env.MAIL_FROM_NAME || 'Tempo Famiglia');
  const timeoutMs = Number(env.SMTP_TIMEOUT_MS || 15_000);

  function isConfigured() {
    return Boolean(host && from && Number.isInteger(port) && port > 0 && port <= 65535);
  }

  async function sendOtpEmail({ to, code, ttlMinutes = 10, purpose = 'login' }) {
    if (!isConfigured()) {
      throw new Error('SMTP non configurato.');
    }
    const safeTo = sanitizeHeaderValue(to);
    const ehloHost = 'tempofamiglia.local';
    let socket;

    const connectPlainOrTls = () =>
      new Promise((resolve, reject) => {
        const s = secure
          ? tls.connect({ host, port, servername: host, rejectUnauthorized: true })
          : net.connect({ host, port });
        const timer = setTimeout(() => {
          s.destroy(new Error('Timeout connessione SMTP.'));
        }, timeoutMs);
        s.once(secure ? 'secureConnect' : 'connect', () => {
          clearTimeout(timer);
          resolve(s);
        });
        s.once('error', (err) => {
          clearTimeout(timer);
          reject(err);
        });
      });

    socket = await connectPlainOrTls();
    socket.setTimeout(timeoutMs, () => socket.destroy(new Error('Timeout SMTP.')));

    try {
      const state = { buffer: '', lines: [] };
      await sendCommand(socket, state, null, [220]);
      await sendCommand(socket, state, `EHLO ${ehloHost}`, [250]);

      if (!secure) {
        await sendCommand(socket, state, 'STARTTLS', [220]);
        socket = await new Promise((resolve, reject) => {
          const upgraded = tls.connect({
            socket,
            servername: host,
            rejectUnauthorized: true,
          });
          upgraded.once('secureConnect', () => resolve(upgraded));
          upgraded.once('error', reject);
        });
        socket.setTimeout(timeoutMs, () => socket.destroy(new Error('Timeout TLS SMTP.')));
        state.buffer = '';
        state.lines = [];
        await sendCommand(socket, state, `EHLO ${ehloHost}`, [250]);
      }

      if (user) {
        const authPayload = Buffer.from(`\0${user}\0${pass}`, 'utf8').toString('base64');
        try {
          await sendCommand(socket, state, `AUTH PLAIN ${authPayload}`, [235]);
        } catch {
          // Fallback AUTH LOGIN per server SMTP che non accettano AUTH PLAIN inline
          await sendCommand(socket, state, 'AUTH LOGIN', [334]);
          await sendCommand(socket, state, Buffer.from(user, 'utf8').toString('base64'), [334]);
          await sendCommand(socket, state, Buffer.from(pass, 'utf8').toString('base64'), [235]);
        }
      }

      await sendCommand(socket, state, `MAIL FROM:<${from}>`, [250]);
      await sendCommand(socket, state, `RCPT TO:<${safeTo}>`, [250, 251]);
      await sendCommand(socket, state, 'DATA', [354]);

      const raw = buildOtpEmailMessage({ from, fromName, to: safeTo, code, ttlMinutes, purpose });
      // Dot-stuffing RFC 5321
      const stuffed = raw.replace(/(^|\r\n)\./g, '$1..');
      await sendCommand(socket, state, `${stuffed}\r\n.`, [250]);
      try {
        await sendCommand(socket, state, 'QUIT', [221]);
      } catch {
        // Alcuni server chiudono subito dopo il 250
      }
    } finally {
      socket.end();
      socket.destroy();
    }
  }

  return { isConfigured, sendOtpEmail };
}
