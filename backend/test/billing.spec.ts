import { execSync } from 'child_process';
import { createPrivateKey, sign } from 'crypto';
import { mkdtempSync, readFileSync } from 'fs';
import { tmpdir } from 'os';
import { join } from 'path';
import { GooglePlayVerifier } from '../src/billing/google.verifier';
import { AppleTransactionVerifier } from '../src/billing/apple.verifier';
import { GOOGLE, APPLE } from '../src/billing/billing.module';
import { createApp, bearer, signUp, TestCtx } from './helpers';

const future = () => new Date(Date.now() + 30 * 86_400_000).toISOString();
const googleBody = (state: string, exp: string | null, productId = 'spyshield_premium_monthly') => ({ subscriptionState: state, lineItems: [{ productId, expiryTime: exp }] });
const fakeFetch = (body: any, ok = true) => (async () => ({ ok, status: ok ? 200 : 500, json: async () => body })) as any;

describe('GooglePlayVerifier', () => {
  const mk = (body: any, ok = true) => new GooglePlayVerifier({ GOOGLE_PLAY_PACKAGE_NAME: 'io.spyshield.app', GOOGLE_PLAY_SERVICE_ACCOUNT_JSON: '' }, fakeFetch(body, ok), async () => 'tok');
  it('active, grace and cancelled-but-paid are premium; expired/paused/on-hold are not', async () => {
    expect((await mk(googleBody('SUBSCRIPTION_STATE_ACTIVE', future())).verify('t')).premium).toBe(true);
    expect((await mk(googleBody('SUBSCRIPTION_STATE_IN_GRACE_PERIOD', future())).verify('t')).premium).toBe(true);
    expect((await mk(googleBody('SUBSCRIPTION_STATE_CANCELED', future())).verify('t')).premium).toBe(true);
    expect((await mk(googleBody('SUBSCRIPTION_STATE_EXPIRED', new Date(Date.now() - 1000).toISOString())).verify('t')).premium).toBe(false);
    expect((await mk(googleBody('SUBSCRIPTION_STATE_ON_HOLD', future())).verify('t')).premium).toBe(false);
    expect((await mk(googleBody('SUBSCRIPTION_STATE_ACTIVE', new Date(Date.now() - 1000).toISOString())).verify('t')).premium).toBe(false);
  });
  it('fails closed on upstream errors and malformed responses', async () => {
    await expect(mk({}, false).verify('t')).rejects.toThrow(/500/);
    await expect(mk({ lineItems: [] }).verify('t')).rejects.toThrow();
  });
  it('is not configured without credentials', () => {
    expect(new GooglePlayVerifier({ GOOGLE_PLAY_PACKAGE_NAME: 'x', GOOGLE_PLAY_SERVICE_ACCOUNT_JSON: '' }).isConfigured()).toBe(false);
  });
});

