import { Component, DestroyRef, OnInit, computed, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { TenantWorkspace } from '../../core/models/workspace.model';
import {
  EmailAttempt,
  EmailChannel,
  EmailDelivery,
  IntegrationsService
} from '../../core/services/integrations.service';

interface StatusInfo {
  readonly value: string;
  readonly label: string;
  readonly badge: string;
}

const STATUS_INFO: Record<string, StatusInfo> = {
  PENDING: { value: 'PENDING', label: 'Queued', badge: 'badge--primary' },
  SENDING: { value: 'SENDING', label: 'Sending', badge: 'badge--primary' },
  SENT: { value: 'SENT', label: 'Sent', badge: 'badge--success' },
  FAILED: { value: 'FAILED', label: 'Not delivered', badge: 'badge--danger' },
  SKIPPED: { value: 'SKIPPED', label: 'Skipped', badge: 'badge--warning' },
  CANCELLED: { value: 'CANCELLED', label: 'Cancelled', badge: 'badge--warning' }
};

const TYPE_LABELS: Record<string, string> = {
  SIGN_READY: 'Your signature is requested',
  APPROVE_READY: 'Your approval is requested',
  COMPLETED: 'Request completed',
  CANCELLED: 'Request cancelled',
  REJECTED: 'Request rejected',
  INVITATION: 'Document invitation',
  INVITATION_RESEND: 'Invitation resent',
  INVITATION_REMINDER: 'Invitation reminder'
};

@Component({
  selector: 'app-email-delivery',
  standalone: true,
  imports: [FormsModule, DatePipe],
  templateUrl: './email-delivery.component.html'
})
export class EmailDeliveryComponent implements OnInit {

  readonly workspace = input.required<TenantWorkspace>();

  private readonly api = inject(IntegrationsService);
  private readonly destroyRef = inject(DestroyRef);

  readonly statuses = [
    { value: '', label: 'All statuses' },
    { value: 'PENDING', label: 'Queued' },
    { value: 'SENDING', label: 'Sending' },
    { value: 'SENT', label: 'Sent' },
    { value: 'FAILED', label: 'Not delivered' },
    { value: 'SKIPPED', label: 'Skipped' },
    { value: 'CANCELLED', label: 'Cancelled' }
  ];
  readonly channels: { value: EmailChannel | ''; label: string }[] = [
    { value: '', label: 'All messages' },
    { value: 'NOTIFICATION', label: 'Account notifications' },
    { value: 'INVITATION', label: 'Secure link invitations' }
  ];

  readonly statusFilter = signal('');
  readonly channelFilter = signal<EmailChannel | ''>('');
  readonly rows = signal<EmailDelivery[]>([]);
  readonly selected = signal<EmailDelivery | null>(null);
  readonly attempts = signal<EmailAttempt[]>([]);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');

  readonly canRetry = computed(() => this.workspace().permissions.includes('EMAIL_DELIVERY_MANAGE'));

  readonly summary = computed(() => {
    const counts = new Map<string, number>();
    for (const row of this.rows()) {
      counts.set(row.status, (counts.get(row.status) ?? 0) + 1);
    }
    return Object.values(STATUS_INFO).map(info => ({ label: info.label, count: counts.get(info.value) ?? 0 }));
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.listEmailDeliveries(this.workspace().tenantId, this.statusFilter(), this.channelFilter())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => {
          this.rows.set(rows);
          this.loading.set(false);
        },
        error: err => this.fail(err)
      });
  }

  setStatus(value: string): void {
    this.statusFilter.set(value);
    this.load();
  }

  setChannel(value: EmailChannel | ''): void {
    this.channelFilter.set(value);
    this.load();
  }

  statusLabel(status: string): string {
    return STATUS_INFO[status]?.label ?? status;
  }

  badgeClass(status: string): string {
    return `badge ${STATUS_INFO[status]?.badge ?? ''}`.trim();
  }

  typeLabel(type: string): string {
    return TYPE_LABELS[type] ?? (type.startsWith('REMIND_') ? 'Reminder' : type);
  }

  attemptOutcome(outcome: string): string {
    switch (outcome) {
      case 'SENT': return 'Sent';
      case 'FAILED': return 'Failed';
      case 'RETRY_SCHEDULED': return 'Failed, will retry';
      default: return outcome;
    }
  }

  isSelected(row: EmailDelivery): boolean {
    const current = this.selected();
    return current !== null && current.channel === row.channel && current.id === row.id;
  }

  showAttempts(row: EmailDelivery): void {
    this.selected.set(row);
    this.attempts.set([]);
    this.api.emailAttempts(this.workspace().tenantId, row.channel, row.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => this.attempts.set(rows),
        error: err => this.fail(err)
      });
  }

  closeAttempts(): void {
    this.selected.set(null);
  }

  retry(row: EmailDelivery): void {
    this.busy.set(true);
    this.notice.set('');
    this.api.retryEmailDelivery(this.workspace().tenantId, row.channel, row.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.busy.set(false);
          this.notice.set(row.channel === 'INVITATION'
            ? 'Invitation queued again with a new link. The earlier link no longer works. It is not sent until the status shows Sent.'
            : 'Email queued again. It is not sent until the status shows Sent.');
          this.load();
        },
        error: err => this.fail(err)
      });
  }

  private fail(err: { error?: { message?: string }; status?: number }): void {
    this.loading.set(false);
    this.busy.set(false);
    const message = err?.error?.message;
    this.error.set(message ?? (err?.status === 403
      ? 'You do not have permission to view email delivery.'
      : 'Email delivery status could not be loaded. Refresh to try again.'));
  }
}
