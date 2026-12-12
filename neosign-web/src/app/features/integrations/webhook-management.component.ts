import { Component, Input, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule, TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DestroyRef } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { TenantWorkspace } from '../../core/models/workspace.model';
import { ConfirmService } from '../../shared/ui/confirm.service';
import {
  IntegrationsService,
  WebhookDelivery,
  WebhookSubscription
} from '../../core/services/integrations.service';

const EVENT_OPTIONS: { code: string; label: string }[] = [
  { code: 'signing_request.created', label: 'Request created' },
  { code: 'signing_request.sent', label: 'Request sent' },
  { code: 'recipient.ready', label: 'Recipient ready' },
  { code: 'invitation.issued', label: 'Invitation issued' },
  { code: 'invitation.revoked', label: 'Invitation revoked' },
  { code: 'recipient.signed', label: 'Recipient signed' },
  { code: 'recipient.approved', label: 'Recipient approved' },
  { code: 'recipient.rejected', label: 'Recipient rejected' },
  { code: 'signing_request.completed', label: 'Request completed' },
  { code: 'signing_request.cancelled', label: 'Request cancelled' }
];

@Component({
  selector: 'app-webhook-management',
  standalone: true,
  imports: [CommonModule, FormsModule, TitleCasePipe],
  templateUrl: './webhook-management.component.html',
  styles: [`
    .wh-form { display: grid; gap: 0.85rem; }
    .wh-form fieldset { border: 1px solid var(--ns-border); border-radius: var(--ns-radius); padding: 0.75rem; display: grid; gap: 0.5rem; }
    .wh-form legend { font-size: 0.85rem; color: var(--ns-muted); padding: 0 0.3rem; }
    .wh-check { display: flex; align-items: center; gap: 0.5rem; }
    .wh-secret { display: grid; gap: 0.5rem; padding: 1rem; border-radius: var(--ns-radius); background: var(--ns-warning-soft, var(--ns-primary-soft)); border: 1px solid var(--ns-border); }
    .wh-secret code { overflow-wrap: anywhere; font-size: 0.85rem; }
    .wh-selected td { background: var(--ns-primary-soft); }
  `]
})
export class WebhookManagementComponent implements OnInit {

  @Input({ required: true }) workspace!: TenantWorkspace;

  private readonly api = inject(IntegrationsService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly confirm = inject(ConfirmService);

  readonly eventOptions = EVENT_OPTIONS;

  readonly subscriptions = signal<WebhookSubscription[]>([]);
  readonly selected = signal<WebhookSubscription | null>(null);
  readonly deliveries = signal<WebhookDelivery[]>([]);
  readonly revealedSecret = signal<string | null>(null);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');

  readonly canManage = computed(() => this.workspace.permissions.includes('WEBHOOK_MANAGE'));

  name = '';
  targetUrl = '';
  selectedEvents: Record<string, boolean> = {};

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.listWebhooks(this.workspace.tenantId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => {
          this.subscriptions.set(rows);
          this.loading.set(false);
          const current = this.selected();
          if (current) {
            const refreshed = rows.find(r => r.id === current.id) ?? null;
            this.selected.set(refreshed);
            if (refreshed) this.loadDeliveries(refreshed.id);
          }
        },
        error: err => this.fail(err)
      });
  }

  create(): void {
    const eventTypes = this.chosenEvents();
    if (!this.name.trim() || !this.targetUrl.trim() || eventTypes.length === 0) {
      this.error.set('Enter a name, an HTTPS target URL and at least one event.');
      return;
    }
    this.busy.set(true);
    this.api.createWebhook(this.workspace.tenantId, {
      name: this.name.trim(),
      targetUrl: this.targetUrl.trim(),
      eventTypes
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        this.revealedSecret.set(result.secret);
        this.notice.set('Subscription created. Copy the signing secret now; it will not be shown again.');
        this.name = '';
        this.targetUrl = '';
        this.selectedEvents = {};
        this.busy.set(false);
        this.load();
      },
      error: err => this.fail(err)
    });
  }

  select(sub: WebhookSubscription): void {
    this.selected.set(sub);
    this.loadDeliveries(sub.id);
  }

  toggleActive(sub: WebhookSubscription): void {
    this.busy.set(true);
    this.api.setWebhookActive(this.workspace.tenantId, sub.id, !sub.active)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.busy.set(false);
          this.notice.set(sub.active ? 'Subscription deactivated.' : 'Subscription activated.');
          this.load();
        },
        error: err => this.fail(err)
      });
  }

  async rotate(sub: WebhookSubscription): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Rotate signing secret?',
      message: 'The current secret stops working immediately. Update your receiver with the new secret before its next delivery.',
      confirmLabel: 'Rotate secret',
      danger: true
    });
    if (!ok) {
      return;
    }
    this.busy.set(true);
    this.api.rotateWebhookSecret(this.workspace.tenantId, sub.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: result => {
          this.revealedSecret.set(result.secret);
          this.notice.set('Secret rotated. Copy the new secret now; it will not be shown again.');
          this.busy.set(false);
          this.load();
        },
        error: err => this.fail(err)
      });
  }

  dismissSecret(): void {
    this.revealedSecret.set(null);
  }

  retry(delivery: WebhookDelivery): void {
    this.busy.set(true);
    this.api.retryWebhookDelivery(this.workspace.tenantId, delivery.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.busy.set(false);
          this.notice.set('Retry scheduled. The next delivery attempt runs shortly.');
          this.loadDeliveries(delivery.subscriptionId);
        },
        error: err => this.fail(err)
      });
  }

  private loadDeliveries(subscriptionId: number): void {
    this.api.webhookDeliveries(this.workspace.tenantId, subscriptionId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => this.deliveries.set(rows),
        error: err => this.fail(err)
      });
  }

  private chosenEvents(): string[] {
    return this.eventOptions
      .map(option => option.code)
      .filter(code => this.selectedEvents[code]);
  }

  private fail(err: { error?: { message?: string }; status?: number }): void {
    this.loading.set(false);
    this.busy.set(false);
    const message = err?.error?.message;
    this.error.set(message ?? (err?.status === 403 ? 'You do not have permission for this action.' : 'The request failed.'));
  }
}
