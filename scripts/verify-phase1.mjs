#!/usr/bin/env node
/**
 * Phase 1 end-to-end verification (platform: gateway, registry, messaging, logging). Real checks against the
 * RUNNING system. Since Phase 2 the gateway requires a login, so the first check signs in.
 *
 *   node scripts/verify-phase1.mjs        (exit code 0 = all passed)
 */
import { existsSync } from 'node:fs';
import path from 'node:path';
import {
  EUREKA, GATEWAY, LOG_DIR, assert, check, http, login, rabbit, readLogLines, report, session, sleep, uid, waitFor,
} from './lib/verify-common.mjs';

const SKELETON = `${GATEWAY}/api/v1/skeleton`;
const MAIN_QUEUE = 'skeleton.skeleton-pinged';
const DLQ = 'skeleton.skeleton-pinged.dlq';

async function queueDepth(name) {
  const r = await rabbit(`/queues/%2F/${encodeURIComponent(name)}`);
  assert(r.status === 200, `queue ${name}: HTTP ${r.status}`);
  return r.json.messages;
}

await check('RabbitMQ: exchanges, queues, dead-letter wiring and bindings exist', async () => {
  const ex = await rabbit('/exchanges/%2F');
  assert(ex.status === 200, `management API HTTP ${ex.status} (wrong RABBITMQ_USER/PASSWORD or broker down?)`);
  assert(ex.json.find((e) => e.name === 'jobsearch.events')?.type === 'topic', 'topic exchange jobsearch.events missing');
  assert(ex.json.find((e) => e.name === 'jobsearch.dlx')?.type === 'direct', 'direct exchange jobsearch.dlx missing');
  const queues = (await rabbit('/queues/%2F')).json;
  const main = queues.find((q) => q.name === MAIN_QUEUE);
  assert(main, `queue ${MAIN_QUEUE} missing`);
  assert(main.arguments['x-dead-letter-exchange'] === 'jobsearch.dlx', 'main queue has no dead-letter exchange');
  assert(queues.some((q) => q.name === DLQ), `queue ${DLQ} missing`);
  const bindings = (await rabbit('/bindings/%2F')).json;
  assert(bindings.some((b) => b.source === 'jobsearch.events' && b.destination === MAIN_QUEUE && b.routing_key === 'skeleton.pinged'), 'event binding missing');
  assert(bindings.some((b) => b.source === 'jobsearch.dlx' && b.destination === DLQ), 'dead-letter binding missing');
  return 'jobsearch.events (topic), jobsearch.dlx (direct), main queue + DLQ + 2 bindings';
});

await check('Eureka: gateway, user-profile and skeleton are registered and UP', async () => {
  const r = await http(`${EUREKA}/eureka/apps`, { headers: { Accept: 'application/json' }, auth: false });
  assert(r.status === 200, `Eureka HTTP ${r.status}`);
  const apps = [].concat(r.json.applications.application ?? []);
  const states = Object.fromEntries(apps.map((a) => [a.name, [].concat(a.instance).map((i) => i.status).join(',')]));
  for (const name of ['API-GATEWAY', 'SKELETON-SERVICE', 'USER-PROFILE-SERVICE']) {
    assert(states[name] === 'UP', `${name} is ${states[name] ?? 'not registered'}`);
  }
  return JSON.stringify(states);
});

await check('Gateway: actuator health is UP without a token (what the Angular dashboard polls)', async () => {
  const r = await http(`${GATEWAY}/actuator/health`, { auth: false });
  assert(r.status === 200 && r.json?.status === 'UP', `HTTP ${r.status} ${r.text.slice(0, 80)}`);
});

await check('Sign in through the gateway (needed for every protected call below)', async () => {
  const r = await login();
  assert(r.tokenType === 'Bearer' && r.accessToken.split('.').length === 3, 'no JWT returned');
  return `token valid ${r.expiresIn}s`;
});

