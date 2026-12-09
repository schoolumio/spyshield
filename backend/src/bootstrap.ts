import { INestApplication, ValidationPipe } from '@nestjs/common';
import { DocumentBuilder, SwaggerModule } from '@nestjs/swagger';
import helmet from 'helmet';
import { Logger } from 'nestjs-pino';
import { AppConfig } from './config';

/** Shared by main.ts and the test suite so tests exercise the real pipeline. */
export function configureApp(app: INestApplication, cfg: AppConfig): void {
  if (cfg.TRUST_PROXY) (app.getHttpAdapter().getInstance() as { set: (k: string, v: unknown) => void }).set('trust proxy', 1);
  app.use(helmet());
  app.useGlobalPipes(new ValidationPipe({ whitelist: true, forbidNonWhitelisted: true, transform: true, stopAtFirstError: true }));
  app.useLogger(app.get(Logger));
  app.enableShutdownHooks();
}

export function buildOpenApi(app: INestApplication) {
  return SwaggerModule.createDocument(
    app,
    new DocumentBuilder().setTitle('SpyShield API').setVersion('1.0')
      .setDescription('Accounts, entitlements, consented sync and the optional assistant. Never receives call content, audio, contacts or app inventories.')
      .addBearerAuth().build(),
  );
}