describe('billing endpoints', () => {
  let ctx: TestCtx; let google: GooglePlayVerifier; let upstream: any;
  beforeAll(async () => {
    google = new GooglePlayVerifier({ GOOGLE_PLAY_PACKAGE_NAME: 'io.spyshield.app', GOOGLE_PLAY_SERVICE_ACCOUNT_JSON: '' }, (async () => ({ ok: true, status: 200, json: async () => upstream })) as any, async () => 'tok');
    ctx = await createApp({ override: (b) => b.overrideProvider(GOOGLE).useValue(google) });
  });
  afterAll(async () => { await ctx.app.close(); await ctx.pool.end(); });
  const verify = (token: string, tokenStr = 'purchase-token-aaaaaaaa', product = 'spyshield_premium_monthly') =>
    ctx.http().post('/v1/billing/google/verify').set(bearer(token)).send({ productId: product, purchaseToken: tokenStr });

  it('grants Premium after server-side verification and stores only a hash of the token', async () => {
    const u = await signUp(ctx); upstream = googleBody('SUBSCRIPTION_STATE_ACTIVE', future());
    const r = await verify(u.accessToken).expect(200);
    expect(r.body.premium).toBe(true);
    const me = await ctx.http().get('/v1/me').set(bearer(u.accessToken));
    expect(me.body.entitlement.premium).toBe(true);
    const p = await ctx.pool.query('SELECT token_hash FROM purchases');
    expect(p.rows.every((x) => x.token_hash !== 'purchase-token-aaaaaaaa')).toBe(true);
  });
  it('does not grant Premium for expired subscriptions', async () => {
    const u = await signUp(ctx); upstream = googleBody('SUBSCRIPTION_STATE_EXPIRED', new Date(Date.now() - 1000).toISOString());
    const r = await verify(u.accessToken, 'purchase-token-bbbbbbbb').expect(200);
    expect(r.body.premium).toBe(false);
  });
  it('rejects product mismatch, unknown products and cross-account token reuse', async () => {
    const a = await signUp(ctx), b = await signUp(ctx); upstream = googleBody('SUBSCRIPTION_STATE_ACTIVE', future());
    await verify(a.accessToken, 'purchase-token-cccccccc', 'spyshield_premium_yearly').expect(422); // client said yearly, Google says monthly
    upstream = googleBody('SUBSCRIPTION_STATE_ACTIVE', future(), 'evil_product');
    await verify(a.accessToken, 'purchase-token-dddddddd', 'evil_product').expect(422);
    upstream = googleBody('SUBSCRIPTION_STATE_ACTIVE', future());
    await verify(a.accessToken, 'purchase-token-eeeeeeee').expect(200);
    await verify(b.accessToken, 'purchase-token-eeeeeeee').expect(409);
  });
  it('requires authentication', async () => { await ctx.http().post('/v1/billing/google/verify').send({ productId: 'a', purchaseToken: 'b'.repeat(12) }).expect(401); });
  it('returns 503 rather than faking success when Apple verification is unconfigured', async () => {
    const u = await signUp(ctx);
    await ctx.http().post('/v1/billing/apple/verify').set(bearer(u.accessToken)).send({ signedTransaction: 'a.b.c'.padEnd(30, 'x') }).expect(503);
  });
});

describe('billing without Google credentials', () => {
  it('returns 503', async () => {
    const ctx = await createApp();
    const u = await signUp(ctx);
    await ctx.http().post('/v1/billing/google/verify').set(bearer(u.accessToken)).send({ productId: 'spyshield_premium_monthly', purchaseToken: 'x'.repeat(20) }).expect(503);
    await ctx.app.close(); await ctx.pool.end();
  });
});

/** Builds a real 3-level ECDSA chain with openssl and signs StoreKit-style JWS transactions. */
function makeChain() {
  const d = mkdtempSync(join(tmpdir(), 'chain-'));
  const sh = (c: string) => execSync(c, { cwd: d, stdio: 'pipe' });
  sh('openssl ecparam -name prime256v1 -genkey -noout -out root.key');
  sh('openssl req -x509 -new -key root.key -sha256 -days 30 -subj "/CN=Test Apple Root" -out root.pem');
  for (const n of ['inter', 'leaf']) {
    sh(`openssl ecparam -name prime256v1 -genkey -noout -out ${n}.key`);
    sh(`openssl req -new -key ${n}.key -subj "/CN=${n}" -out ${n}.csr`);
  }
  sh('printf "basicConstraints=critical,CA:TRUE\\n" > ca.ext');
  sh('openssl x509 -req -in inter.csr -CA root.pem -CAkey root.key -CAcreateserial -days 30 -sha256 -extfile ca.ext -out inter.pem');
  sh('openssl x509 -req -in leaf.csr -CA inter.pem -CAkey inter.key -CAcreateserial -days 30 -sha256 -out leaf.pem');
  const der = (f: string) => Buffer.from(readFileSync(join(d, f), 'utf8').replace(/-----[A-Z ]+-----|\s/g, ''), 'base64').toString('base64');
  return { rootPem: readFileSync(join(d, 'root.pem'), 'utf8'), x5c: [der('leaf.pem'), der('inter.pem'), der('root.pem')], leafKey: readFileSync(join(d, 'leaf.key'), 'utf8') };
}
const jws = (chain: ReturnType<typeof makeChain>, payload: object, x5c = chain.x5c, key = chain.leafKey) => {
  const h = Buffer.from(JSON.stringify({ alg: 'ES256', x5c })).toString('base64url');
  const p = Buffer.from(JSON.stringify(payload)).toString('base64url');
  const s = sign('sha256', Buffer.from(`${h}.${p}`), { key: createPrivateKey(key), dsaEncoding: 'ieee-p1363' }).toString('base64url');
  return `${h}.${p}.${s}`;
};

