import net from 'node:net';
import tls from 'node:tls';
import crypto from 'node:crypto';

const MAX_LOG_DETAIL_LENGTH = 240;

export class SmtpError extends Error {
  constructor(message, { phase = 'unknown', smtpCode = null, code = null } = {}) {
    super(message);
    this.name = 'SmtpError';
    this.phase = phase;
    this.smtpCode = Number.isInteger(smtpCode) ? smtpCode : null;
    if (code) {
      this.code = String(code);
    }
  }
}

function sanitizeHeaderValue(value) {
  return String(value || '').replace(/[\r\n]+/g, ' ').trim();
}

function extractEmailAddress(value) {
  const clean = sanitizeHeaderValue(value);
  const angleMatch = /<([^<>\s]+@[^<>\s]+)>/.exec(clean);
  if (angleMatch) {
    return angleMatch[1].trim();
  }
  return clean.replace(/[<>]/g, '').trim();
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

/**
 * Ripulisce un testo SMTP/errore rimuovendo segreti espliciti, payload AUTH,
 * indirizzi email completi e newline.
 */
export function sanitizeSmtpText(rawText, secrets = []) {
  let text = String(rawText ?? '')
    .replace(/\r?\n|\r/g, ' | ')
    .replace(/\s+/g, ' ')
    .trim();

  const uniqueSecrets = Array.from(
    new Set(
      (Array.isArray(secrets) ? secrets : [])
        .map((s) => String(s ?? ''))
        .filter((s) => s.length >= 4 || s.includes('@'))
    )
  ).sort((a, b) => b.length - a.length);

  for (const secret of uniqueSecrets) {
    text = text.split(secret).join('[redacted]');
  }

  text = text.replace(/\bAUTH\s+(?:PLAIN|LOGIN)\s+\S+/gi, 'AUTH [redacted]');
  text = text.replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+/g, '[redacted-email]');

  if (text.length > MAX_LOG_DETAIL_LENGTH) {
    return `${text.slice(0, MAX_LOG_DETAIL_LENGTH - 3)}...`;
  }
  return text;
}

export function formatSmtpErrorForLog(prefix, err, extraSecrets = []) {
  const phase = err?.phase || 'unknown';
  const smtpCode = Number.isInteger(err?.smtpCode) ? String(err.smtpCode) : 'none';
  const errCode = err?.code ? String(err.code) : '';
  const detail = sanitizeSmtpText(err?.message || String(err || 'errore sconosciuto'), extraSecrets);
  const errCodePart = errCode ? ` errCode=${errCode}` : '';
  return `${prefix} [phase=${phase} smtpCode=${smtpCode}${errCodePart}]: ${detail}`;
}

function safeDestroySocket(sock) {
  if (!sock) return;
  try {
    sock.setTimeout?.(0);
  } catch {
    // ignore
  }
  try {
    if (!sock.destroyed) {
      sock.on('error', () => {});
      sock.destroy();
    }
  } catch {
    // ignore
  }
}

function parseEhloCapabilities(resp) {
  const caps = new Set();
  const lines = Array.isArray(resp?.lines) ? resp.lines : [];
  for (const line of lines.slice(1)) {
    const match = /^250[- ]([A-Z0-9-]+)/i.exec(line.trim());
    if (match) {
      caps.add(match[1].toUpperCase());
    }
  }
  return caps;
}

