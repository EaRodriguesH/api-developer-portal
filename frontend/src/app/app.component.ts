import { Component, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { PortalApiService } from './api.service';
import {
  ApiKeySummary,
  DeveloperApp,
  quotaUtilizationPercent,
  UsageSummary,
  WebhookDelivery,
  WebhookEndpoint
} from './models';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="container">
      <header>
        <div>
          <h1 style="margin:0;font-size:22px">API Developer Portal</h1>
          <small style="color:var(--muted)">API keys &amp; rotation, Redis distributed rate limits &amp; quotas, usage metering, HMAC webhooks &amp; <a href="/swagger-ui.html" target="_blank">OpenAPI</a></small>
        </div>
        <div class="row">
          <input type="password" [(ngModel)]="adminKeyInput" placeholder="Enter X-Admin-Key" />
          <button (click)="connect()">Connect</button>
        </div>
      </header>

      @if (errorMsg()) { <div class="error">{{ errorMsg() }}</div> }
      @if (okMsg()) { <div class="ok">{{ okMsg() }}</div> }
      @if (lastIssuedRawKey()) {
        <div class="card" style="border-color:#059669">
          <strong>New API Key (shown once):</strong> <code>{{ lastIssuedRawKey() }}</code>
        </div>
      }

      <div class="card">
        <h3 style="margin-top:0">Create Developer App</h3>
        <div class="row">
          <input [(ngModel)]="appCode" placeholder="APP-PARTNER" />
          <input [(ngModel)]="appName" placeholder="Partner App" />
          <input [(ngModel)]="ownerEmail" placeholder="dev@partner.io" />
          <select [(ngModel)]="planTier">
            <option value="FREE">FREE</option>
            <option value="PRO">PRO</option>
            <option value="ENTERPRISE">ENTERPRISE</option>
          </select>
          <input type="number" [(ngModel)]="rateLimitPerMin" placeholder="Req/min" />
          <input type="number" [(ngModel)]="monthlyQuota" placeholder="Monthly quota" />
          <button (click)="createApp()">Create App</button>
        </div>
      </div>

      <div class="card">
        <h3 style="margin-top:0">Apps</h3>
        <table>
          <thead><tr><th>Code</th><th>Name</th><th>Plan</th><th>Rate/min</th><th>Monthly Quota</th><th>Action</th></tr></thead>
          <tbody>
            @for (a of apps(); track a.id) {
              <tr>
                <td><strong>{{ a.appCode }}</strong></td>
                <td>{{ a.name }}</td>
                <td>{{ a.planTier }}</td>
                <td>{{ a.rateLimitPerMin }}</td>
                <td>{{ a.currentMonthUsage }} / {{ a.monthlyQuota }} ({{ pct(a.currentMonthUsage, a.monthlyQuota) }}%)</td>
                <td><button class="secondary" (click)="selectApp(a.appCode)">Manage</button></td>
              </tr>
            }
          </tbody>
        </table>
      </div>

      @if (selectedApp(); as code) {
        <div class="card">
          <h3 style="margin-top:0">API Keys for {{ code }}</h3>
          <div class="row" style="margin-bottom:12px">
            <input [(ngModel)]="keyLabel" placeholder="Key label" />
            <button (click)="issueKey(code)">Issue Key</button>
          </div>
          <table>
            <thead><tr><th>Key ID</th><th>Prefix</th><th>Label</th><th>Status</th><th>Actions</th></tr></thead>
            <tbody>
              @for (k of keys(); track k.keyId) {
                <tr>
                  <td>{{ k.keyId }}</td>
                  <td><code>{{ k.keyPrefix }}...</code></td>
                  <td>{{ k.label }}</td>
                  <td><strong>{{ k.status }}</strong></td>
                  <td class="row">
                    @if (k.status === 'ACTIVE') {
                      <button class="secondary" (click)="rotateKey(k.keyId)">Rotate (60m grace)</button>
                    }
                    @if (k.status !== 'REVOKED') {
                      <button class="danger" (click)="revokeKey(k.keyId)">Revoke</button>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>

        <div class="card">
          <h3 style="margin-top:0">Gateway Test &amp; Metering</h3>
          <div class="row">
            <input [(ngModel)]="testRawKey" placeholder="Paste issued dpk_live_... key" style="min-width:280px" />
            <input [(ngModel)]="testResource" placeholder="orders" />
            <button (click)="callGateway()">Call Metered Endpoint</button>
          </div>
          @if (gatewayStatus()) { <div style="margin-top:8px"><code>{{ gatewayStatus() }}</code></div> }
          @if (usage(); as u) {
            <p>Billing Month <strong>{{ u.billingMonth }}</strong>: {{ u.usedCalls }} / {{ u.monthlyQuota }} calls ({{ u.remainingQuota }} remaining)</p>
          }
        </div>

        <div class="card">
          <h3 style="margin-top:0">Signed Webhooks (HMAC-SHA256) for {{ code }}</h3>
          <div class="row" style="margin-bottom:12px">
            <input [(ngModel)]="webhookUrl" placeholder="https://example.com/webhooks" style="min-width:300px" />
            <button (click)="addWebhook(code)">Register Webhook</button>
          </div>
          <table>
            <thead><tr><th>Endpoint ID</th><th>Target URL</th><th>Signing Secret</th></tr></thead>
            <tbody>
              @for (w of webhooks(); track w.endpointId) {
                <tr><td>{{ w.endpointId }}</td><td>{{ w.targetUrl }}</td><td><code>{{ w.signingSecret }}</code></td></tr>
              }
            </tbody>
          </table>
          @if (deliveries().length > 0) {
            <h4>Recent Deliveries</h4>
            <table>
              <thead><tr><th>Delivery</th><th>Event</th><th>Status</th><th>Attempts</th><th>HTTP</th></tr></thead>
              <tbody>
                @for (d of deliveries(); track d.deliveryId) {
                  <tr><td>{{ d.deliveryId }}</td><td>{{ d.eventType }}</td><td>{{ d.status }}</td><td>{{ d.attempts }}</td><td>{{ d.lastHttpStatus ?? '-' }}</td></tr>
                }
              </tbody>
            </table>
          }
        </div>
      }
    </div>
  `
})
export class AppComponent {
  adminKeyInput = '';
  apps = signal<DeveloperApp[]>([]);
  selectedApp = signal<string | null>(null);
  keys = signal<ApiKeySummary[]>([]);
  usage = signal<UsageSummary | null>(null);
  webhooks = signal<WebhookEndpoint[]>([]);
  deliveries = signal<WebhookDelivery[]>([]);
  lastIssuedRawKey = signal('');
  gatewayStatus = signal('');
  errorMsg = signal('');
  okMsg = signal('');

  appCode = '';
  appName = '';
  ownerEmail = '';
  planTier = 'PRO';
  rateLimitPerMin = 60;
  monthlyQuota = 10000;

  keyLabel = 'Production key';
  testRawKey = '';
  testResource = 'orders';
  webhookUrl = '';

  constructor(private readonly api: PortalApiService) {}

  pct(used: number, quota: number): number {
    return quotaUtilizationPercent(used, quota);
  }

  connect(): void {
    this.api.setAdminKey(this.adminKeyInput);
    this.loadApps();
  }

  loadApps(): void {
    this.errorMsg.set('');
    this.api.listApps().subscribe({
      next: (list) => this.apps.set(list),
      error: (e) => this.errorMsg.set(e?.error?.detail ?? 'Unauthorized or backend unreachable')
    });
  }

  createApp(): void {
    this.errorMsg.set('');
    this.okMsg.set('');
    this.api.createApp({
      appCode: this.appCode,
      name: this.appName,
      ownerEmail: this.ownerEmail,
      planTier: this.planTier,
      rateLimitPerMin: Number(this.rateLimitPerMin),
      monthlyQuota: Number(this.monthlyQuota)
    }).subscribe({
      next: (a) => {
        this.okMsg.set(`App ${a.appCode} created`);
        this.appCode = '';
        this.appName = '';
        this.loadApps();
        this.selectApp(a.appCode);
      },
      error: (e) => this.errorMsg.set(e?.error?.detail ?? 'Failed to create app')
    });
  }

  selectApp(code: string): void {
    this.selectedApp.set(code);
    this.api.listKeys(code).subscribe({ next: (d) => this.keys.set(d), error: () => {} });
    this.api.getUsage(code).subscribe({ next: (u) => this.usage.set(u), error: () => {} });
    this.api.listWebhooks(code).subscribe({ next: (w) => this.webhooks.set(w), error: () => {} });
    this.api.listDeliveries(code).subscribe({ next: (d) => this.deliveries.set(d), error: () => {} });
  }

  issueKey(code: string): void {
    this.errorMsg.set('');
    this.api.issueKey(code, this.keyLabel).subscribe({
      next: (k) => {
        this.lastIssuedRawKey.set(k.rawApiKey);
        this.testRawKey = k.rawApiKey;
        this.selectApp(code);
      },
      error: (e) => this.errorMsg.set(e?.error?.detail ?? 'Failed to issue key')
    });
  }

  rotateKey(keyId: string): void {
    const code = this.selectedApp();
    if (!code) return;
    this.api.rotateKey(keyId, 60).subscribe({
      next: (r) => {
        this.lastIssuedRawKey.set(r.newKey.rawApiKey);
        this.testRawKey = r.newKey.rawApiKey;
        this.okMsg.set(`Key ${keyId} rotated with 60m grace period`);
        this.selectApp(code);
      },
      error: (e) => this.errorMsg.set(e?.error?.detail ?? 'Failed to rotate key')
    });
  }

  revokeKey(keyId: string): void {
    const code = this.selectedApp();
    if (!code) return;
    this.api.revokeKey(keyId).subscribe({
      next: () => {
        this.okMsg.set(`Key ${keyId} revoked`);
        this.selectApp(code);
      },
      error: (e) => this.errorMsg.set(e?.error?.detail ?? 'Failed to revoke key')
    });
  }

  callGateway(): void {
    this.gatewayStatus.set('');
    this.api.testGatewayCall(this.testRawKey, this.testResource).subscribe({
      next: (resp) => {
        const rem = resp.headers.get('X-RateLimit-Remaining');
        const qRem = resp.headers.get('X-Quota-Remaining');
        this.gatewayStatus.set(`HTTP ${resp.status} | RateLimit-Remaining=${rem} | Quota-Remaining=${qRem}`);
        const code = this.selectedApp();
        if (code) this.selectApp(code);
      },
      error: (e) => {
        this.gatewayStatus.set(`HTTP ${e.status}: ${e?.error?.detail ?? 'Request rejected'}`);
      }
    });
  }

  addWebhook(code: string): void {
    this.errorMsg.set('');
    this.api.registerWebhook(code, this.webhookUrl).subscribe({
      next: (w) => {
        this.okMsg.set(`Webhook ${w.endpointId} registered (secret: ${w.signingSecret})`);
        this.webhookUrl = '';
        this.selectApp(code);
      },
      error: (e) => this.errorMsg.set(e?.error?.detail ?? 'Failed to register webhook')
    });
  }
}
