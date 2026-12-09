import { ThrottlerStorage } from '@nestjs/throttler';
import Redis from 'ioredis';

/** Shared rate-limit counters so limits hold across multiple API instances. */
export class RedisThrottlerStorage implements ThrottlerStorage {
  constructor(private readonly redis: Redis) {}
  async increment(key: string, ttl: number, limit: number, blockDuration: number, throttlerName: string) {
    const k = `rl:${throttlerName}:${key}`;
    const blockKey = `${k}:blocked`;
    const blockedMs = await this.redis.pttl(blockKey);
    if (blockedMs > 0) return { totalHits: limit + 1, timeToExpire: 0, isBlocked: true, timeToBlockExpire: Math.ceil(blockedMs / 1000) };
    const hits = await this.redis.incr(k);
    if (hits === 1) await this.redis.pexpire(k, ttl);
    const ttlMs = await this.redis.pttl(k);
    const isBlocked = hits > limit;
    if (isBlocked && blockDuration > 0) await this.redis.set(blockKey, '1', 'PX', blockDuration);
    return { totalHits: hits, timeToExpire: Math.ceil(Math.max(ttlMs, 0) / 1000), isBlocked, timeToBlockExpire: isBlocked ? Math.ceil((blockDuration || ttlMs) / 1000) : 0 };
  }
}
