import { BadGatewayException, Body, ConflictException, Controller, HttpCode, Inject, Post, Injectable, Module, ServiceUnavailableException, UnprocessableEntityException, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { createHash } from 'crypto';
import { IsString, MaxLength, MinLength } from 'class-validator';
import { Pool } from 'pg';
import { AuditService } from '../audit/audit.service';
import { AuthGuard, ClientIp, UserId } from '../auth/auth.guard';
import { AppConfig, CONFIG } from '../config';
import { PG } from '../db/db.module';
import { PushService } from '../push/push.module';
import { AppleTransactionVerifier } from './apple.verifier';
import { GooglePlayVerifier, VerifiedSubscription } from './google.verifier';

export class GoogleVerifyDto {
  @IsString() @MinLength(3) @MaxLength(128) productId!: string;
  @IsString() @MinLength(10) @MaxLength(4096) purchaseToken!: string;
}
export class AppleVerifyDto {
  @IsString() @MinLength(20) @MaxLength(20000) signedTransaction!: string;
}

export const GOOGLE = Symbol('GOOGLE_VERIFIER');
export const APPLE = Symbol('APPLE_VERIFIER');

@Injectable()
export class EntitlementService {
  constructor(@Inject(PG) private readonly pool: Pool, @Inject(CONFIG) private readonly cfg: AppConfig, private readonly audit: AuditService, private readonly push: PushService) {}

  allowedProducts() { return new Set(this.cfg.PREMIUM_PRODUCT_IDS.split(',').map((s) => s.trim()).filter(Boolean)); }

  async grant(userId: string, platform: 'google' | 'apple', rawToken: string, sub: VerifiedSubscription, ip?: string) {
    if (!this.allowedProducts().has(sub.productId)) throw new UnprocessableEntityException('Unknown product');
    const tokenHash = createHash('sha256').update(rawToken).digest('hex');
    const owner = await this.pool.query('SELECT user_id FROM purchases WHERE token_hash = $1', [tokenHash]);
    if (owner.rows[0] && owner.rows[0].user_id !== userId) throw new ConflictException('This purchase is linked to another account');
    await this.pool.query(
      `INSERT INTO purchases(user_id, platform, product_id, token_hash, state, expires_at) VALUES ($1,$2,$3,$4,$5,$6)
       ON CONFLICT (token_hash) DO UPDATE SET state = $5, expires_at = $6, verified_at = now()`,
      [userId, platform, sub.productId, tokenHash, sub.state, sub.expiresAt]);
    await this.pool.query(
      `INSERT INTO entitlements(user_id, premium, source, product_id, expires_at, updated_at) VALUES ($1,$2,$3,$4,$5, now())
       ON CONFLICT (user_id) DO UPDATE SET premium = $2, source = $3, product_id = $4, expires_at = $5, updated_at = now()`,
      [userId, sub.premium, platform, sub.productId, sub.expiresAt]);
    await this.audit.log('billing.verified', { userId, ip, meta: { platform, productId: sub.productId, state: sub.state } });
    void this.push.notice(userId, 'subscription_update');
    return { premium: sub.premium, expiresAt: sub.expiresAt };
  }
}

@ApiTags('billing')
@ApiBearerAuth()
@UseGuards(AuthGuard)
@Controller('v1/billing')
export class BillingController {
  constructor(private readonly ent: EntitlementService, @Inject(GOOGLE) private readonly google: GooglePlayVerifier, @Inject(APPLE) private readonly apple: AppleTransactionVerifier) {}

  /** Server-side verification with the Google Play Developer API. Never trusts the client's claim. */
  @Post('google/verify') @HttpCode(200)
  async verifyGoogle(@UserId() uid: string, @Body() b: GoogleVerifyDto, @ClientIp() ip: string) {
    if (!this.google.isConfigured()) throw new ServiceUnavailableException('Purchase verification is not configured');
    let sub: VerifiedSubscription;
    try { sub = await this.google.verify(b.purchaseToken); } catch { throw new BadGatewayException('Could not verify purchase with Google Play'); }
    if (sub.productId !== b.productId) throw new UnprocessableEntityException('Product mismatch');
    return this.ent.grant(uid, 'google', b.purchaseToken, sub, ip);
  }

  /** Verifies an App Store StoreKit 2 signed transaction against Apple's root CA. */
  @Post('apple/verify') @HttpCode(200)
  async verifyApple(@UserId() uid: string, @Body() b: AppleVerifyDto, @ClientIp() ip: string) {
    if (!this.apple.isConfigured()) throw new ServiceUnavailableException('Purchase verification is not configured');
    let sub: VerifiedSubscription & { transactionId: string };
    try { sub = this.apple.verify(b.signedTransaction); } catch { throw new UnprocessableEntityException('Transaction could not be verified'); }
    return this.ent.grant(uid, 'apple', sub.transactionId, sub, ip);
  }
}

@Module({
  controllers: [BillingController],
  providers: [
    EntitlementService,
    { provide: GOOGLE, inject: [CONFIG], useFactory: (c: AppConfig) => new GooglePlayVerifier(c) },
    { provide: APPLE, inject: [CONFIG], useFactory: (c: AppConfig) => new AppleTransactionVerifier(c.APPLE_ROOT_CA_PEM, c.APPLE_BUNDLE_ID) },
  ],
  exports: [EntitlementService, GOOGLE, APPLE],
})
export class BillingModule {}