await check('Gateway routes to the service; correlation id is kept and returned exactly once', async () => {
  const id = uid();
  const r = await http(`${SKELETON}/ping`, { headers: { 'X-Correlation-Id': id } });
  assert(r.status === 200, `HTTP ${r.status}`);
  const header = r.headers.get('x-correlation-id');
  assert(header === id, `response header was "${header}" (duplicated or replaced)`);
  assert(r.json.correlationId === id, 'service did not receive the same correlation id');
  return `id ${id}`;
});

await check('Gateway generates a correlation id when none is sent', async () => {
  const r = await http(`${SKELETON}/ping`);
  assert(/^[0-9a-f-]{36}$/.test(r.headers.get('x-correlation-id') ?? ''), 'no generated correlation id on the response');
});

let processedCorrelationId;
await check('Event round trip: create ping → RabbitMQ → consumer → status PROCESSED', async () => {
  processedCorrelationId = uid();
  const created = await http(`${SKELETON}/pings`, { method: 'POST', headers: { 'X-Correlation-Id': processedCorrelationId }, body: { message: 'verify round trip' } });
  assert(created.status === 201, `create returned HTTP ${created.status}: ${created.text.slice(0, 120)}`);
  assert(created.json.status === 'PENDING', `new ping should be PENDING, was ${created.json.status}`);
  const final = await waitFor('ping to become PROCESSED', async () => {
    const g = await http(`${SKELETON}/pings/${created.json.id}`);
    return { done: g.json?.status === 'PROCESSED', value: g.json, note: g.json?.status };
  }, 20000);
  assert(final.correlationId === processedCorrelationId, 'correlation id was not preserved on the record');
  return `${created.json.id.slice(0, 8)}… PENDING → PROCESSED`;
});

await check('Validation error → 400 VALIDATION_FAILED with field details', async () => {
  const r = await http(`${SKELETON}/pings`, { method: 'POST', body: { message: '' } });
  assert(r.status === 400 && r.json?.code === 'VALIDATION_FAILED', `HTTP ${r.status} ${r.text.slice(0, 100)}`);
  assert(r.json.details?.some((d) => d.startsWith('message:')), 'no field detail');
  assert(r.json.correlationId, 'error body has no correlationId');
});

await check('Malformed JSON → 400 MALFORMED_REQUEST', async () => {
  const r = await http(`${SKELETON}/pings`, { method: 'POST', body: '{oops' });
  assert(r.status === 400 && r.json?.code === 'MALFORMED_REQUEST', `HTTP ${r.status} ${r.text.slice(0, 100)}`);
});

await check('Unknown id → 404 PING_NOT_FOUND in the standard error body', async () => {
  const r = await http(`${SKELETON}/pings/does-not-exist`);
  assert(r.status === 404 && r.json?.code === 'PING_NOT_FOUND', `HTTP ${r.status} ${r.text.slice(0, 100)}`);
  assert(r.json.path === '/api/v1/skeleton/pings/does-not-exist', 'error body path is wrong');
});

await check('Failing event is retried, then dead-lettered (DLQ +1, main queue empty, ping stays PENDING)', async () => {
  const before = await queueDepth(DLQ);
  const created = await http(`${SKELETON}/pings`, { method: 'POST', headers: { 'X-Correlation-Id': uid() }, body: { message: 'verify failure path', fail: true } });
  assert(created.status === 201, `create returned HTTP ${created.status}`);
  await waitFor(`DLQ depth ${before + 1}`, async () => {
    const d = await queueDepth(DLQ);
    return { done: d >= before + 1, value: d, note: `depth ${d}` };
  }, 45000, 2000);
  // the management API samples each queue's statistics separately (every few seconds), so the two depths can disagree briefly
  await waitFor('main queue empty', async () => {
    const d = await queueDepth(MAIN_QUEUE);
    return { done: d === 0, value: d, note: `depth ${d}` };
  }, 20000, 2000).catch(() => { throw new Error('main queue still holds the message'); });
  const g = await http(`${SKELETON}/pings/${created.json.id}`);
  assert(g.json.status === 'PENDING', `failed ping should stay PENDING, was ${g.json.status}`);
  return `DLQ ${before} → ${before + 1}`;
});

