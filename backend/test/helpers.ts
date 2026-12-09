import 'reflect-metadata';
import { INestApplication } from '@nestjs/common';
import { Test } from '@nestjs/testing';
import { Pool } from 'pg';
import request from 'supertest';
import { AppModule } from '../src/app.module';
import { configureApp } from '../src/bootstrap';
import { AppConfig, loadConfig } from '../src/config';
import { migrate } from '../src/db/migrate';
import { PG } from '../src/db/db.module';

export const TEST_DB = process.env.TEST_DATABASE_URL ?? 'postgres://postgres@localhost:5433/spyshield_test';

export const testEnv = (over: Record<string, string> = {}): NodeJS.ProcessEnv => ({
  NODE_ENV: 'test', DATABASE_URL: TEST_DB, JWT_SECRET: 'test-secret-test-secret-test-secret-123', AUDIT_HMAC_KEY: 'audit-hmac-key-1234',
  THROTTLE_DEFAULT_LIMIT: '10000', THROTTLE_AUTH_LIMIT: '10000', METRICS_TOKEN: 'metrics-token-abc', ...over,
});

export async function resetDb(): Promise<Pool> {
  const pool = new Pool({ connectionString: TEST_DB });
  await pool.query('DROP SCHEMA public CASCADE; CREATE SCHEMA public;');
  await migrate(pool);
  return pool;
}

export interface TestCtx { app: INestApplication; pool: Pool; cfg: AppConfig; http: () => ReturnType<typeof request> }

export async function createApp(opts: { env?: Record<string, string>; override?: (b: ReturnType<typeof Test.createTestingModule>) => void; skipReset?: boolean } = {}): Promise<TestCtx> {
  const pool = opts.skipReset ? new Pool({ connectionString: TEST_DB }) : await resetDb();
  const cfg = loadConfig(testEnv(opts.env));
  process.env.THROTTLE_AUTH_LIMIT = String(cfg.THROTTLE_AUTH_LIMIT);
  const builder = Test.createTestingModule({ imports: [AppModule.register(cfg)] });
  opts.override?.(builder);
  const mod = await builder.compile();
  const app = mod.createNestApplication();
  configureApp(app, cfg);
  await app.init();
  return { app, pool, cfg, http: () => request(app.getHttpServer()) };
}

export const PASSWORD = 'correct horse battery staple';
let n = 0;
export const uniqueEmail = () => `user${Date.now()}${++n}@example.com`;

export async function signUp(ctx: TestCtx, email = uniqueEmail()) {
  const r = await ctx.http().post('/v1/auth/register').send({ email, password: PASSWORD }).expect(201);
  return { email, ...r.body } as { email: string; accessToken: string; refreshToken: string };
}
export const bearer = (t: string) => ({ Authorization: `Bearer ${t}` });
