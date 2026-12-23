import test from 'node:test';
import assert from 'node:assert/strict';
import net from 'node:net';
import { SmtpError, createSmtpMailer, formatSmtpErrorForLog } from '../src/mailer.js';

function startFakeSmtpServer(handleConnection) {
  const sockets = new Set();
  const server = net.createServer((socket) => {
    sockets.add(socket);
    socket.on('close', () => sockets.delete(socket));
    socket.on('error', () => {});
    handleConnection(socket);
  });

  return new Promise((resolve) => {
    server.listen(0, '127.0.0.1', () => {
      const addr = server.address();
      resolve({
        port: addr.port,
        close: () =>
          new Promise((res) => {
            for (const s of sockets) {
              s.destroy();
            }
            server.close(res);
          }),
      });
    });
  });
}

function attachLineReader(socket, onLine) {
  let buf = '';
  socket.on('data', (chunk) => {
    buf += chunk.toString('utf8');
    while (true) {
      const idx = buf.indexOf('\n');
      if (idx === -1) break;
      let line = buf.slice(0, idx);
      buf = buf.slice(idx + 1);
      if (line.endsWith('\r')) line = line.slice(0, -1);
      onLine(line);
    }
  });
}

function writeChunked(socket, text, chunkSize = 7) {
  let i = 0;
  const push = () => {
    if (socket.destroyed || i >= text.length) return;
    socket.write(text.slice(i, i + chunkSize));
    i += chunkSize;
    if (i < text.length) {
      setTimeout(push, 2);
    }
  };
  push();
}

function decodeBodyFromData(dataLines) {
  const sepIdx = dataLines.indexOf('');
  const bodyLines = sepIdx >= 0 ? dataLines.slice(sepIdx + 1) : dataLines;
  const b64 = bodyLines.join('');
  return Buffer.from(b64, 'base64').toString('utf8');
}

test('multiline greeting and EHLO without STARTTLS skips STARTTLS and delivers via AUTH PLAIN', async () => {
  const commands = [];
  const dataLines = [];
  const user = 'smtp-user';
  const pass = 'test-pass-12345';
  const expectedPlain = Buffer.from(`\0${user}\0${pass}`, 'utf8').toString('base64');

  const fake = await startFakeSmtpServer((socket) => {
    let inData = false;
    writeChunked(socket, '220-fake.smtp.local ESMTP line 1\r\n220 fake.smtp.local Ready\r\n', 9);

    attachLineReader(socket, (line) => {
      if (inData) {
        if (line === '.') {
          inData = false;
          socket.write('250 2.0.0 Queued\r\n');
          return;
        }
        dataLines.push(line.startsWith('..') ? line.slice(1) : line);
        return;
      }

      commands.push(line);
      if (line.startsWith('EHLO ')) {
        writeChunked(socket, '250-fake.smtp.local\r\n250-AUTH PLAIN LOGIN\r\n250 8BITMIME\r\n', 8);
      } else if (line.startsWith('AUTH PLAIN ')) {
        const token = line.slice('AUTH PLAIN '.length);
        assert.equal(token, expectedPlain);
        socket.write('235 2.7.0 Accepted\r\n');
      } else if (line.startsWith('MAIL FROM:') || line.startsWith('RCPT TO:')) {
        socket.write('250 OK\r\n');
      } else if (line === 'DATA') {
        inData = true;
        socket.write('354 Go ahead\r\n');
      } else if (line === 'QUIT') {
        socket.write('221 Bye\r\n');
        socket.end();
      } else {
        socket.write('500 Unknown\r\n');
      }
    });
  });

  try {
    const mailer = createSmtpMailer({
      SMTP_HOST: '127.0.0.1',
      SMTP_PORT: String(fake.port),
      SMTP_SECURE: 'false',
      SMTP_USER: user,
      SMTP_PASS: pass,
      MAIL_FROM: 'Tempo Famiglia <mittente@esempio.it>',
      SMTP_TIMEOUT_MS: '2000',
    });

    await mailer.sendOtpEmail({ to: 'genitore@esempio.it', code: '482910', ttlMinutes: 10 });

    assert.equal(commands.includes('STARTTLS'), false, 'STARTTLS must not be sent when not advertised');
    assert.ok(commands.includes('MAIL FROM:<mittente@esempio.it>'));
    assert.ok(commands.includes('RCPT TO:<genitore@esempio.it>'));
    const decodedBody = decodeBodyFromData(dataLines);
    assert.match(decodedBody, /482910/);
  } finally {
    await fake.close();
  }
});

