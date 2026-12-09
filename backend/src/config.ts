import { z } from 'zod';

const bool = z.enum(['true', 'false']).default('false').transform((v) => v === 'true');

const schema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'staging', 'production']).default('development'),
  PORT: z.coerce.number().int().default(3000),
  TRUST_PROXY: bool,
  DATABASE_URL: z.string().min(1),
  DATABASE_SSL: bool,
  REDIS_URL: z.string().optional().default(''),
  JWT_SECRET: z.string().min(32, 'JWT_SECRET must be at least 32 characters'),
  JWT_SECRET_PREVIOUS: z.string().min(32).optional().or(z.literal('').transform(() => undefined)),
  JWT_ISSUER: z.string().default('spyshield'),
  ACCESS_TOKEN_TTL_SECONDS: z.coerce.number().int().min(60).default(900),
  REFRESH_TOKEN_TTL_DAYS: z.coerce.number().int().min(1).default(30),
  AUDIT_HMAC_KEY: z.string().min(16, 'AUDIT_HMAC_KEY must be at least 16 characters'),
  METRICS_TOKEN: z.string().optional().default(''),
  THROTTLE_DEFAULT_LIMIT: z.coerce.number().int().default(120),
  THROTTLE_AUTH_LIMIT: z.coerce.number().int().default(10),
  GOOGLE_PLAY_PACKAGE_NAME: z.string().default('io.spyshield.app'),
  GOOGLE_PLAY_SERVICE_ACCOUNT_JSON: z.string().optional().default(''),
  PREMIUM_PRODUCT_IDS: z.string().default('spyshield_premium_monthly,spyshield_premium_yearly'),
  APPLE_BUNDLE_ID: z.string().default('io.spyshield.app'),
  APPLE_ROOT_CA_PEM: z.string().optional().default(''),
  FCM_PROJECT_ID: z.string().optional().default(''),
  APNS_TEAM_ID: z.string().optional().default(''),
  APNS_KEY_ID: z.string().optional().default(''),
  APNS_PRIVATE_KEY: z.string().optional().default(''),
  APNS_TOPIC: z.string().default('io.spyshield.app'),
  ANTHROPIC_API_KEY: z.string().optional().default(''),
  ASSISTANT_MODEL: z.string().default('claude-haiku-5-5'),
});

export type AppConfig = z.infer<typeof schema>;
export const CONFIG = Symbol('CONFIG');

/** Fails fast at boot with a readable message instead of running half-configured. */
export function loadConfig(env: NodeJS.ProcessEnv = process.env): AppConfig {
  const parsed = schema.safeParse(env);
  if (!parsed.success) {
    const msg = parsed.error.issues.map((i) => `${i.path.join('.')}: ${i.message}`).join('; ');
    throw new Error(`Invalid configuration: ${msg}`);
  }
  if (parsed.data.NODE_ENV === 'production' && /change-me|example|password/i.test(parsed.data.DATABASE_URL)) {
    throw new Error('Invalid configuration: DATABASE_URL looks like a placeholder');
  }
  return parsed.data;
}
