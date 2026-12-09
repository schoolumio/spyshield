import 'reflect-metadata';
import { NestFactory } from '@nestjs/core';
import { writeFileSync } from 'fs';
import { AppModule } from './app.module';
import { buildOpenApi } from './bootstrap';
import { loadConfig } from './config';

/** Generates docs/openapi.json without needing a reachable database (the pool connects lazily). */
(async () => {
  const cfg = loadConfig({ ...process.env, DATABASE_URL: process.env.DATABASE_URL ?? 'postgres://x:x@localhost:5432/x', JWT_SECRET: process.env.JWT_SECRET ?? 'x'.repeat(32), AUDIT_HMAC_KEY: process.env.AUDIT_HMAC_KEY ?? 'x'.repeat(16) });
  const app = await NestFactory.create(AppModule.register(cfg), { logger: false });
  writeFileSync(process.argv[2] ?? '../docs/openapi.json', JSON.stringify(buildOpenApi(app), null, 2));
  await app.close();
})().catch((e) => { console.error(e); process.exit(1); });