function readSmtpResponse(socket, state, timeoutMs, commandToWrite = null) {
  return new Promise((resolve, reject) => {
    let settled = false;
    let timer = null;

    const cleanup = () => {
      if (timer) {
        clearTimeout(timer);
        timer = null;
      }
      socket.off('data', onData);
      socket.off('error', onError);
      socket.off('end', onEnd);
      socket.off('close', onClose);
    };

    const finishResolve = (value) => {
      if (settled) return;
      settled = true;
      cleanup();
      resolve(value);
    };

    const finishReject = (err) => {
      if (settled) return;
      settled = true;
      cleanup();
      reject(err);
    };

    const tryConsume = () => {
      while (!settled) {
        const idx = state.buffer.indexOf('\n');
        if (idx === -1) return false;
        let line = state.buffer.slice(0, idx);
        state.buffer = state.buffer.slice(idx + 1);
        if (line.endsWith('\r')) {
          line = line.slice(0, -1);
        }
        if (!line) continue;
        state.lines.push(line);
        // Risposta SMTP terminata quando il 4° carattere è spazio (es. "250 OK") o riga di 3 cifre
        if (/^\d{3}(?: |$)/.test(line)) {
          const code = Number(line.slice(0, 3));
          const lines = state.lines;
          state.lines = [];
          finishResolve({ code, lines, message: lines.join('\n') });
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
      finishReject(err);
    };

    const onEnd = () => {
      if (state.buffer.trim().length > 0) {
        state.buffer += '\n';
        tryConsume();
      }
      if (!settled) {
        finishReject(Object.assign(new Error('Connessione SMTP chiusa inattesamente.'), { code: 'ECONNRESET' }));
      }
    };

    const onClose = () => {
      if (!settled) {
        finishReject(Object.assign(new Error('Connessione SMTP chiusa inattesamente.'), { code: 'ECONNRESET' }));
      }
    };

    if (commandToWrite === null && tryConsume()) {
      return;
    }

    if (
      socket.destroyed ||
      socket.readableEnded ||
      !socket.readable ||
      (commandToWrite !== null && (socket.writableEnded || !socket.writable))
    ) {
      finishReject(Object.assign(new Error('Connessione SMTP già chiusa.'), { code: 'ECONNRESET' }));
      return;
    }

    timer = setTimeout(() => {
      const timeoutErr = Object.assign(new Error('Timeout SMTP.'), { code: 'ETIMEDOUT' });
      finishReject(timeoutErr);
      safeDestroySocket(socket);
    }, timeoutMs);
    timer.unref?.();

    socket.on('data', onData);
    socket.on('error', onError);
    socket.on('end', onEnd);
    socket.on('close', onClose);

    if (commandToWrite !== null) {
      try {
        socket.write(`${commandToWrite}\r\n`, (writeErr) => {
          if (writeErr) {
            finishReject(writeErr);
          }
        });
      } catch (writeErr) {
        finishReject(writeErr);
      }
    }
  });
}

export function buildOtpEmailMessage({ from, fromName, to, code, ttlMinutes = 10, purpose = 'login' }) {
  const safeFrom = extractEmailAddress(from);
  const safeTo = extractEmailAddress(to);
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
  const from = extractEmailAddress(env.MAIL_FROM);
  const fromName = sanitizeHeaderValue(env.MAIL_FROM_NAME || 'Tempo Famiglia');
  const rawTimeout = Number(env.SMTP_TIMEOUT_MS);
  const timeoutMs = Number.isFinite(rawTimeout) && rawTimeout > 0 ? rawTimeout : 15_000;

  function isConfigured() {
    return Boolean(host && from && Number.isInteger(port) && port > 0 && port <= 65535);
  }

  async function sendOtpEmail({ to, code, ttlMinutes = 10, purpose = 'login' }) {
    if (!isConfigured()) {
      throw new SmtpError('SMTP non configurato.', { phase: 'config' });
    }
    const safeTo = extractEmailAddress(to);
    const ehloHost = 'tempofamiglia.local';
    const userB64 = user ? Buffer.from(user, 'utf8').toString('base64') : '';
    const passB64 = pass ? Buffer.from(pass, 'utf8').toString('base64') : '';
    const authPayload = user ? Buffer.from(`\0${user}\0${pass}`, 'utf8').toString('base64') : '';
    const secrets = [pass, passB64, user, userB64, authPayload, from, safeTo, String(code || '')];

    const wrapError = (err, phase) => {
      if (err instanceof SmtpError) {
        return err;
      }
      const message = sanitizeSmtpText(err?.message || 'Errore SMTP.', secrets);
      return new SmtpError(message, { phase, smtpCode: null, code: err?.code || null });
    };

    const connectPlainOrTls = () =>
      new Promise((resolve, reject) => {
        let settled = false;
        let s;
        let timer = null;

        const cleanup = () => {
          if (timer) {
            clearTimeout(timer);
            timer = null;
          }
          if (s) {
            s.off(secure ? 'secureConnect' : 'connect', onReady);
            s.off('error', onError);
            s.off('close', onClose);
          }
        };

        const finishResolve = (sock) => {
          if (settled) return;
          settled = true;
          cleanup();
          resolve(sock);
        };

        const finishReject = (err) => {
          if (settled) return;
          settled = true;
          cleanup();
          safeDestroySocket(s);
          reject(wrapError(err, 'connect'));
        };

        const onReady = () => finishResolve(s);
        const onError = (err) => finishReject(err);
        const onClose = () => {
          finishReject(Object.assign(new Error('Connessione SMTP chiusa inattesamente.'), { code: 'ECONNRESET' }));
        };

        try {
          s = secure
            ? tls.connect({ host, port, servername: host, rejectUnauthorized: true })
            : net.connect({ host, port });
        } catch (err) {
          finishReject(err);
          return;
        }

        timer = setTimeout(() => {
          finishReject(Object.assign(new Error('Timeout connessione SMTP.'), { code: 'ETIMEDOUT' }));
        }, timeoutMs);
        timer.unref?.();

        s.once(secure ? 'secureConnect' : 'connect', onReady);
        s.once('error', onError);
        s.once('close', onClose);
      });

    const upgradeToStartTls = (rawSocket) =>
      new Promise((resolve, reject) => {
        let settled = false;
        let upgraded = null;
        let timer = null;

        const cleanup = () => {
          if (timer) {
            clearTimeout(timer);
            timer = null;
          }
          rawSocket.off('error', onRawError);
          rawSocket.off('close', onRawClose);
          if (upgraded) {
            upgraded.off('secureConnect', onSecureConnect);
            upgraded.off('error', onUpgradedError);
            upgraded.off('close', onUpgradedClose);
          }
        };

        const finishResolve = (sock) => {
          if (settled) return;
          settled = true;
          cleanup();
          resolve(sock);
        };

        const finishReject = (err) => {
          if (settled) return;
          settled = true;
          cleanup();
          safeDestroySocket(upgraded);
          safeDestroySocket(rawSocket);
          reject(wrapError(err, 'starttls'));
        };

        const onSecureConnect = () => finishResolve(upgraded);
        const onUpgradedError = (err) => finishReject(err);
        const onUpgradedClose = () => {
          finishReject(Object.assign(new Error('Connessione TLS SMTP chiusa durante STARTTLS.'), { code: 'ECONNRESET' }));
        };
        const onRawError = (err) => finishReject(err);
        const onRawClose = () => {
          finishReject(Object.assign(new Error('Socket TCP chiuso durante STARTTLS.'), { code: 'ECONNRESET' }));
        };

        rawSocket.setTimeout?.(0);
        rawSocket.on('error', onRawError);
        rawSocket.on('close', onRawClose);

        timer = setTimeout(() => {
          finishReject(Object.assign(new Error('Timeout TLS SMTP.'), { code: 'ETIMEDOUT' }));
        }, timeoutMs);
        timer.unref?.();

        try {
          upgraded = tls.connect({
            socket: rawSocket,
            servername: host,
            rejectUnauthorized: true,
          });
        } catch (err) {
          finishReject(err);
          return;
        }

        upgraded.once('secureConnect', onSecureConnect);
        upgraded.once('error', onUpgradedError);
        upgraded.once('close', onUpgradedClose);
      });

    const attachSessionError = (session, sock) => {
      const handler = (err) => {
        if (!session.lastSocketError) {
          session.lastSocketError = err;
        }
      };
      session.onSessionError = handler;
      sock.on('error', handler);
    };

    const detachSessionError = (session, sock) => {
      if (session?.onSessionError && sock) {
        sock.off('error', session.onSessionError);
      }
      if (session && session.socket === sock) {
        session.onSessionError = null;
      }
    };

    const closeSession = (session) => {
      if (!session) return;
      const sockets = [];
      if (session.socket) sockets.push(session.socket);
      if (session.rawSocket && session.rawSocket !== session.socket) {
        sockets.push(session.rawSocket);
      }
      for (const sock of sockets) {
        detachSessionError(session, sock);
        try {
          sock.setTimeout?.(0);
        } catch {
          // ignore
        }
        try {
          if (!sock.destroyed) {
            sock.on('error', () => {});
            sock.end?.();
            sock.destroy();
          }
        } catch {
          // ignore
        }
      }
      session.onSessionError = null;
    };

    const isSessionAlive = (session) => {
      const s = session?.socket;
      return Boolean(
        s &&
        !s.destroyed &&
        !s.readableEnded &&
        !s.writableEnded &&
        s.readable &&
        s.writable &&
        !session.lastSocketError
      );
    };

    const runCommand = async (session, phase, command, expectedCodes) => {
      if (session.lastSocketError) {
        throw wrapError(session.lastSocketError, phase);
      }
      let resp;
      try {
        resp = await readSmtpResponse(session.socket, session.state, timeoutMs, command);
      } catch (err) {
        throw wrapError(err, phase);
      }
      if (expectedCodes && !expectedCodes.includes(resp.code)) {
        const detail = sanitizeSmtpText(resp.message || `Errore SMTP (codice ${resp.code})`, secrets);
        throw new SmtpError(detail || `Errore SMTP (codice ${resp.code})`, {
          phase,
          smtpCode: resp.code,
        });
      }
      return resp;
    };

    const openSession = async () => {
      const rawSocket = await connectPlainOrTls();
      const session = {
        rawSocket,
        socket: rawSocket,
        state: { buffer: '', lines: [] },
        lastSocketError: null,
        onSessionError: null,
      };
      attachSessionError(session, rawSocket);

      try {
        await runCommand(session, 'greeting', null, [220]);
        const ehloResp = await runCommand(session, 'ehlo', `EHLO ${ehloHost}`, [250]);
        const ehloCaps = parseEhloCapabilities(ehloResp);

        if (!secure && ehloCaps.has('STARTTLS')) {
          await runCommand(session, 'starttls', 'STARTTLS', [220]);
          detachSessionError(session, session.rawSocket);
          const upgraded = await upgradeToStartTls(session.rawSocket);
          session.socket = upgraded;
          attachSessionError(session, upgraded);
          session.state.buffer = '';
          session.state.lines = [];
          await runCommand(session, 'ehlo', `EHLO ${ehloHost}`, [250]);
        }

        return session;
      } catch (err) {
        closeSession(session);
        throw err;
      }
    };

    let session = await openSession();
    try {
      if (user) {
        try {
          await runCommand(session, 'auth-plain', `AUTH PLAIN ${authPayload}`, [235]);
        } catch (plainErr) {
          if (!(plainErr instanceof SmtpError && Number.isInteger(plainErr.smtpCode))) {
            throw plainErr;
          }

          let needReconnect = !isSessionAlive(session);
          if (!needReconnect) {
            try {
              await runCommand(session, 'auth-login', 'RSET', [250, 503, 530]);
            } catch (rsetErr) {
              if (!(rsetErr instanceof SmtpError && Number.isInteger(rsetErr.smtpCode))) {
                needReconnect = true;
              }
            }
          }

          if (needReconnect) {
            closeSession(session);
            session = await openSession();
          }

          await runCommand(session, 'auth-login', 'AUTH LOGIN', [334]);
          await runCommand(session, 'auth-login', userB64, [334]);
          await runCommand(session, 'auth-login', passB64, [235]);
        }
      }

      await runCommand(session, 'mail-from', `MAIL FROM:<${from}>`, [250]);
      await runCommand(session, 'rcpt', `RCPT TO:<${safeTo}>`, [250, 251]);
      await runCommand(session, 'data', 'DATA', [354]);

      const raw = buildOtpEmailMessage({ from, fromName, to: safeTo, code, ttlMinutes, purpose });
      // Dot-stuffing RFC 5321
      const stuffed = raw.replace(/(^|\r\n)\./g, '$1..');
      await runCommand(session, 'data', `${stuffed}\r\n.`, [250]);
      try {
        await runCommand(session, 'quit', 'QUIT', [221]);
      } catch {
        // Alcuni server chiudono subito dopo il 250
      }
    } finally {
      closeSession(session);
    }
  }

  return { isConfigured, sendOtpEmail };
}
