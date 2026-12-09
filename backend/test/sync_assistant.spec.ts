import { createApp, bearer, signUp, TestCtx } from './helpers';
import { ASSISTANT_PROVIDER, AssistantProvider, isAcceptableAnswer, AnthropicProvider } from '../src/assistant/assistant.module';

const item = (id: string, over: object = {}) => ({ id, timestamp: 1_700_000_000_000, classification: 'SUSPICIOUS', phase: 'RAISED', source: 'AUDIO_ROUTING', indicators: ['AUDIO_ROUTE_CHANGE'], ...over });

describe('sync (Premium + consent, server-enforced)', () => {
  let ctx: TestCtx;
  beforeAll(async () => { ctx = await createApp(); });
  afterAll(async () => { await ctx.app.close(); await ctx.pool.end(); });
  const makePremium = (email: string) => ctx.pool.query(`UPDATE entitlements SET premium = true, expires_at = now() + interval '30 days' WHERE user_id = (SELECT id FROM users WHERE email = $1)`, [email]);

  it('refuses free users', async () => {
    const u = await signUp(ctx);
    await ctx.http().post('/v1/sync/incidents').set(bearer(u.accessToken)).send({ items: [item('abcdefgh1')] }).expect(403);
  });
  it('refuses premium users who have not consented', async () => {
    const u = await signUp(ctx); await makePremium(u.email);
    await ctx.http().get('/v1/sync/incidents').set(bearer(u.accessToken)).expect(403);
  });
  it('round-trips for premium + consent and rejects non-whitelisted data', async () => {
    const u = await signUp(ctx); await makePremium(u.email);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: true, assistant: false }).expect(200);
    await ctx.http().post('/v1/sync/incidents').set(bearer(u.accessToken)).send({ items: [item('abcdefgh1'), item('abcdefgh2', { classification: 'CONFIRMED', indicators: [] })] }).expect(204);
    const down = await ctx.http().get('/v1/sync/incidents?since=0').set(bearer(u.accessToken)).expect(200);
    expect(down.body).toHaveLength(2);
    await ctx.http().post('/v1/sync/incidents').set(bearer(u.accessToken)).send({ items: [item('abcdefgh3', { evidence: 'WhatsApp call with Alice' })] }).expect(400); // free text rejected
    await ctx.http().post('/v1/sync/incidents').set(bearer(u.accessToken)).send({ items: [item('abcdefgh4', { indicators: ['SECRET'] })] }).expect(400);
    await ctx.http().post('/v1/sync/incidents').set(bearer(u.accessToken)).send({ items: [item('abcdefgh5', { classification: 'DEFINITELY_RECORDING' })] }).expect(400);
  });
  it("users cannot read each other's data", async () => {
    const a = await signUp(ctx), b = await signUp(ctx); await makePremium(a.email); await makePremium(b.email);
    for (const u of [a, b]) await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: true, assistant: false });
    await ctx.http().post('/v1/sync/incidents').set(bearer(a.accessToken)).send({ items: [item('onlyforA01')] }).expect(204);
    expect((await ctx.http().get('/v1/sync/incidents').set(bearer(b.accessToken)).expect(200)).body).toEqual([]);
  });
  it('withdrawing sync consent erases synced data', async () => {
    const u = await signUp(ctx); await makePremium(u.email);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: true, assistant: false });
    await ctx.http().post('/v1/sync/incidents').set(bearer(u.accessToken)).send({ items: [item('toerase001')] }).expect(204);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: false, assistant: false });
    expect((await ctx.pool.query('SELECT 1 FROM synced_incidents s JOIN users u ON u.id = s.user_id WHERE u.email = $1', [u.email])).rowCount).toBe(0);
  });
  it('expired premium loses sync access', async () => {
    const u = await signUp(ctx); await makePremium(u.email);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: true, assistant: false });
    await ctx.pool.query(`UPDATE entitlements SET expires_at = now() - interval '1 day' WHERE user_id = (SELECT id FROM users WHERE email = $1)`, [u.email]);
    await ctx.http().get('/v1/sync/incidents').set(bearer(u.accessToken)).expect(403);
  });
});

