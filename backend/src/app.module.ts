import { DynamicModule, Module } from '@nestjs/common';
import { APP_GUARD } from '@nestjs/core';
import { ThrottlerGuard, ThrottlerModule } from '@nestjs/throttler';
import { LoggerModule } from 'nestjs-pino';
import Redis from 'ioredis';
import { AccountModule } from './account/account.module';
import { AssistantModule } from './assistant/assistant.module';
import { AuditModule } from './audit/audit.service';
import { AuthModule } from './auth/auth.module';
import { BillingModule } from './billing/billing.module';
import { AppConfig, CONFIG } from './config';
import { DbModule } from './db/db.module';
import { OpsModule } from './ops/ops.module';
import { PushModule } from './push/push.module';
import { RedisThrottlerStorage } from './redis-throttler';
import { SyncModule } from './sync/sync.module';

@Module({})
export class AppModule {
  static register(cfg: AppConfig): DynamicModule {
    return {
      module: AppModule,
      imports: [
        LoggerModule.forRoot({
          pinoHttp: {
            level: cfg.NODE_ENV === 'test' ? 'silent' : 'info',
            // Credentials and tokens never reach logs.
            redact: { paths: ['req.headers.authorization', 'req.headers.cookie', 'req.body.password', 'req.body.refreshToken', 'req.body.purchaseToken', 'req.body.signedTransaction', 'req.body.pushToken', 'req.body.question'], censor: '[redacted]' },
            serializers: { req: (r) => ({ id: r.id, method: r.method, url: String(r.url).split('?')[0] }), res: (r) => ({ statusCode: r.statusCode }) },
          },
        }),
        ThrottlerModule.forRoot({
          throttlers: [{ limit: cfg.THROTTLE_DEFAULT_LIMIT, ttl: 60_000 }],
          ...(cfg.REDIS_URL ? { storage: new RedisThrottlerStorage(new Redis(cfg.REDIS_URL)) } : {}),
        }),
        DbModule, AuditModule, AuthModule, AccountModule, BillingModule, PushModule, SyncModule, AssistantModule, OpsModule,
      ],
      providers: [{ provide: CONFIG, useValue: cfg }, { provide: APP_GUARD, useClass: ThrottlerGuard }],
      exports: [CONFIG],
      global: true,
    };
  }
}
