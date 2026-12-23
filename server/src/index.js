import { createAppServer } from './server.js';

const PORT = Number(process.env.PORT || 3000);
const HOST = process.env.HOST || '0.0.0.0';
const DATA_DIR = process.env.DATA_DIR || './data';

const { server } = createAppServer({ dataDir: DATA_DIR });

server.listen(PORT, HOST, () => {
  console.log(`Tempo Famiglia server in ascolto su http://${HOST}:${PORT} (DATA_DIR=${DATA_DIR})`);
});

function shutdown(signal) {
  console.log(`Ricevuto ${signal}, chiusura pulita...`);
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 5000).unref();
}

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));
