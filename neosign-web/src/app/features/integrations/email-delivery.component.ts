import { Component, Input, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DestroyRef } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { TenantWorkspace } from '../../core/models/workspace.model';
import {
  EmailAttempt,
  EmailChannel,
  EmailDelivery,
  IntegrationsService
} from '../../core/services/integrations.service';

@Component({
  selector: 'app-email-delivery',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './email-delivery.component.html',
  styleUrl: './integrations.component.scss'
})
export class EmailDeliveryComponent implements OnInit {

  @Input({ required: true }) workspace!: TenantWorkspace;

  private readonly api = inject(IntegrationsService);
  private readonly destroyRef = inject(DestroyRef);

  readonly statuses = ['', 'PENDING', 'SENDING', 'SENT', 'FAILED', 'SKIPPED', 'CANCELLED'];
  readonly channels = ['', 'NOTIFICATION', 'INVITATION'];

  readonly rows = signal<EmailDelivery[]>([]);
  readonly attempts = signal<EmailAttempt[]>([]);
  readonly attemptsFor = signal<EmailDelivery | null>(null);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');

  readonly canRetry = computed(() => this.workspace.permissions.includes('EMAIL_DELIVERY_MANAGE'));

  statusFilter = '';
  channelFilter = '';

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.listEmailDeliveries(this.workspace.tenantId, this.statusFilter, this.channelFilter)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => {
          this.rows.set(rows);
          this.loading.set(false);
        },
        error: err => this.fail(err)
      });
  }

  showAttempts(row: EmailDelivery): void {
    this.attemptsFor.set(row);
    this.api.emailAttempts(this.workspace.tenantId, row.channel, row.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => this.attempts.set(rows),
        error: err => this.fail(err)
      });
  }

  retry(row: EmailDelivery): void {
    this.busy.set(true);
    this.api.retryEmailDelivery(this.workspace.tenantId, row.channel, row.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.busy.set(false);
          this.notice.set(row.channel === 'INVITATION'
            ? 'Invitation re-queued with a fresh link. The earlier link is no longer valid.'
            : 'E-mail re-queued for delivery.');
          this.load();
        },
        error: err => this.fail(err)
      });
  }

  private fail(err: { error?: { message?: string }; status?: number }): void {
    this.loading.set(false);
    this.busy.set(false);
    const message = err?.error?.message;
    this.error.set(message ?? (err?.status === 403 ? 'You do not have permission to view e-mail delivery.' : 'The request failed.'));
  }
}
