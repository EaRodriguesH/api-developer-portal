import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders, HttpResponse } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  ApiKeySummary,
  DeveloperApp,
  IssuedKey,
  UsageSummary,
  WebhookDelivery,
  WebhookEndpoint
} from './models';

@Injectable({ providedIn: 'root' })
export class PortalApiService {
  private adminKey = '';

  constructor(private readonly http: HttpClient) {}

  setAdminKey(key: string): void {
    this.adminKey = key.trim();
  }

  private headers(): HttpHeaders {
    return new HttpHeaders({ 'X-Admin-Key': this.adminKey });
  }

  listApps(): Observable<DeveloperApp[]> {
    return this.http.get<DeveloperApp[]>('/api/v1/portal/apps', { headers: this.headers() });
  }

  createApp(body: {
    appCode: string;
    name: string;
    ownerEmail: string;
    planTier: string;
    rateLimitPerMin: number;
    monthlyQuota: number;
  }): Observable<DeveloperApp> {
    return this.http.post<DeveloperApp>('/api/v1/portal/apps', body, { headers: this.headers() });
  }

  listKeys(appCode: string): Observable<ApiKeySummary[]> {
    return this.http.get<ApiKeySummary[]>(`/api/v1/portal/apps/${encodeURIComponent(appCode)}/keys`, { headers: this.headers() });
  }

  issueKey(appCode: string, label: string): Observable<IssuedKey> {
    return this.http.post<IssuedKey>(`/api/v1/portal/apps/${encodeURIComponent(appCode)}/keys`, { label }, { headers: this.headers() });
  }

  rotateKey(keyId: string, gracePeriodMinutes: number): Observable<{ previousKey: ApiKeySummary; newKey: IssuedKey }> {
    return this.http.post<{ previousKey: ApiKeySummary; newKey: IssuedKey }>(
      `/api/v1/portal/keys/${encodeURIComponent(keyId)}/rotate`,
      { gracePeriodMinutes },
      { headers: this.headers() }
    );
  }

  revokeKey(keyId: string): Observable<ApiKeySummary> {
    return this.http.post<ApiKeySummary>(`/api/v1/portal/keys/${encodeURIComponent(keyId)}/revoke`, {}, { headers: this.headers() });
  }

  getUsage(appCode: string): Observable<UsageSummary> {
    return this.http.get<UsageSummary>(`/api/v1/portal/apps/${encodeURIComponent(appCode)}/usage`, { headers: this.headers() });
  }

  listWebhooks(appCode: string): Observable<WebhookEndpoint[]> {
    return this.http.get<WebhookEndpoint[]>(`/api/v1/portal/apps/${encodeURIComponent(appCode)}/webhooks`, { headers: this.headers() });
  }

  registerWebhook(appCode: string, targetUrl: string): Observable<WebhookEndpoint> {
    return this.http.post<WebhookEndpoint>(`/api/v1/portal/apps/${encodeURIComponent(appCode)}/webhooks`, { targetUrl }, { headers: this.headers() });
  }

  listDeliveries(appCode: string): Observable<WebhookDelivery[]> {
    return this.http.get<WebhookDelivery[]>(`/api/v1/portal/apps/${encodeURIComponent(appCode)}/webhooks/deliveries`, { headers: this.headers() });
  }

  testGatewayCall(rawApiKey: string, resource: string): Observable<HttpResponse<unknown>> {
    return this.http.get<unknown>(`/api/v1/gateway/data/${encodeURIComponent(resource)}`, {
      headers: new HttpHeaders({ 'X-API-Key': rawApiKey.trim() }),
      observe: 'response'
    });
  }
}