test('AUTH PLAIN 535 falls back to RSET + AUTH LOGIN on same connection', async () => {
  let connections = 0;
  const commands = [];
  const user = 'login-user';
  const pass = 'login-pass-9876';
  const userB64 = Buffer.from(user, 'utf8').toString('base64');
  const passB64 = Buffer.from(pass, 'utf8').toString('base64');

  const fake = await startFakeSmtpServer((socket) => {
    connections += 1;
    let authStep = 0;
    let inData = false;
    socket.write('220 fake.smtp.local Ready\r\n');

    attachLineReader(socket, (line) => {
      if (inData) {
        if (line === '.') {
          inData = false;
          socket.write('250 OK\r\n');
        }
        return;
      }

      if (authStep === 1) {
        assert.equal(line, userB64);
        authStep = 2;
        socket.write('334 UGFzc3dvcmQ6\r\n');
        return;
      }
      if (authStep === 2) {
        assert.equal(line, passB64);
        authStep = 0;
        socket.write('235 2.7.0 Authenticated\r\n');
        return;
      }

      commands.push(line);
      if (line.startsWith('EHLO ')) {
        socket.write('250-fake.smtp.local\r\n250 AUTH PLAIN LOGIN\r\n');
      } else if (line.startsWith('AUTH PLAIN ')) {
        socket.write('535 5.7.8 PLAIN not allowed\r\n');
      } else if (line === 'RSET') {
        socket.write('250 2.0.0 Flushed\r\n');
      } else if (line === 'AUTH LOGIN') {
        authStep = 1;
        socket.write('334 VXNlcm5hbWU6\r\n');
      } else if (line.startsWith('MAIL FROM:') || line.startsWith('RCPT TO:')) {
        socket.write('250 OK\r\n');
      } else if (line === 'DATA') {
        inData = true;
        socket.write('354 End with dot\r\n');
      } else if (line === 'QUIT') {
        socket.write('221 Bye\r\n');
        socket.end();
      } else {
        socket.write('500 Unexpected\r\n');
      }
    });
  });

  try {
    const mailer = createSmtpMailer({
      SMTP_HOST: '127.0.0.1',
      SMTP_PORT: String(fake.port),
      SMTP_SECURE: 'false',
      SMTP_USER: user,
      SMTP_PASS: pass,
      MAIL_FROM: 'noreply@esempio.it',
      SMTP_TIMEOUT_MS: '2000',
    });

    await mailer.sendOtpEmail({ to: 'genitore@esempio.it', code: '123456' });

    assert.equal(connections, 1);
    assert.ok(commands.includes('RSET'));
    assert.ok(commands.includes('AUTH LOGIN'));
  } finally {
    await fake.close();
  }
});