await check('Unexpected exception → 500 with generic message; stack trace only in error.log', async () => {
  const id = uid();
  const r = await http(`${SKELETON}/diagnostics/fail`, { headers: { 'X-Correlation-Id': id } });
  assert(r.status === 500 && r.json?.code === 'INTERNAL_ERROR', `HTTP ${r.status}`);
  assert(!r.text.includes('Simulated unexpected failure'), 'internal exception message leaked to the client');
  assert(r.json.correlationId === id, 'error body lost the correlation id');
  await sleep(1500);
  const entry = readLogLines('skeleton-service', 'error.log').find((l) => l.correlationId === id && (l.stack_trace ?? '').includes('IllegalStateException'));
  assert(entry, 'no ERROR record with stack trace for this correlation id in error.log');
});

await check('External system failure → 502 and an ERROR record naming the target', async () => {
  const id = uid();
  const r = await http(`${SKELETON}/diagnostics/external-failure`, { headers: { 'X-Correlation-Id': id } });
  assert(r.status === 502 && r.json?.code === 'EXTERNAL_CALL_FAILED', `HTTP ${r.status}`);
  await sleep(1500);
  const entry = readLogLines('skeleton-service', 'error.log').find((l) => l.correlationId === id && l.target);
  assert(entry, 'no ERROR record with target for this correlation id');
});

await check('Secrets are masked in log files (app.log) and never leak', async () => {
  const id = uid();
  const r = await http(`${SKELETON}/diagnostics/log-sample`, { method: 'POST', headers: { 'X-Correlation-Id': id } });
  assert(r.status === 204, `HTTP ${r.status}`);
  await sleep(1500);
  const entry = readLogLines('skeleton-service').find((l) => (l.message ?? '').startsWith('masking sample'));
  assert(entry, 'sample log line not found in app.log');
  for (const secret of ['Sup3rSecret', 'abcdef1234567890xyz', 'sk-ant-api03', 'SESSIONSECRET', 'rohit.sample']) {
    assert(!JSON.stringify(entry).includes(secret), `"${secret}" leaked into the log`);
  }
  assert(entry.message.includes('password=****'), 'password was not replaced by ****');
});

await check('Trace id: one trace id spans gateway, service request and queue consumer logs', async () => {
  assert(processedCorrelationId, 'round-trip check did not run');
  await sleep(1000);
  const gw = readLogLines('api-gateway').find((l) => l.correlationId === processedCorrelationId && l.traceId);
  const svc = readLogLines('skeleton-service').filter((l) => l.correlationId === processedCorrelationId && l.traceId);
  assert(gw, 'gateway log line has no traceId');
  assert(svc.length >= 2, 'service log lines have no traceId');
  const ids = new Set([gw.traceId, ...svc.map((l) => l.traceId)]);
  assert(ids.size === 1, `expected one trace id, found ${ids.size}: ${[...ids].join(', ')}`);
  assert(svc.find((l) => l.message === 'Event processed'), 'consumer log line missing or without traceId');
  return `trace ${[...ids][0].slice(0, 12)}…`;
});

await check('Log files exist per service (app.log + error.log) as JSON', async () => {
  for (const svc of ['discovery-server', 'api-gateway', 'skeleton-service', 'user-profile-service']) {
    for (const f of ['app.log', 'error.log']) {
      assert(existsSync(path.join(LOG_DIR, svc, f)), `${svc}/${f} missing under ${LOG_DIR}`);
    }
    const first = readLogLines(svc)[0];
    assert(first && first.level && first['@timestamp'], `${svc}/app.log is not structured JSON`);
  }
});

void session;
process.exit(report('Phase 1 verification') ? 1 : 0);
