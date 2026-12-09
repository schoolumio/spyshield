import * as jwt from 'jsonwebtoken';
import { createApp, bearer, PASSWORD, signUp, TestCtx, uniqueEmail } from './helpers';
import { hashPassword, passwordProblem, verifyPassword } from '../src/auth/password';

describe('auth', () => {
  let ctx: TestCtx;
  beforeAll(async () => { ctx = await createApp(); });
  afterAll(async () => { await ctx.app.close(); await ctx.pool.end(); });

  it('registers, returns tokens, and creates default consent/entitlement rows with everything off', async () => {
    const u = await signUp(ctx);
    expect(u.accessToken).toBeTruthy(); expect(u.refreshToken.length).toBeGreaterThan(40);
    const me = await ctx.http().get('/v1/me').set(bearer(u.accessToken)).expect(200);
    expect(me.body.entitlement.premium).toBe(false);
    const c = await ctx.http().get('/v1/me/consents').set(bearer(u.accessToken)).expect(200);
    expect(c.body).toMatchObject({ analytics: false, sync: false, assistant: false });
  });

  it('never stores password or refresh token in the clear', async () => {
    const u = await signUp(ctx);
    const { rows } = await ctx.pool.query('SELECT password_hash FROM users WHERE email = $1', [u.email]);
    expect(rows[0].password_hash).toMatch(/^scrypt\$/); expect(rows[0].password_hash).not.toContain(PASSWORD);
    const t = await ctx.pool.query('SELECT token_hash FROM refresh_tokens');
    expect(t.rows.some((r) => r.token_hash === u.refreshToken)).toBe(false);
  });

  it('rejects duplicate email without confirming it exists, weak passwords and malformed input', async () => {
    const u = await signUp(ctx);
    const dup = await ctx.http().post('/v1/auth/register').send({ email: u.email, password: PASSWORD }).expect(409);
    expect(dup.body.message).not.toMatch(/exists|already/i);
    await ctx.http().post('/v1/auth/register').send({ email: uniqueEmail(), password: 'short' }).expect(400);
    await ctx.http().post('/v1/auth/register').send({ email: 'not-an-email', password: PASSWORD }).expect(400);
    await ctx.http().post('/v1/auth/register').send({ email: uniqueEmail(), password: PASSWORD, isAdmin: true }).expect(400); // mass-assignment blocked
  });

  it('logs in, and gives identical errors for wrong password and unknown user', async () => {
    const u = await signUp(ctx);
    await ctx.http().post('/v1/auth/login').send({ email: u.email, password: PASSWORD }).expect(200);
    const bad = await ctx.http().post('/v1/auth/login').send({ email: u.email, password: 'wrong wrong wrong' }).expect(401);
    const none = await ctx.http().post('/v1/auth/login').send({ email: 'nobody@example.com', password: 'wrong wrong wrong' }).expect(401);
    expect(bad.body.message).toBe(none.body.message);
  });

  it('rotates refresh tokens: old token stops working', async () => {
    const u = await signUp(ctx);
    const r1 = await ctx.http().post('/v1/auth/refresh').send({ refreshToken: u.refreshToken }).expect(200);
    expect(r1.body.refreshToken).not.toBe(u.refreshToken);
    await ctx.http().post('/v1/auth/refresh').send({ refreshToken: r1.body.refreshToken }).expect(200);
  });

  it('detects refresh-token reuse and revokes the whole family', async () => {
    const u = await signUp(ctx);
    const r1 = await ctx.http().post('/v1/auth/refresh').send({ refreshToken: u.refreshToken }).expect(200);
    await ctx.http().post('/v1/auth/refresh').send({ refreshToken: u.refreshToken }).expect(401); // replayed old token
    await ctx.http().post('/v1/auth/refresh').send({ refreshToken: r1.body.refreshToken }).expect(401); // family burned
    const a = await ctx.pool.query(`SELECT 1 FROM audit_log WHERE action = 'auth.refresh_reuse_detected'`);
    expect(a.rowCount).toBeGreaterThan(0);
  });

  it('rejects expired refresh tokens and unknown ones', async () => {
    const u = await signUp(ctx);
    await ctx.pool.query(`UPDATE refresh_tokens SET expires_at = now() - interval '1 day'`);
    await ctx.http().post('/v1/auth/refresh').send({ refreshToken: u.refreshToken }).expect(401);
    await ctx.http().post('/v1/auth/refresh').send({ refreshToken: 'x'.repeat(64) }).expect(401);
  });

  it('logout revokes the session family', async () => {
    const u = await signUp(ctx);
    await ctx.http().post('/v1/auth/logout').send({ refreshToken: u.refreshToken }).expect(204);
    await ctx.http().post('/v1/auth/refresh').send({ refreshToken: u.refreshToken }).expect(401);
  });

  it('protects routes: missing, malformed, tampered, wrong-algorithm and expired access tokens are all 401', async () => {
    const u = await signUp(ctx);
    await ctx.http().get('/v1/me').expect(401);
    await ctx.http().get('/v1/me').set('Authorization', 'Bearer abc').expect(401);
    await ctx.http().get('/v1/me').set(bearer(u.accessToken.slice(0, -3) + 'abc')).expect(401);
    const none = jwt.sign({ sub: 'x' }, '', { algorithm: 'none' as 'HS256' });
    await ctx.http().get('/v1/me').set(bearer(none)).expect(401);
    const expired = jwt.sign({}, ctx.cfg.JWT_SECRET, { subject: 'x', issuer: ctx.cfg.JWT_ISSUER, expiresIn: -10 });
    await ctx.http().get('/v1/me').set(bearer(expired)).expect(401);
    const wrongIssuer = jwt.sign({}, ctx.cfg.JWT_SECRET, { subject: 'x', issuer: 'evil' });
    await ctx.http().get('/v1/me').set(bearer(wrongIssuer)).expect(401);
  });

  it('sets security headers', async () => {
    const r = await ctx.http().get('/healthz').expect(200);
    expect(r.headers['x-content-type-options']).toBe('nosniff');
    expect(r.headers['x-powered-by']).toBeUndefined();
  });
});