test('AUTH PLAIN 535 followed by server disconnect reconnects and succeeds with AUTH LOGIN', async () => {
  let connections = 0;
  const user = 'reconnect-user';
  const pass = 'reconnect-pass-555';
  const userB64 = Buffer.from(user, 'utf8').toString('base64');
  const passB64 = Buffer.from(pass, 'utf8').toString('base64');

  const fake = await startFakeSmtpServer((socket) => {
    connections += 1;
    const connNum = connections;
    let authStep = 0;
    let inData = false;
    socket.write('220 fake.smtp.local Ready\r\n');

    attachLineReader(socket, (line) => {
      if (inData) {
        if (line === '.') {
          inData = false;
          socket.write('250 OK\r\n');
        }
        return;
      }

      if (authStep === 1) {
        assert.equal(line, userB64);
        authStep = 2;
        socket.write('334 UGFzc3dvcmQ6\r\n');
        return;
      }
      if (authStep === 2) {
        assert.equal(line, passB64);
        authStep = 0;
        socket.write('235 OK\r\n');
        return;
      }

      if (line.startsWith('EHLO ')) {
        socket.write('250-fake.smtp.local\r\n250 AUTH PLAIN LOGIN\r\n');
      } else if (line.startsWith('AUTH PLAIN ')) {
        if (connNum === 1) {
          socket.write('535 Rejected PLAIN\r\n');
          socket.end();
        } else {
          socket.write('535 Still rejected PLAIN\r\n');
        }
      } else if (line === 'RSET') {
        socket.write('250 OK\r\n');
      } else if (line === 'AUTH LOGIN') {
        authStep = 1;
        socket.write('334 VXNlcm5hbWU6\r\n');
      } else if (line.startsWith('MAIL FROM:') || line.startsWith('RCPT TO:')) {
        socket.write('250 OK\r\n');
      } else if (line === 'DATA') {
        inData = true;
        socket.write('354 Start\r\n');
      } else if (line === 'QUIT') {
        socket.write('221 Bye\r\n');
        socket.end();
      } else {
        socket.write('500 Unexpected\r\n');
      }
    });
  });

  try {
    const mailer = createSmtpMailer({
      SMTP_HOST: '127.0.0.1',
      SMTP_PORT: String(fake.port),
      SMTP_SECURE: 'false',
      SMTP_USER: user,
      SMTP_PASS: pass,
      MAIL_FROM: 'noreply@esempio.it',
      SMTP_TIMEOUT_MS: '2000',
    });

    await mailer.sendOtpEmail({ to: 'genitore@esempio.it', code: '654321' });
    assert.equal(connections, 2);
  } finally {
    await fake.close();
  }
});

test('both AUTH PLAIN and AUTH LOGIN rejected with 535 throws SmtpError without leaking secrets', async () => {
  const user = 'secret-account@esempio.it';
  const pass = 'SuperSecretPass!99';
  const otp = '739184';
  const recipient = 'famiglia.rossi@esempio.it';
  const passB64 = Buffer.from(pass, 'utf8').toString('base64');
  const authPayload = Buffer.from(`\0${user}\0${pass}`, 'utf8').toString('base64');

  const fake = await startFakeSmtpServer((socket) => {
    let authStep = 0;
    socket.write('220 fake.smtp.local Ready\r\n');

    attachLineReader(socket, (line) => {
      if (authStep === 1) {
        authStep = 2;
        socket.write('334 UGFzc3dvcmQ6\r\n');
        return;
      }
      if (authStep === 2) {
        authStep = 0;
        socket.write(`535 5.7.8 Bad credentials for ${user} (${pass}) AUTH PLAIN ${authPayload}\r\n`);
        return;
      }

      if (line.startsWith('EHLO ')) {
        socket.write('250-fake.smtp.local\r\n250 AUTH PLAIN LOGIN\r\n');
      } else if (line.startsWith('AUTH PLAIN ')) {
        socket.write('535 5.7.8 PLAIN rejected\r\n');
      } else if (line === 'RSET') {
        socket.write('250 OK\r\n');
      } else if (line === 'AUTH LOGIN') {
        authStep = 1;
        socket.write('334 VXNlcm5hbWU6\r\n');
      } else {
        socket.write('500 Unexpected\r\n');
      }
    });
  });

  try {
    const mailer = createSmtpMailer({
      SMTP_HOST: '127.0.0.1',
      SMTP_PORT: String(fake.port),
      SMTP_SECURE: 'false',
      SMTP_USER: user,
      SMTP_PASS: pass,
      MAIL_FROM: 'Tempo <noreply@esempio.it>',
      SMTP_TIMEOUT_MS: '2000',
    });

    let caught = null;
    try {
      await mailer.sendOtpEmail({ to: recipient, code: otp });
    } catch (err) {
      caught = err;
    }

    assert.ok(caught instanceof SmtpError);
    assert.equal(caught.phase, 'auth-login');
    assert.equal(caught.smtpCode, 535);

    const logLine = formatSmtpErrorForLog('[auth] fail', caught, [recipient, otp]);
    for (const haystack of [caught.message, logLine]) {
      assert.equal(haystack.includes(pass), false, 'Must not leak password');
      assert.equal(haystack.includes(passB64), false, 'Must not leak base64 password');
      assert.equal(haystack.includes(authPayload), false, 'Must not leak AUTH payload');
      assert.equal(haystack.includes(user), false, 'Must not leak SMTP user email');
      assert.equal(haystack.includes(recipient), false, 'Must not leak recipient email');
      assert.equal(haystack.includes(otp), false, 'Must not leak OTP code');
    }
    assert.match(logLine, /phase=auth-login/);
    assert.match(logLine, /smtpCode=535/);
  } finally {
    await fake.close();
  }
});

