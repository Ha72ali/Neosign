import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked
} from '@angular/core';
import { NgClass, SlicePipe, TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import {
  ActivityRow,
  Contact,
  GuestRow,
  NotificationFeed,
  RequestSummary,
  SigningRequestRow,
  SigningStatus,
  TaskRow
} from '../../core/models/signing.model';
import { SigningService } from '../../core/services/signing.service';
import { ConfirmService } from '../../shared/ui/confirm.service';
import { IconComponent } from '../../shared/ui/icon.component';
import { ToastService } from '../../shared/ui/toast.service';
import { saveBlob, sha256Hex } from '../../shared/ui/download';
import { TaskReviewComponent } from './task-review.component';

export type HubView = 'inbox' | 'sent' | 'completed' | 'activity' | 'contacts';

/**
 * Inbox, Sent, Completed, Activity and Contacts. Each view calls the real signing endpoints. Every
 * action the earlier V18 screens offered (review and sign, approve or reject, send, cancel, guest
 * links, resend and revoke, notifications, evidence, completion PDF, certificate, hash verification,
 * activity export) remains available here.
 */
@Component({
  selector: 'app-signing-hub',
  standalone: true,
  imports: [FormsModule, NgClass, SlicePipe, TitleCasePipe, IconComponent, TaskReviewComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './signing-hub.component.html',
  styleUrl: './signing-hub.component.scss'
})
export class SigningHubComponent {

  readonly tenant = input.required<number>();
  readonly view = input.required<HubView>();
  readonly userId = input.required<number>();
  readonly openSend = output<void>();
  readonly openSent = output<number>();

  private readonly api = inject(SigningService);
  private readonly confirm = inject(ConfirmService);
  private readonly toasts = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  readonly loading = signal(false);
  readonly error = signal('');
  readonly query = signal('');

  readonly tasks = signal<TaskRow[]>([]);
  readonly requests = signal<SigningRequestRow[]>([]);
  readonly activity = signal<ActivityRow[]>([]);
  readonly contacts = signal<Contact[]>([]);
  readonly feed = signal<NotificationFeed>({ unread: 0, items: [] });

  readonly reviewing = signal<{ id: number; title: string } | null>(null);
  readonly selectedId = signal<number | null>(null);
  readonly summary = signal<RequestSummary | null>(null);
  readonly guests = signal<GuestRow[]>([]);
  readonly guestLinks = signal<Record<number, string>>({});
  readonly emailEnabled = signal<boolean | null>(null);
  readonly verification = signal<Record<number, string>>({});
  readonly showNotifications = signal(false);

  readonly sentRequests = computed(() => this.requests().filter(r => r.created_by === this.userId()));
  readonly completedRequests = computed(() => this.requests().filter(r => r.status === 'COMPLETED'));
  readonly filteredSent = computed(() => this.filterBy(this.sentRequests(), r => `${r.title} ${r.status}`));
  readonly filteredCompleted = computed(() => this.filterBy(this.completedRequests(), r => r.title));
  readonly filteredTasks = computed(() => this.filterBy(this.tasks(), t => t.title));
  readonly filteredContacts = computed(() => this.filterBy(this.contacts(), c => `${c.name} ${c.email}`));
  readonly filteredActivity = computed(() => this.filterBy(this.activity(), a => JSON.stringify(a)));

  constructor() {
    effect(() => {
      const view = this.view();
      const tenant = this.tenant();
      untracked(() => {
        this.selectedId.set(null);
        this.summary.set(null);
        this.reviewing.set(null);
        this.query.set('');
        this.load(view, tenant);
      });
    });
  }

  private filterBy<T>(list: T[], text: (item: T) => string): T[] {
    const q = this.query().trim().toLowerCase();
    return q ? list.filter(item => text(item).toLowerCase().includes(q)) : list;
  }

  private load(view: HubView, tenant: number): void {
    this.error.set('');
    this.loading.set(true);
    const done = () => this.loading.set(false);
    const handle = <T>(next: (value: T) => void) => ({
      next: (value: T) => next(value),
      error: (e: unknown) => this.error.set(messageOf(e, 'The list could not be loaded.'))
    });
    switch (view) {
      case 'inbox':
        this.api.tasks(tenant).pipe(takeUntilDestroyed(this.destroyRef), finalize(done)).subscribe(handle(v => this.tasks.set(v)));
        break;
      case 'sent':
      case 'completed':
        this.api.listRequests(tenant).pipe(takeUntilDestroyed(this.destroyRef), finalize(done)).subscribe(handle(v => this.requests.set(v)));
        this.api.delivery(tenant).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: d => this.emailEnabled.set(d.emailEnabled), error: () => this.emailEnabled.set(null) });
        break;
      case 'activity':
        this.api.activity(tenant).pipe(takeUntilDestroyed(this.destroyRef), finalize(done)).subscribe(handle(v => this.activity.set(v)));
        this.loadNotifications();
        break;
      case 'contacts':
        this.api.contacts(tenant).pipe(takeUntilDestroyed(this.destroyRef), finalize(done)).subscribe(handle(v => this.contacts.set(v)));
        break;
    }
  }

  reload(): void {
    this.load(this.view(), this.tenant());
  }

  // Inbox

  review(task: TaskRow): void {
    this.reviewing.set({ id: task.id, title: task.title });
  }

  onReviewFinished(action: string): void {
    this.reviewing.set(null);
    const message = action === 'SIGNED'
      ? 'Signature submitted. The request moves on to the next recipient, or completes.'
      : action === 'APPROVE' ? 'Approved.' : 'Rejected. The request has been stopped.';
    this.toasts.success(message);
    this.reload();
  }

  // Sent

  select(request: SigningRequestRow): void {
    if (this.selectedId() === request.id) {
      this.selectedId.set(null);
      this.summary.set(null);
      return;
    }
    this.selectedId.set(request.id);
    this.summary.set(null);
    this.guests.set([]);
    this.guestLinks.set({});
    this.api.summary(this.tenant(), request.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => {
        this.summary.set(s);
        if (s.isCreator) {
          this.loadGuests(s.id);
        }
      },
      error: e => this.toasts.error(messageOf(e, 'The request details could not be loaded.'))
    });
  }

  private loadGuests(requestId: number): void {
    this.api.guests(this.tenant(), requestId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: g => this.guests.set(g),
      error: e => this.toasts.error(messageOf(e, 'Guest invitations could not be loaded.'))
    });
  }

  async sendDraft(request: SigningRequestRow): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Send this request?',
      message: 'Recipients will be notified according to the signing order. Check the recipients before you send.',
      confirmLabel: 'Send request'
    });
    if (!ok) {
      return;
    }
    this.api.sendRequest(this.tenant(), request.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toasts.success('Request sent.');
        this.reload();
      },
      error: e => this.toasts.error(messageOf(e, 'The request could not be sent.'))
    });
  }

  async cancelRequest(request: SigningRequestRow): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Cancel this request?',
      message: 'Remaining recipients will no longer be able to sign. This cannot be undone.',
      confirmLabel: 'Cancel request',
      danger: true
    });
    if (!ok) {
      return;
    }
    this.api.cancelRequest(this.tenant(), request.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toasts.success('Request cancelled.');
        this.reload();
      },
      error: e => this.toasts.error(messageOf(e, 'The request could not be cancelled.'))
    });
  }

  canCancel(status: SigningStatus): boolean {
    return status === 'DRAFT' || status === 'SENT';
  }

  issueLink(guest: GuestRow): void {
    const requestId = this.summary()?.id;
    if (requestId === undefined) {
      return;
    }
    this.api.issueGuestLink(this.tenant(), requestId, guest.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: res => {
        if (res.token) {
          const link = `${location.origin}/guest-sign#${res.token}`;
          this.guestLinks.update(l => ({ ...l, [guest.id]: link }));
          this.toasts.success('New secure link created. It is shown once and expires in 48 hours.');
        } else {
          this.toasts.success('Invitation queued for email delivery. Check Email delivery for its status.');
        }
        this.loadGuests(requestId);
      },
      error: e => this.toasts.error(messageOf(e, 'The link could not be created.'))
    });
  }

  resend(guest: GuestRow): void {
    const requestId = this.summary()?.id;
    if (requestId === undefined) {
      return;
    }
    this.api.resendGuestInvitation(this.tenant(), requestId, guest.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.toasts.success('Invitation queued to resend. Check Email delivery for its status.'),
      error: e => this.toasts.error(messageOf(e, 'The invitation could not be resent.'))
    });
  }

  async revoke(guest: GuestRow): Promise<void> {
    const requestId = this.summary()?.id;
    if (requestId === undefined) {
      return;
    }
    const ok = await this.confirm.ask({
      title: `Revoke access for ${guest.guest_email}?`,
      message: 'Their current secure link will stop working immediately.',
      confirmLabel: 'Revoke',
      danger: true
    });
    if (!ok) {
      return;
    }
    this.api.revokeGuestInvitation(this.tenant(), requestId, guest.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toasts.success('Access revoked.');
        this.loadGuests(requestId);
      },
      error: e => this.toasts.error(messageOf(e, 'Access could not be revoked.'))
    });
  }

  copy(link: string): void {
    navigator.clipboard?.writeText(link).then(
      () => this.toasts.success('Link copied.'),
      () => this.toasts.error('The link could not be copied. Select it and copy it manually.')
    );
  }

  // Completed

  readonly auditTime = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Kolkata', day: '2-digit', month: 'short', year: 'numeric',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: true
  });

  ist(value: string): string {
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? value : this.auditTime.format(date).replace(/(am|pm)$/i, m => m.toUpperCase()) + ' IST';
  }

  previewCompleted(request: SigningRequestRow): void {
    const tab = window.open('about:blank', '_blank');
    if (!tab) { this.toasts.error('Allow pop-ups to open the preview.'); return; }
    tab.opener = null;
    this.api.completedPdf(this.tenant(), request.id).subscribe({
      next: blob => {
        const url = URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }));
        tab.location.replace(url);
        setTimeout(() => URL.revokeObjectURL(url), 120000);
      },
      error: () => { tab.close(); this.toasts.error('Unable to open the completed PDF.'); }
    });
  }

  downloadCompleted(request: SigningRequestRow): void {
    this.api.completedPdf(this.tenant(), request.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => saveBlob(blob, `completed-${request.id}.pdf`),
      error: e => this.toasts.error(messageOf(e, 'The signed PDF could not be downloaded.'))
    });
  }

  downloadCertificate(request: SigningRequestRow): void {
    this.api.certificate(this.tenant(), request.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => saveBlob(blob, `completion-evidence-${request.id}.pdf`),
      error: e => this.toasts.error(messageOf(e, 'The evidence report could not be downloaded.'))
    });
  }

  downloadEvidence(request: SigningRequestRow): void {
    this.api.evidence(this.tenant(), request.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: data => saveBlob(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }), `evidence-${request.id}.json`),
      error: e => this.toasts.error(messageOf(e, 'The evidence could not be downloaded.'))
    });
  }

  async verify(request: SigningRequestRow, event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    if (file.size > 20 * 1024 * 1024) {
      this.setVerification(request.id, 'That file is larger than the upload limit.');
      return;
    }
    try {
      const sha256 = await sha256Hex(file);
      this.api.verifyPdf(this.tenant(), request.id, sha256).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: r => this.setVerification(request.id, r.matches ? 'This PDF matches the stored completed record.' : 'This PDF does not match the stored completed record.'),
        error: e => this.setVerification(request.id, messageOf(e, 'Verification failed.'))
      });
    } catch {
      this.setVerification(request.id, 'The file could not be read in this browser.');
    }
  }

  private setVerification(id: number, message: string): void {
    this.verification.update(v => ({ ...v, [id]: message }));
  }

  // Activity

  exportActivity(): void {
    saveBlob(new Blob([JSON.stringify(this.filteredActivity(), null, 2)], { type: 'application/json' }), 'signing-activity.json');
  }

  loadNotifications(): void {
    this.api.notifications(this.tenant()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: f => this.feed.set(f),
      error: () => this.feed.set({ unread: 0, items: [] })
    });
  }

  markRead(id: number): void {
    this.api.markNotificationRead(this.tenant(), id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.loadNotifications(),
      error: e => this.toasts.error(messageOf(e, 'The notification could not be updated.'))
    });
  }

  markAllRead(): void {
    this.api.markAllNotificationsRead(this.tenant()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.loadNotifications(),
      error: e => this.toasts.error(messageOf(e, 'Notifications could not be updated.'))
    });
  }

  // Helpers

  statusTone(status: string): string {
    switch (status) {
      case 'COMPLETED': return 'badge--success';
      case 'SENT': return 'badge--primary';
      case 'REJECTED':
      case 'CANCELLED': return 'badge--danger';
      case 'READY': return 'badge--primary';
      default: return '';
    }
  }

  guestStatus(guest: GuestRow): string {
    switch (guest.status) {
      case 'READY': return 'Ready to sign';
      case 'WAITING': return 'Waiting for earlier signers';
      case 'COMPLETED': return 'Completed';
      case 'REJECTED': return 'Rejected';
      case 'CANCELLED': return 'Cancelled';
      default: return guest.status.toLowerCase();
    }
  }

  participantStatus(status: string): string {
    return status.charAt(0) + status.slice(1).toLowerCase();
  }
}

function messageOf(e: unknown, fallback: string): string {
  const err = e as { status?: number; error?: { message?: string } };
  if (err?.status === 403) {
    return 'You do not have permission for this action.';
  }
  if (err?.status === 404) {
    return 'That item is no longer available.';
  }
  return err?.error?.message || fallback;
}
