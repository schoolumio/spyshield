import { Global, Inject, Injectable, Logger, Module } from '@nestjs/common';
import { GoogleAuth } from 'google-auth-library';
import { createPrivateKey, sign } from 'crypto';
import * as http2 from 'http2';
import { Pool } from 'pg';
import { AppConfig, CONFIG } from '../config';
import { PG } from '../db/db.module';

/** Mirrors the Android PushPolicy: pushes are account/subscription notices only, never detections. */
export const PUSH_TYPES = ['subscription_update', 'account_notice', 'security_tip'] as const;
export type PushType = (typeof PUSH_TYPES)[number];

export function buildPayload(type: PushType): { type: PushType } {
  if (!PUSH_TYPES.includes(type)) throw new Error('Push type not allowed');
  return { type }; // data-only; no user content, no call information
}

@Injectable()
export class PushService {
  private readonly log = new Logger(PushService.name);
  constructor(@Inject(PG) private readonly pool: Pool, @Inject(CONFIG) private readonly cfg: AppConfig) {}

  /** Best-effort: delivery failures are logged and never affect the caller. */
  async notice(userId: string, type: PushType): Promise<void> {
    try {
      const payload = buildPayload(type);
      const { rows } = await this.pool.query('SELECT platform, push_token FROM devices WHERE user_id = $1', [userId]);
      await Promise.all(rows.map((d) => (d.platform === 'android' ? this.fcm(d.push_token, payload) : this.apns(d.push_token, payload)).catch((e) => this.log.warn(`push failed: ${e.message}`))));
    } catch (e) { this.log.warn(`push skipped: ${(e as Error).message}`); }
  }

  /** Firebase Cloud Messaging HTTP v1 (Android). */
  private async fcm(token: string, data: Record<string, string>) {
    if (!this.cfg.FCM_PROJECT_ID) return;
    const auth = new GoogleAuth({ scopes: ['https://www.googleapis.com/auth/firebase.messaging'] });
    const at = await auth.getAccessToken();
    const res = await fetch(`https://fcm.googleapis.com/v1/projects/${this.cfg.FCM_PROJECT_ID}/messages:send`, {
      method: 'POST', headers: { Authorization: `Bearer ${at}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ message: { token, data, android: { priority: 'normal' } } }),
    });
    if (!res.ok) throw new Error(`FCM ${res.status}`);
  }

  /** Apple Push Notification service over HTTP/2 with a provider JWT (iOS). */
  private async apns(token: string, data: Record<string, string>) {
    const c = this.cfg;
    if (!c.APNS_KEY_ID || !c.APNS_TEAM_ID || !c.APNS_PRIVATE_KEY) return;
    const header = Buffer.from(JSON.stringify({ alg: 'ES256', kid: c.APNS_KEY_ID })).toString('base64url');
    const claims = Buffer.from(JSON.stringify({ iss: c.APNS_TEAM_ID, iat: Math.floor(Date.now() / 1000) })).toString('base64url');
    const sig = sign('sha256', Buffer.from(`${header}.${claims}`), { key: createPrivateKey(c.APNS_PRIVATE_KEY), dsaEncoding: 'ieee-p1363' }).toString('base64url');
    const host = c.NODE_ENV === 'production' ? 'https://api.push.apple.com' : 'https://api.sandbox.push.apple.com';
    await new Promise<void>((resolve, reject) => {
      const client = http2.connect(host);
      client.on('error', reject);
      const req = client.request({ ':method': 'POST', ':path': `/3/device/${token}`, authorization: `bearer ${header}.${claims}.${sig}`, 'apns-topic': c.APNS_TOPIC, 'apns-push-type': 'background', 'apns-priority': '5' });
      req.on('response', (h) => { (h[':status'] === 200 ? resolve : () => reject(new Error(`APNs ${h[':status']}`)))(); client.close(); });
      req.on('error', reject);
      req.end(JSON.stringify({ aps: { 'content-available': 1 }, ...data }));
    });
  }
}

@Global()
@Module({ providers: [PushService], exports: [PushService] })
export class PushModule {}