test('STARTTLS stall times out cleanly with phase=starttls and code=ETIMEDOUT', async () => {
  const fake = await startFakeSmtpServer((socket) => {
    socket.write('220 fake.smtp.local Ready\r\n');
    attachLineReader(socket, (line) => {
      if (line.startsWith('EHLO ')) {
        socket.write('250-fake.smtp.local\r\n250 STARTTLS\r\n');
      } else if (line === 'STARTTLS') {
        socket.write('220 Ready to start TLS\r\n');
        // Deliberately stall TLS handshake
      }
    });
  });

  try {
    const mailer = createSmtpMailer({
      SMTP_HOST: '127.0.0.1',
      SMTP_PORT: String(fake.port),
      SMTP_SECURE: 'false',
      MAIL_FROM: 'noreply@esempio.it',
      SMTP_TIMEOUT_MS: '200',
    });

    const startedAt = Date.now();
    let caught = null;
    try {
      await mailer.sendOtpEmail({ to: 'genitore@esempio.it', code: '111222' });
    } catch (err) {
      caught = err;
    }
    const elapsedMs = Date.now() - startedAt;

    assert.ok(caught instanceof SmtpError);
    assert.equal(caught.phase, 'starttls');
    assert.equal(caught.code, 'ETIMEDOUT');
    assert.ok(elapsedMs < 1500, `Expected quick timeout, took ${elapsedMs}ms`);
  } finally {
    await fake.close();
  }
});

test('STARTTLS socket close immediately rejects with phase=starttls without hanging', async () => {
  const fake = await startFakeSmtpServer((socket) => {
    socket.write('220 fake.smtp.local Ready\r\n');
    attachLineReader(socket, (line) => {
      if (line.startsWith('EHLO ')) {
        socket.write('250-fake.smtp.local\r\n250 STARTTLS\r\n');
      } else if (line === 'STARTTLS') {
        socket.write('220 Ready to start TLS\r\n');
        setTimeout(() => socket.destroy(), 10);
      }
    });
  });

  try {
    const mailer = createSmtpMailer({
      SMTP_HOST: '127.0.0.1',
      SMTP_PORT: String(fake.port),
      SMTP_SECURE: 'false',
      MAIL_FROM: 'noreply@esempio.it',
      SMTP_TIMEOUT_MS: '2000',
    });

    const startedAt = Date.now();
    let caught = null;
    try {
      await mailer.sendOtpEmail({ to: 'genitore@esempio.it', code: '333444' });
    } catch (err) {
      caught = err;
    }
    const elapsedMs = Date.now() - startedAt;

    assert.ok(caught instanceof SmtpError);
    assert.equal(caught.phase, 'starttls');
    assert.equal(caught.smtpCode, null);
    assert.ok(elapsedMs < 1000, `Expected immediate rejection, took ${elapsedMs}ms`);
  } finally {
    await fake.close();
  }
});
