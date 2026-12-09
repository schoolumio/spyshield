import { Controller, Get, Headers, Inject, Injectable, Module, NotFoundException, ServiceUnavailableException, UnauthorizedException } from '@nestjs/common';
import { ApiExcludeController } from '@nestjs/swagger';
import { SkipThrottle } from '@nestjs/throttler';
import { timingSafeEqual } from 'crypto';
import { Pool } from 'pg';
import * as client from 'prom-client';
import { AppConfig, CONFIG } from '../config';
import { PG } from '../db/db.module';

export const registry = new client.Registry();
client.collectDefaultMetrics({ register: registry });
export const httpDuration = new client.Histogram({
  name: 'http_request_duration_seconds', help: 'HTTP request duration', labelNames: ['method', 'route', 'status'],
  buckets: [0.01, 0.05, 0.1, 0.3, 1, 3], registers: [registry],
});

@ApiExcludeController()
@SkipThrottle()
@Controller()
export class OpsController {
  constructor(@Inject(PG) private readonly pool: Pool, @Inject(CONFIG) private readonly cfg: AppConfig) {}

  @Get('healthz') live() { return { status: 'ok' }; }

  @Get('readyz') async ready() {
    try { await this.pool.query('SELECT 1'); return { status: 'ready' }; } catch { throw new ServiceUnavailableException({ status: 'database_unavailable' }); }
  }

  /** Disabled unless METRICS_TOKEN is set; compared in constant time. Contains no user data. */
  @Get('metrics') async metrics(@Headers('authorization') auth?: string) {
    const token = this.cfg.METRICS_TOKEN;
    if (!token) throw new NotFoundException();
    const given = Buffer.from((auth ?? '').replace(/^Bearer /, ''));
    const want = Buffer.from(token);
    if (given.length !== want.length || !timingSafeEqual(given, want)) throw new UnauthorizedException();
    return registry.metrics();
  }
}

@Module({ controllers: [OpsController] })
export class OpsModule {}