describe('AppleTransactionVerifier', () => {
  const chain = makeChain(); const other = makeChain();
  const v = new AppleTransactionVerifier(chain.rootPem, 'io.spyshield.app');
  const tx = (o: object = {}) => ({ bundleId: 'io.spyshield.app', productId: 'spyshield_premium_yearly', originalTransactionId: '1000', expiresDate: Date.now() + 86_400_000, ...o });

  it('accepts a correctly chained, correctly signed, unexpired transaction', () => {
    const r = v.verify(jws(chain, tx()));
    expect(r).toMatchObject({ premium: true, state: 'ACTIVE', productId: 'spyshield_premium_yearly', transactionId: '1000' });
  });
  it('rejects expired, revoked and wrong-bundle transactions (or marks them non-premium)', () => {
    expect(v.verify(jws(chain, tx({ expiresDate: Date.now() - 1000 }))).premium).toBe(false);
    expect(v.verify(jws(chain, tx({ revocationDate: Date.now() - 10 }))).state).toBe('REVOKED');
    expect(() => v.verify(jws(chain, tx({ bundleId: 'com.evil' })))).toThrow(/Bundle/);
  });
  it('rejects a chain that does not end at the configured Apple root (attacker-made chain)', () => {
    expect(() => v.verify(jws(other, tx()))).toThrow(/root/);
  });
  it('rejects a tampered payload and a signature made by a different key', () => {
    const good = jws(chain, tx()).split('.');
    const forged = Buffer.from(JSON.stringify(tx({ expiresDate: Date.now() + 10 * 365 * 86_400_000 }))).toString('base64url');
    expect(() => v.verify(`${good[0]}.${forged}.${good[2]}`)).toThrow(/signature/);
    expect(() => v.verify(jws(chain, tx(), chain.x5c, other.leafKey))).toThrow(/signature/);
  });
  it('rejects malformed input and wrong algorithms', () => {
    expect(() => v.verify('abc')).toThrow(/Malformed/);
    const h = Buffer.from(JSON.stringify({ alg: 'none' })).toString('base64url');
    expect(() => v.verify(`${h}.e30.`)).toThrow(/Unsupported/);
  });
  it('is unconfigured without a root certificate', () => {
    expect(new AppleTransactionVerifier('', 'x').isConfigured()).toBe(false);
    expect(() => new AppleTransactionVerifier('', 'x').verify('a.b.c')).toThrow();
  });
});

describe('billing endpoint with Apple', () => {
  it('grants Premium for a valid StoreKit transaction', async () => {
    const chain = makeChain();
    const apple = new AppleTransactionVerifier(chain.rootPem, 'io.spyshield.app');
    const ctx = await createApp({ override: (b) => b.overrideProvider(APPLE).useValue(apple) });
    const u = await signUp(ctx);
    const r = await ctx.http().post('/v1/billing/apple/verify').set(bearer(u.accessToken))
      .send({ signedTransaction: jws(chain, { bundleId: 'io.spyshield.app', productId: 'spyshield_premium_monthly', originalTransactionId: '77', expiresDate: Date.now() + 86_400_000 }) }).expect(200);
    expect(r.body.premium).toBe(true);
    await ctx.http().post('/v1/billing/apple/verify').set(bearer(u.accessToken)).send({ signedTransaction: 'x'.repeat(40) }).expect(422);
    await ctx.app.close(); await ctx.pool.end();
  });
});
