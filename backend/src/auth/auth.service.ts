import { ConflictException, Inject, Injectable, UnauthorizedException, BadRequestException } from '@nestjs/common';
import { createHash, randomBytes, randomUUID } from 'crypto';
import * as jwt from 'jsonwebtoken';
import { Pool } from 'pg';
import { AuditService } from '../audit/audit.service';
import { AppConfig, CONFIG } from '../config';
import { PG } from '../db/db.module';
import { DUMMY_HASH, hashPassword, passwordProblem, verifyPassword } from './password';

export interface TokenPair { accessToken: string; refreshToken: string; expiresIn: number }
export interface AccessClaims { sub: string }

const sha256 = (s: string) => createHash('sha256').update(s).digest('hex');

@Injectable()
export class AuthService {
  constructor(@Inject(PG) private readonly pool: Pool, @Inject(CONFIG) private readonly cfg: AppConfig, private readonly audit: AuditService) {}

  async register(email: string, password: string, ip?: string): Promise<TokenPair> {
    const problem = passwordProblem(password);
    if (problem) throw new BadRequestException(problem);
    const hash = await hashPassword(password);
    try {
      const { rows } = await this.pool.query('INSERT INTO users(email, password_hash) VALUES ($1,$2) RETURNING id', [email.trim(), hash]);
      const id = rows[0].id as string;
      await this.pool.query('INSERT INTO consents(user_id) VALUES ($1)', [id]);
      await this.pool.query('INSERT INTO entitlements(user_id) VALUES ($1)', [id]);
      await this.audit.log('auth.register', { userId: id, ip });
      return this.issue(id, randomUUID());
    } catch (e) {
      if ((e as { code?: string }).code === '23505') throw new ConflictException('Unable to create account with those details');
      throw e;
    }
  }

  async login(email: string, password: string, ip?: string): Promise<TokenPair> {
    const { rows } = await this.pool.query('SELECT id, password_hash FROM users WHERE email = $1', [email.trim()]);
    const user = rows[0] as { id: string; password_hash: string } | undefined;
    const ok = await verifyPassword(password, user?.password_hash ?? DUMMY_HASH);
    if (!user || !ok) {
      await this.audit.log('auth.login_failed', { userId: user?.id ?? null, ip });
      throw new UnauthorizedException('Invalid email or password');
    }
    await this.audit.log('auth.login', { userId: user.id, ip });
    return this.issue(user.id, randomUUID());
  }

  /**
   * Refresh-token rotation with reuse detection: every refresh retires the presented token. Presenting an
   * already-retired token means it was copied, so the entire token family is revoked.
   */
  async refresh(refreshToken: string, ip?: string): Promise<TokenPair> {
    const hash = sha256(refreshToken);
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      const { rows } = await client.query('SELECT id, user_id, family_id, expires_at, revoked_at FROM refresh_tokens WHERE token_hash = $1 FOR UPDATE', [hash]);
      const t = rows[0] as { id: string; user_id: string; family_id: string; expires_at: Date; revoked_at: Date | null } | undefined;
      if (!t) { await client.query('ROLLBACK'); throw new UnauthorizedException('Invalid refresh token'); }
      if (t.revoked_at) {
        await client.query('UPDATE refresh_tokens SET revoked_at = now() WHERE family_id = $1 AND revoked_at IS NULL', [t.family_id]);
        await client.query('COMMIT');
        await this.audit.log('auth.refresh_reuse_detected', { userId: t.user_id, ip });
        throw new UnauthorizedException('Invalid refresh token');
      }
      if (t.expires_at.getTime() < Date.now()) { await client.query('ROLLBACK'); throw new UnauthorizedException('Refresh token expired'); }
      await client.query('UPDATE refresh_tokens SET revoked_at = now() WHERE id = $1', [t.id]);
      const pair = await this.issue(t.user_id, t.family_id, client);
      await client.query('COMMIT');
      return pair;
    } catch (e) {
      await client.query('ROLLBACK').catch(() => undefined);
      throw e;
    } finally {
      client.release();
    }
  }

  async logout(refreshToken: string): Promise<void> {
    await this.pool.query(
      `UPDATE refresh_tokens SET revoked_at = now() WHERE family_id = (SELECT family_id FROM refresh_tokens WHERE token_hash = $1) AND revoked_at IS NULL`,
      [sha256(refreshToken)],
    );
  }

  verifyAccess(token: string): AccessClaims {
    try {
      const opts = { algorithms: ['HS256' as const], issuer: this.cfg.JWT_ISSUER };
      let p: jwt.JwtPayload;
      try {
        p = jwt.verify(token, this.cfg.JWT_SECRET, opts) as jwt.JwtPayload;
      } catch (e) {
        // Key rotation: tokens signed with the previous secret stay valid until they expire (short TTL).
        if (!this.cfg.JWT_SECRET_PREVIOUS) throw e;
        p = jwt.verify(token, this.cfg.JWT_SECRET_PREVIOUS, opts) as jwt.JwtPayload;
      }
      if (typeof p.sub !== 'string') throw new Error('no sub');
      return { sub: p.sub };
    } catch {
      throw new UnauthorizedException();
    }
  }

  private async issue(userId: string, familyId: string, db: { query: Pool['query'] } = this.pool): Promise<TokenPair> {
    const refreshToken = randomBytes(48).toString('base64url');
    const expires = new Date(Date.now() + this.cfg.REFRESH_TOKEN_TTL_DAYS * 86_400_000);
    await db.query('INSERT INTO refresh_tokens(user_id, family_id, token_hash, expires_at) VALUES ($1,$2,$3,$4)', [userId, familyId, sha256(refreshToken), expires]);
    const accessToken = jwt.sign({}, this.cfg.JWT_SECRET, { algorithm: 'HS256', subject: userId, issuer: this.cfg.JWT_ISSUER, expiresIn: this.cfg.ACCESS_TOKEN_TTL_SECONDS });
    return { accessToken, refreshToken, expiresIn: this.cfg.ACCESS_TOKEN_TTL_SECONDS };
  }
}


