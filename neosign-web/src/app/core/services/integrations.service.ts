import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface WebhookSubscription {
  id: number;
  name: string;
  targetUrl: string;
  eventTypes: string[];
  active: boolean;
  secretHint: string;
  secretVersion: number;
  createdAt: string;
  updatedAt: string;
}

export interface WebhookSecretResponse {
  subscription: WebhookSubscription;
  /** Returned once on create and on rotate. It cannot be retrieved again. */
  secret: string;
}

export interface WebhookSubscriptionRequest {
  name: string;
  targetUrl: string;
  eventTypes: string[];
}

export interface WebhookDelivery {
  id: number;
  subscriptionId: number;
  eventUuid: string;
  eventType: string;
  status: string;
  attempts: number;
  lastHttpStatus: number | null;
  lastError: string | null;
  nextAttemptAt: string | null;
  deliveredAt: string | null;
  createdAt: string;
}

export type EmailChannel = 'NOTIFICATION' | 'INVITATION';

export interface EmailDelivery {
  channel: EmailChannel;
  id: number;
  requestId: number;
  type: string;
  status: string;
  attempts: number;
  /** Masked by the server, for example j***@example.com. */
  recipient: string;
  nextAttempt: string | null;
  sentAt: string | null;
  changedAt: string | null;
  lastError: string | null;
}

export interface EmailAttempt {
  attemptNumber: number;
  startedAt: string;
  outcome: string;
  errorSummary: string | null;
}

@Injectable({ providedIn: 'root' })
export class IntegrationsService {

  private readonly http = inject(HttpClient);

  private base(tenantId: number): string {
    return `/api/v1/workspaces/${tenantId}`;
  }

  // Webhooks

  listWebhooks(tenantId: number): Observable<WebhookSubscription[]> {
    return this.http.get<WebhookSubscription[]>(`${this.base(tenantId)}/webhooks`);
  }

  createWebhook(tenantId: number, body: WebhookSubscriptionRequest): Observable<WebhookSecretResponse> {
    return this.http.post<WebhookSecretResponse>(`${this.base(tenantId)}/webhooks`, body);
  }

  updateWebhook(tenantId: number, id: number, body: WebhookSubscriptionRequest): Observable<WebhookSubscription> {
    return this.http.put<WebhookSubscription>(`${this.base(tenantId)}/webhooks/${id}`, body);
  }

  setWebhookActive(tenantId: number, id: number, active: boolean): Observable<WebhookSubscription> {
    const action = active ? 'activate' : 'deactivate';
    return this.http.post<WebhookSubscription>(`${this.base(tenantId)}/webhooks/${id}/${action}`, {});
  }

  rotateWebhookSecret(tenantId: number, id: number): Observable<WebhookSecretResponse> {
    return this.http.post<WebhookSecretResponse>(`${this.base(tenantId)}/webhooks/${id}/rotate-secret`, {});
  }

  webhookDeliveries(tenantId: number, id: number): Observable<WebhookDelivery[]> {
    return this.http.get<WebhookDelivery[]>(`${this.base(tenantId)}/webhooks/${id}/deliveries`);
  }

  retryWebhookDelivery(tenantId: number, deliveryId: number): Observable<void> {
    return this.http.post<void>(`${this.base(tenantId)}/webhooks/deliveries/${deliveryId}/retry`, {});
  }

  // E-mail delivery

  listEmailDeliveries(tenantId: number, status: string, channel: string): Observable<EmailDelivery[]> {
    const params = [];
    if (status) params.push(`status=${encodeURIComponent(status)}`);
    if (channel) params.push(`channel=${encodeURIComponent(channel)}`);
    const query = params.length ? `?${params.join('&')}` : '';
    return this.http.get<EmailDelivery[]>(`${this.base(tenantId)}/email-deliveries${query}`);
  }

  emailAttempts(tenantId: number, channel: EmailChannel, id: number): Observable<EmailAttempt[]> {
    const segment = channel === 'INVITATION' ? 'invitations' : 'notifications';
    return this.http.get<EmailAttempt[]>(`${this.base(tenantId)}/email-deliveries/${segment}/${id}/attempts`);
  }

  retryEmailDelivery(tenantId: number, channel: EmailChannel, id: number): Observable<unknown> {
    const segment = channel === 'INVITATION' ? 'invitations' : 'notifications';
    return this.http.post(`${this.base(tenantId)}/email-deliveries/${segment}/${id}/retry`, {});
  }
}