describe('assistant', () => {
  let ctx: TestCtx;
  const calls: { system: string; user: string }[] = [];
  let reply = 'This alert is not proof of recording. Consider avoiding sensitive topics.';
  let configured = true;
  const stub: AssistantProvider = { isConfigured: () => configured, complete: async (system, user) => { calls.push({ system, user }); return reply; } };
  beforeAll(async () => { ctx = await createApp({ override: (b) => b.overrideProvider(ASSISTANT_PROVIDER).useValue(stub) }); });
  afterAll(async () => { await ctx.app.close(); await ctx.pool.end(); });
  const body = { classification: 'SUSPICIOUS', source: 'AUDIO_ROUTING', phase: 'RAISED', indicators: ['AUDIO_ROUTE_CHANGE'], question: 'What should I do?' };

  it('requires authentication and server-side consent', async () => {
    await ctx.http().post('/v1/assistant/explain').send(body).expect(401);
    const u = await signUp(ctx);
    await ctx.http().post('/v1/assistant/explain').set(bearer(u.accessToken)).send(body).expect(403);
  });
  it('answers with consent, sends only whitelisted metadata, and tells the model the safety rules', async () => {
    const u = await signUp(ctx);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: false, assistant: true });
    const r = await ctx.http().post('/v1/assistant/explain').set(bearer(u.accessToken)).send(body).expect(201);
    expect(r.body.answer).toBe(reply);
    const c = calls[calls.length - 1];
    expect(c.system).toMatch(/never change, upgrade or second-guess/i);
    expect(c.user).toContain('classification=SUSPICIOUS');
    expect(c.user).not.toMatch(/@|email/i);
  });
  it('rejects model output that invents recording claims', async () => {
    const u = await signUp(ctx);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: false, assistant: true });
    reply = 'Your call is being recorded by the other person.';
    await ctx.http().post('/v1/assistant/explain').set(bearer(u.accessToken)).send(body).expect(503);
    reply = 'ok';
  });
  it('rejects non-whitelisted fields and oversized questions', async () => {
    const u = await signUp(ctx);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: false, assistant: true });
    await ctx.http().post('/v1/assistant/explain').set(bearer(u.accessToken)).send({ ...body, evidence: 'Call with Bob' }).expect(400);
    await ctx.http().post('/v1/assistant/explain').set(bearer(u.accessToken)).send({ ...body, question: 'x'.repeat(301) }).expect(400);
    await ctx.http().post('/v1/assistant/explain').set(bearer(u.accessToken)).send({ ...body, classification: 'RECORDING_FOUND' }).expect(400);
  });
  it('reports 503 (not fake output) when no model is configured', async () => {
    const u = await signUp(ctx);
    await ctx.http().put('/v1/me/consents').set(bearer(u.accessToken)).send({ analytics: false, sync: false, assistant: true });
    configured = false;
    await ctx.http().post('/v1/assistant/explain').set(bearer(u.accessToken)).send(body).expect(503);
    configured = true;
  });
  it('output guard matches the on-device rules', () => {
    expect(isAcceptableAnswer('SUSPICIOUS', 'Someone is recording you')).toBe(false);
    expect(isAcceptableAnswer('UNKNOWN', 'We identified the recorder device')).toBe(false);
    expect(isAcceptableAnswer('CONFIRMED', 'The OS reported capture of SpyShield\'s own screen.')).toBe(true);
    expect(isAcceptableAnswer('CLEAR', '   ')).toBe(false);
  });
  it('Anthropic provider sends the key in a header and parses text blocks', async () => {
    let seen: any;
    const p = new AnthropicProvider({ ANTHROPIC_API_KEY: 'k', ASSISTANT_MODEL: 'm' }, (async (url: string, init: any) => { seen = { url, init }; return { ok: true, json: async () => ({ content: [{ type: 'text', text: 'hello' }] }) }; }) as any);
    expect(await p.complete('s', 'u')).toBe('hello');
    expect(seen.url).toBe('https://api.anthropic.com/v1/messages'); expect(seen.init.headers['x-api-key']).toBe('k');
    expect(JSON.parse(seen.init.body).system).toBe('s');
  });
});
