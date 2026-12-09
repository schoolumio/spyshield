import { GoogleAuth } from 'google-auth-library';
import { AppConfig } from '../config';

export interface VerifiedSubscription { productId: string; premium: boolean; state: string; expiresAt: Date | null }
export type FetchLike = (url: string, init: { headers: Record<string, string> }) => Promise<{ ok: boolean; status: number; json(): Promise<any> }>;

/** Subscription states that still entitle the user to Premium (CANCELED = paid period not yet over). */
const ENTITLED = new Set(['SUBSCRIPTION_STATE_ACTIVE', 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD', 'SUBSCRIPTION_STATE_CANCELED']);

export class GooglePlayVerifier {
  constructor(
    private readonly cfg: Pick<AppConfig, 'GOOGLE_PLAY_PACKAGE_NAME' | 'GOOGLE_PLAY_SERVICE_ACCOUNT_JSON'>,
    private readonly fetchFn: FetchLike = fetch as unknown as FetchLike,
    private readonly tokenProvider?: () => Promise<string>,
  ) {}

  isConfigured() { return !!this.cfg.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON || !!this.tokenProvider; }

  private async token(): Promise<string> {
    if (this.tokenProvider) return this.tokenProvider();
    const auth = new GoogleAuth({ credentials: JSON.parse(this.cfg.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON), scopes: ['https://www.googleapis.com/auth/androidpublisher'] });
    const t = await auth.getAccessToken();
    if (!t) throw new Error('could not obtain Google access token');
    return t;
  }

  async verify(purchaseToken: string, now = Date.now()): Promise<VerifiedSubscription> {
    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(this.cfg.GOOGLE_PLAY_PACKAGE_NAME)}/purchases/subscriptionsv2/tokens/${encodeURIComponent(purchaseToken)}`;
    const res = await this.fetchFn(url, { headers: { Authorization: `Bearer ${await this.token()}` } });
    if (!res.ok) throw new Error(`Google Play responded ${res.status}`);
    const body = await res.json();
    const item = body.lineItems?.[0];
    if (!item?.productId) throw new Error('Unexpected Google Play response');
    const expiresAt = item.expiryTime ? new Date(item.expiryTime) : null;
    const state = String(body.subscriptionState ?? 'UNKNOWN');
    return { productId: item.productId, state, expiresAt, premium: ENTITLED.has(state) && !!expiresAt && expiresAt.getTime() > now };
  }
}
