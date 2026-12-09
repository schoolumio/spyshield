import { Global, Inject, Injectable, Module, OnApplicationShutdown } from '@nestjs/common';
import { Pool } from 'pg';
import { AppConfig, CONFIG } from '../config';

export const PG = Symbol('PG_POOL');

@Injectable()
class PoolCloser implements OnApplicationShutdown {
  constructor(@Inject(PG) private readonly pool: Pool) {}
  async onApplicationShutdown() { await this.pool.end(); }
}

@Global()
@Module({
  providers: [
    {
      provide: PG,
      inject: [CONFIG],
      useFactory: (cfg: AppConfig) =>
        new Pool({
          connectionString: cfg.DATABASE_URL,
          ssl: cfg.DATABASE_SSL ? { rejectUnauthorized: true } : undefined,
          max: 10,
          statement_timeout: 10_000,
        }),
    },
    PoolCloser,
  ],
  exports: [PG],
})
export class DbModule {}
