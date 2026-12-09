import 'reflect-metadata';
import { NestFactory } from '@nestjs/core';
import { SwaggerModule } from '@nestjs/swagger';
import { AppModule } from './app.module';
import { buildOpenApi, configureApp } from './bootstrap';
import { loadConfig } from './config';

async function main() {
  const cfg = loadConfig();
  const app = await NestFactory.create(AppModule.register(cfg), { bufferLogs: true });
  configureApp(app, cfg);
  if (cfg.NODE_ENV !== 'production') SwaggerModule.setup('docs', app, buildOpenApi(app)); // docs are not exposed in production
  await app.listen(cfg.PORT, '0.0.0.0');
}
main().catch((e) => { console.error(e.message); process.exit(1); });
