/**
 * Serves the built Angular app and forwards /api and /actuator to the API gateway, so the whole application
 * is one address on your own computer:  http://localhost:4200
 *
 *   node scripts/serve-ui.mjs            (after:  cd frontend && npm install && npm run build)
 *
 * No dependencies. Listens on 127.0.0.1 only. Settings (environment variables, all optional):
 *   UI_PORT=4200   GATEWAY_URL=http://127.0.0.1:8080   UI_DIR=frontend/dist/job-automation-ui/browser
 */
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const port = Number(process.env.UI_PORT || 4200);
const gateway = new URL(process.env.GATEWAY_URL || 'http://127.0.0.1:8080');
const uiDir = path.resolve(process.env.UI_DIR || path.join(root, 'frontend', 'dist', 'job-automation-ui', 'browser'));
const proxied = ['/api/', '/actuator/'];

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json; charset=utf-8', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.jpg': 'image/jpeg', '.ico': 'image/x-icon', '.woff': 'font/woff', '.woff2': 'font/woff2',
  '.txt': 'text/plain; charset=utf-8', '.map': 'application/json',
};

if (!fs.existsSync(path.join(uiDir, 'index.html'))) {
  console.error(`The built screen was not found in ${uiDir}`);
  console.error('Build it first:  cd frontend  &&  npm install  &&  npm run build');
  process.exit(1);
}

function sendJson(res, status, body) {
  res.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
  res.end(JSON.stringify(body));
}

function proxy(req, res) {
  const headers = { ...req.headers, host: gateway.host };
  const upstream = http.request(
    { hostname: gateway.hostname, port: gateway.port || 80, method: req.method, path: req.url, headers },
    (up) => {
      res.writeHead(up.statusCode || 502, up.headers);
      up.pipe(res);
    },
  );
  upstream.setTimeout(120000, () => upstream.destroy(new Error('timeout')));
  upstream.on('error', () => {
    if (res.headersSent) return res.destroy();
    sendJson(res, 502, {
      code: 'GATEWAY_UNREACHABLE',
      message: 'The application server (API gateway on port ' + (gateway.port || 80) + ') is not running yet. Start the services and try again.',
    });
  });
  req.pipe(upstream);
}

function serveFile(res, file, immutable) {
  const type = MIME[path.extname(file).toLowerCase()] || 'application/octet-stream';
  const cache = immutable ? 'public, max-age=31536000, immutable' : 'no-cache';
  res.writeHead(200, { 'content-type': type, 'cache-control': cache, 'x-content-type-options': 'nosniff' });
  fs.createReadStream(file).on('error', () => res.destroy()).pipe(res);
}

const server = http.createServer((req, res) => {
  let pathname;
  try {
    pathname = decodeURIComponent(new URL(req.url, 'http://localhost').pathname);
  } catch {
    return sendJson(res, 400, { code: 'BAD_REQUEST', message: 'Bad address' });
  }

  if (proxied.some((p) => pathname.startsWith(p))) return proxy(req, res);

  if (req.method !== 'GET' && req.method !== 'HEAD') return sendJson(res, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Not allowed' });

  const requested = path.resolve(uiDir, '.' + path.sep + pathname);
  if (requested !== uiDir && !requested.startsWith(uiDir + path.sep)) return sendJson(res, 403, { code: 'FORBIDDEN', message: 'Not allowed' });

  fs.stat(requested, (err, stat) => {
    if (!err && stat.isFile()) return serveFile(res, requested, /-[A-Za-z0-9]{6,}\.(js|css|woff2?)$/.test(requested));
    if (path.extname(pathname)) return sendJson(res, 404, { code: 'NOT_FOUND', message: 'No such file' });
    serveFile(res, path.join(uiDir, 'index.html'), false);
  });
});

server.on('error', (e) => {
  if (e.code === 'EADDRINUSE') console.error(`Port ${port} is already in use. Is the screen already running? Close it, or set UI_PORT.`);
  else console.error(e.message);
  process.exit(1);
});

server.listen(port, '127.0.0.1', () => {
  console.log(`Job Automation screen:  http://localhost:${port}`);
  console.log(`Forwarding /api and /actuator to ${gateway.origin}`);
});
