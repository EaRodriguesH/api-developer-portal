export interface DeveloperApp {
  id: number;
  appCode: string;
  name: string;
  ownerEmail: string;
  planTier: string;
  rateLimitPerMin: number;
  monthlyQuota: number;
  currentMonthUsage: number;
  active: boolean;
  createdAt: string;
}

export interface ApiKeySummary {
  keyId: string;
  keyPrefix: string;
  label: string;
  status: string;
  graceExpiresAt: string | null;
  revokedAt: string | null;
  createdAt: string;
}

export interface IssuedKey {
  keyId: string;
  appCode: string;
  keyPrefix: string;
  rawApiKey: string;
  label: string;
  status: string;
  createdAt: string;
}

export interface UsageSummary {
  appCode: string;
  billingMonth: string;
  usedCalls: number;
  monthlyQuota: number;
  remainingQuota: number;
  recentEvents: { id: number; keyId: string; endpoint: string; statusCode: number; latencyMs: number; createdAt: string }[];
}

export interface WebhookEndpoint {
  endpointId: string;
  targetUrl: string;
  signingSecret: string;
  active: boolean;
  createdAt: string;
}

export interface WebhookDelivery {
  deliveryId: string;
  eventType: string;
  status: string;
  attempts: number;
  lastHttpStatus: number | null;
  lastError: string | null;
  createdAt: string;
}

export function quotaUtilizationPercent(used: number, quota: number): number {
  if (quota <= 0 || used < 0) return 0;
  return Math.min(100, Math.round((used / quota) * 1000) / 10);
}

export function maskSecret(raw: string): string {
  if (!raw || raw.length <= 8) return '****';
  return `${raw.slice(0, 8)}...${raw.slice(-4)}`;
}
