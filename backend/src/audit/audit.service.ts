import { Global, Inject, Injectable, Module } from '@nestjs/common';
import { createHmac } from 'crypto';
import { Pool } from 'pg';
import { AppConfig, CONFIG } from '../config';
import { PG } from '../db/db.module';

@Injectable()
export class AuditService {
  constructor(@Inject(PG) private readonly pool: Pool, @Inject(CONFIG) private readonly cfg: AppConfig) {}

  /** Pseudonymise: keyed hash so raw IPs are never stored, yet repeated abuse remains correlatable. */
  hashIp(ip?: string): string | null {
    return ip ? createHmac('sha256', this.cfg.AUDIT_HMAC_KEY).update(ip).digest('hex').slice(0, 32) : null;
  }

  /** Never throws: auditing must not break the request it records. Never put secrets or content in meta. */
  async log(action: string, opts: { userId?: string | null; ip?: string; meta?: Record<string, unknown> } = {}): Promise<void> {
    try {
      await this.pool.query('INSERT INTO audit_log(user_id, action, ip_hash, meta) VALUES ($1,$2,$3,$4)', [
        opts.userId ?? null, action, this.hashIp(opts.ip), JSON.stringify(opts.meta ?? {}),
      ]);
    } catch { /* swallow */ }
  }
}

@Global()
@Module({ providers: [AuditService], exports: [AuditService] })
export class AuditModule {}