describe('rate limiting', () => {
  it('returns 429 after the auth limit is exceeded', async () => {
    const ctx = await createApp({ env: { THROTTLE_AUTH_LIMIT: '3' } });
    const codes: number[] = [];
    for (let i = 0; i < 6; i++) codes.push((await ctx.http().post('/v1/auth/login').send({ email: 'a@example.com', password: 'wrong wrong wrong' })).status);
    expect(codes.slice(0, 3)).toEqual([401, 401, 401]);
    expect(codes.slice(3).every((c) => c === 429)).toBe(true);
    await ctx.app.close(); await ctx.pool.end();
  });
});

describe('password hashing', () => {
  it('verifies correct, rejects wrong, salts uniquely', async () => {
    const a = await hashPassword('a very long passphrase'); const b = await hashPassword('a very long passphrase');
    expect(a).not.toBe(b);
    expect(await verifyPassword('a very long passphrase', a)).toBe(true);
    expect(await verifyPassword('another very long one', a)).toBe(false);
    expect(await verifyPassword('x', 'garbage')).toBe(false);
  });
  it('enforces policy', () => {
    expect(passwordProblem('short')).toMatch(/12/);
    expect(passwordProblem('aaaaaaaaaaaaaa')).toMatch(/repetitive/);
    expect(passwordProblem('x'.repeat(129))).toMatch(/128/);
    expect(passwordProblem('a perfectly fine passphrase')).toBeNull();
  });
});

describe('JWT secret rotation', () => {
  const OLD = 'old-secret-old-secret-old-secret-old-1';
  const NEW = 'new-secret-new-secret-new-secret-new-1';
  const tokenWith = (secret: string, sub: string) => jwt.sign({}, secret, { algorithm: 'HS256', subject: sub, issuer: 'spyshield', expiresIn: 600 });

  it('accepts the previous secret only while JWT_SECRET_PREVIOUS is set; never an unknown secret', async () => {
    const rotating = await createApp({ env: { JWT_SECRET: NEW, JWT_SECRET_PREVIOUS: OLD } });
    const u = await signUp(rotating);
    const sub = (jwt.decode(u.accessToken) as jwt.JwtPayload).sub as string;
    await rotating.http().get('/v1/me').set(bearer(tokenWith(OLD, sub))).expect(200);
    await rotating.http().get('/v1/me').set(bearer(tokenWith('x'.repeat(40), sub))).expect(401);
    await rotating.app.close(); await rotating.pool.end();

    const done = await createApp({ env: { JWT_SECRET: NEW }, skipReset: true });
    await done.http().get('/v1/me').set(bearer(tokenWith(OLD, sub))).expect(401);
    await done.http().get('/v1/me').set(bearer(tokenWith(NEW, sub))).expect(200);
    await done.app.close(); await done.pool.end();
  });
});
