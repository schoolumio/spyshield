import { Inject, Injectable, NotFoundException } from '@nestjs/common';
import { Pool } from 'pg';
import { AuditService } from '../audit/audit.service';
import { PG } from '../db/db.module';

export interface ConsentState { analytics: boolean; sync: boolean; assistant: boolean }

@Injectable()
export class AccountService {
  constructor(@Inject(PG) private readonly pool: Pool, private readonly audit: AuditService) {}

  async me(userId: string) {
    const { rows } = await this.pool.query(
      `SELECT u.id, u.email, u.created_at, e.premium, e.expires_at FROM users u LEFT JOIN entitlements e ON e.user_id = u.id WHERE u.id = $1`, [userId]);
    const r = rows[0];
    if (!r) throw new NotFoundException();
    const active = !!r.premium && (!r.expires_at || r.expires_at.getTime() > Date.now());
    return { id: r.id, email: r.email, createdAt: r.created_at, entitlement: { premium: active, expiresAt: r.expires_at ?? null } };
  }

  async isPremium(userId: string): Promise<boolean> {
    const { rows } = await this.pool.query('SELECT premium, expires_at FROM entitlements WHERE user_id = $1', [userId]);
    const r = rows[0];
    return !!r && r.premium && (!r.expires_at || r.expires_at.getTime() > Date.now());
  }

  async consents(userId: string): Promise<ConsentState> {
    const { rows } = await this.pool.query('SELECT analytics, sync, assistant FROM consents WHERE user_id = $1', [userId]);
    return rows[0] ?? { analytics: false, sync: false, assistant: false };
  }

  /** Records each change in consent_log so we can evidence what the user agreed to and when. */
  async setConsents(userId: string, next: ConsentState, ip?: string): Promise<ConsentState> {
    const prev = await this.consents(userId);
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      await client.query(
        `INSERT INTO consents(user_id, analytics, sync, assistant, updated_at) VALUES ($1,$2,$3,$4, now())
         ON CONFLICT (user_id) DO UPDATE SET analytics = $2, sync = $3, assistant = $4, updated_at = now()`,
        [userId, next.analytics, next.sync, next.assistant]);
      for (const k of ['analytics', 'sync', 'assistant'] as const) {
        if (prev[k] !== next[k]) await client.query('INSERT INTO consent_log(user_id, purpose, granted) VALUES ($1,$2,$3)', [userId, k, next[k]]);
      }
      if (!next.sync) await client.query('DELETE FROM synced_incidents WHERE user_id = $1', [userId]); // withdrawing consent erases synced data
      await client.query('COMMIT');
    } catch (e) { await client.query('ROLLBACK'); throw e; } finally { client.release(); }
    await this.audit.log('consent.updated', { userId, ip, meta: next as unknown as Record<string, unknown> });
    return next;
  }

  async registerDevice(userId: string, d: { platform: 'android' | 'ios'; pushToken: string; appVersion: string }) {
    await this.pool.query(
      `INSERT INTO devices(user_id, platform, push_token, app_version) VALUES ($1,$2,$3,$4)
       ON CONFLICT (user_id, push_token) DO UPDATE SET app_version = $4, platform = $2, updated_at = now()`,
      [userId, d.platform, d.pushToken, d.appVersion]);
  }

  /** GDPR/NDPA-style portability: everything we hold about the user, excluding secrets (token hashes, push tokens). */
  async export(userId: string, ip?: string) {
    const q = async (sql: string) => (await this.pool.query(sql, [userId])).rows;
    const data = {
      exportedAt: new Date().toISOString(),
      account: (await q('SELECT id, email, created_at FROM users WHERE id = $1'))[0],
      consents: (await q('SELECT analytics, sync, assistant, updated_at FROM consents WHERE user_id = $1'))[0],
      consentHistory: await q('SELECT purpose, granted, at FROM consent_log WHERE user_id = $1 ORDER BY at'),
      entitlement: (await q('SELECT premium, source, product_id, expires_at FROM entitlements WHERE user_id = $1'))[0],
      purchases: await q('SELECT platform, product_id, state, expires_at, verified_at FROM purchases WHERE user_id = $1'),
      devices: await q('SELECT platform, app_version, updated_at FROM devices WHERE user_id = $1'),
      syncedIncidents: await q('SELECT id, ts, classification, phase, source, indicators FROM synced_incidents WHERE user_id = $1 ORDER BY ts'),
      auditTrail: await q('SELECT at, action FROM audit_log WHERE user_id = $1 ORDER BY at'),
    };
    await this.audit.log('account.export', { userId, ip });
    return data;
  }

  /** Hard-deletes the account; all user tables cascade. A minimal anonymised audit record remains. */
  async deleteAccount(userId: string, ip?: string): Promise<void> {
    const { rowCount } = await this.pool.query('DELETE FROM users WHERE id = $1', [userId]);
    if (!rowCount) throw new NotFoundException();
    await this.pool.query('UPDATE audit_log SET user_id = NULL, meta = \'{}\' WHERE user_id = $1', [userId]);
    await this.audit.log('account.deleted', { ip });
  }
}
