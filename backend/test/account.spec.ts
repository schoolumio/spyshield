import { createApp, bearer, signUp, TestCtx, PASSWORD } from './helpers';
import { migrate } from '../src/db/migrate';
import { loadConfig } from '../src/config';
import { buildPayload } from '../src/push/push.module';

describe('account, consent, export and deletion', () => {
  let ctx: TestCtx;
  beforeAll(async () => { ctx = await createApp(); });
  afterAll(async () => { await ctx.app.close(); await ctx.pool.end(); });

  it('records consent changes with history and exposes them in the export', async () => {
    const u = await signUp(ctx);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: true, sync: false, assistant: true }).expect(200);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: false, assistant: true }).expect(200);
    const exp = (await ctx.http().get('/v1/me/export').set(bearer(u.accessToken)).expect(200)).body;
    expect(exp.consentHistory.map((c: any) => `${c.purpose}:${c.granted}`)).toEqual(['analytics:true', 'assistant:true', 'analytics:false']);
    expect(exp.account.email).toBe(u.email);
  });

  it('rejects incomplete or non-boolean consent payloads', async () => {
    const u = await signUp(ctx);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: 'yes' }).expect(400);
  });

  it('export excludes secrets (password hash, token hashes, push tokens)', async () => {
    const u = await signUp(ctx);
    await ctx.http().post('/v1/devices').set(bearer(u.accessToken)).send({ platform: 'android', pushToken: 'fcm-token-1234567890', appVersion: '1.0.0' }).expect(204);
    const text = JSON.stringify((await ctx.http().get('/v1/me/export').set(bearer(u.accessToken)).expect(200)).body);
    expect(text).not.toMatch(/scrypt\$|password_hash|token_hash|fcm-token-1234567890/);
    expect(JSON.parse(text).devices).toHaveLength(1);
  });

  it('validates device registration', async () => {
    const u = await signUp(ctx);
    await ctx.http().post('/v1/devices').set(bearer(u.accessToken)).send({ platform: 'windows', pushToken: 'x'.repeat(20), appVersion: '1' }).expect(400);
  });

  it('deletes the account and all personal data, keeps only an anonymised audit trail, and invalidates tokens', async () => {
    const u = await signUp(ctx);
    await ctx.http().post('/v1/devices').set(bearer(u.accessToken)).send({ platform: 'ios', pushToken: 'apns-token-1234567', appVersion: '1.0.0' }).expect(204);
    const id = (await ctx.http().get('/v1/me').set(bearer(u.accessToken))).body.id;
    await ctx.http().delete('/v1/me').set(bearer(u.accessToken)).expect(204);
    for (const t of ['users', 'consents', 'entitlements', 'devices', 'refresh_tokens']) {
      const col = t === 'users' ? 'id' : 'user_id';
      expect((await ctx.pool.query(`SELECT 1 FROM ${t} WHERE ${col} = $1`, [id])).rowCount).toBe(0);
    }
    const audit = await ctx.pool.query('SELECT user_id, meta, ip_hash FROM audit_log WHERE user_id = $1', [id]);
    expect(audit.rowCount).toBe(0);
    expect((await ctx.pool.query(`SELECT 1 FROM audit_log WHERE action = 'account.deleted'`)).rowCount).toBeGreaterThan(0);
    await ctx.http().get('/v1/me').set(bearer(u.accessToken)).expect(404);
    await ctx.http().post('/v1/auth/refresh').send({ refreshToken: u.refreshToken }).expect(401);
    await ctx.http().post('/v1/auth/login').send({ email: u.email, password: PASSWORD }).expect(401);
  });

  it('stores only a keyed hash of IPs in the audit log', async () => {
    await signUp(ctx);
    const { rows } = await ctx.pool.query(`SELECT ip_hash FROM audit_log WHERE action = 'auth.register' ORDER BY id DESC LIMIT 1`);
    expect(rows[0].ip_hash).toMatch(/^[0-9a-f]{32}$/);
    expect(rows[0].ip_hash).not.toMatch(/127\.0\.0\.1|::1/);
  });
});

describe('operations', () => {
  let ctx: TestCtx;
  beforeAll(async () => { ctx = await createApp(); });
  afterAll(async () => { await ctx.app.close(); await ctx.pool.end(); });

  it('health and readiness', async () => {
    await ctx.http().get('/healthz').expect(200);
    await ctx.http().get('/readyz').expect(200);
  });
  it('metrics are token-protected', async () => {
    await ctx.http().get('/metrics').expect(401);
    await ctx.http().get('/metrics').set('Authorization', 'Bearer wrong-token-abc').expect(401);
    const r = await ctx.http().get('/metrics').set('Authorization', 'Bearer metrics-token-abc').expect(200);
    expect(r.text).toContain('process_cpu_user_seconds_total');
  });
  it('migrations are idempotent', async () => {
    expect(await migrate(ctx.pool)).toEqual([]);
  });
  it('configuration fails fast on bad secrets and placeholder production URLs', () => {
    expect(() => loadConfig({ DATABASE_URL: 'x', JWT_SECRET: 'short', AUDIT_HMAC_KEY: 'y'.repeat(16) })).toThrow(/JWT_SECRET/);
    expect(() => loadConfig({ NODE_ENV: 'production', DATABASE_URL: 'postgres://u:change-me@h/db', JWT_SECRET: 'x'.repeat(32), AUDIT_HMAC_KEY: 'y'.repeat(16) })).toThrow(/placeholder/);
  });
  it('push payloads can only carry allowed notice types, never detections', () => {
    expect(buildPayload('subscription_update')).toEqual({ type: 'subscription_update' });
    expect(() => buildPayload('detection' as never)).toThrow();
  });
});
