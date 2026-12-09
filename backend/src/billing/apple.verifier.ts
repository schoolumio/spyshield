import { createPublicKey, verify, X509Certificate } from 'crypto';
import { VerifiedSubscription } from './google.verifier';

const b64u = (s: string) => Buffer.from(s, 'base64url');

/**
 * Verifies an App Store StoreKit 2 signed transaction (JWS, ES256) fully offline:
 * the x5c chain must lead to the configured Apple root CA, every certificate must be within validity and
 * correctly signed by its parent, and the JWS signature must verify with the leaf key.
 */
export class AppleTransactionVerifier {
  constructor(private readonly rootPem: string, private readonly bundleId: string) {}

  isConfigured() { return !!this.rootPem; }

  verify(jws: string, now = Date.now()): VerifiedSubscription & { transactionId: string } {
    if (!this.rootPem) throw new Error('Apple root CA is not configured');
    const parts = jws.split('.');
    if (parts.length !== 3) throw new Error('Malformed JWS');
    const header = JSON.parse(b64u(parts[0]).toString('utf8'));
    if (header.alg !== 'ES256' || !Array.isArray(header.x5c) || header.x5c.length < 2) throw new Error('Unsupported JWS header');

    const chain = (header.x5c as string[]).map((c) => new X509Certificate(Buffer.from(c, 'base64')));
    const root = new X509Certificate(this.rootPem);
    const last = chain[chain.length - 1];
    if (last.fingerprint256 !== root.fingerprint256) throw new Error('Certificate chain does not end at the Apple root');
    for (let i = 0; i < chain.length; i++) {
      const c = chain[i];
      if (now < new Date(c.validFrom).getTime() || now > new Date(c.validTo).getTime()) throw new Error('Certificate outside validity period');
      const issuerKey = i + 1 < chain.length ? chain[i + 1].publicKey : root.publicKey;
      if (!c.verify(issuerKey)) throw new Error('Certificate signature invalid');
    }

    const ok = verify('sha256', Buffer.from(`${parts[0]}.${parts[1]}`), { key: createPublicKey(chain[0].publicKey.export({ type: 'spki', format: 'pem' })), dsaEncoding: 'ieee-p1363' }, b64u(parts[2]));
    if (!ok) throw new Error('JWS signature invalid');

    const tx = JSON.parse(b64u(parts[1]).toString('utf8'));
    if (tx.bundleId !== this.bundleId) throw new Error('Bundle ID mismatch');
    const expiresAt = tx.expiresDate ? new Date(Number(tx.expiresDate)) : null;
    const revoked = !!tx.revocationDate;
    return {
      productId: String(tx.productId), transactionId: String(tx.originalTransactionId ?? tx.transactionId),
      state: revoked ? 'REVOKED' : expiresAt && expiresAt.getTime() > now ? 'ACTIVE' : 'EXPIRED',
      expiresAt, premium: !revoked && !!expiresAt && expiresAt.getTime() > now,
    };
  }
}
