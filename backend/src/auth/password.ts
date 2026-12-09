import { randomBytes, scrypt, timingSafeEqual, ScryptOptions } from 'crypto';

const N = 2 ** 15, R = 8, P = 1, KEYLEN = 64;
const OPTS: ScryptOptions = { N, r: R, p: P, maxmem: 128 * N * R * 2 };

function derive(password: string, salt: Buffer, opts: ScryptOptions = OPTS, keylen = KEYLEN): Promise<Buffer> {
  return new Promise((res, rej) => scrypt(password.normalize('NFKC'), salt, keylen, opts, (e, k) => (e ? rej(e) : res(k))));
}

export async function hashPassword(password: string): Promise<string> {
  const salt = randomBytes(16);
  const key = await derive(password, salt);
  return `scrypt$${N}$${R}$${P}$${salt.toString('base64')}$${key.toString('base64')}`;
}

export async function verifyPassword(password: string, stored: string): Promise<boolean> {
  const [alg, n, r, p, salt, key] = stored.split('$');
  if (alg !== 'scrypt' || !salt || !key) return false;
  const expected = Buffer.from(key, 'base64');
  const n_ = Number(n), r_ = Number(r), p_ = Number(p);
  const got = await derive(password, Buffer.from(salt, 'base64'), { N: n_, r: r_, p: p_, maxmem: 128 * n_ * r_ * 2 }, expected.length);
  return got.length === expected.length && timingSafeEqual(got, expected);
}

/** Verified against when the account does not exist, so response time does not reveal registration. */
export const DUMMY_HASH = 'scrypt$32768$8$1$AAAAAAAAAAAAAAAAAAAAAA==$' + Buffer.alloc(64).toString('base64');

const COMMON = new Set(['password1234', '123456789012', 'qwertyuiop12', 'letmein12345', 'spyshield1234']);
export function passwordProblem(pw: string): string | null {
  if (pw.length < 12) return 'Password must be at least 12 characters';
  if (pw.length > 128) return 'Password must be at most 128 characters';
  if (COMMON.has(pw.toLowerCase())) return 'Password is too common';
  if (/^(.)\1+$/.test(pw)) return 'Password is too repetitive';
  return null;
}
