import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, finalize } from 'rxjs';

import {
  Contact,
  DocumentRow,
  Draft,
  DraftField,
  DraftRecipient,
  GuestRow,
  SigningAction,
  RouteInput
} from '../../core/models/signing.model';
import { SigningService } from '../../core/services/signing.service';
import { WorkspaceService } from '../../core/services/workspace.service';
import { Department } from '../../core/models/workspace.model';
import { ConfirmService } from '../../shared/ui/confirm.service';
import { FileDropComponent } from '../../shared/ui/file-drop.component';
import { IconComponent } from '../../shared/ui/icon.component';
import { PdfEditorComponent } from './pdf-editor.component';

const STORAGE_KEY = 'neosign.send-wizard.v19';
const MAX_RECIPIENTS = 50;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export interface WizardRecipient extends DraftRecipient {
  action: SigningAction;
  /** True when the address belongs to an active tenant member who can sign internally. */
  member: boolean;
}

interface StoredWizard {
  tenant: number;
  step: number;
  document: DocumentRow;
  requestId: number | null;
  mode: 'sequential' | 'parallel';
  requestTitle: string;
}

/**
 * Four-step "Send for Signature" flow. Every step calls the real API:
 * upload or choose a document, save recipients to the preparation draft, place fields in the PDF
 * editor (saved to the same draft), then create and send the signing request. The draft on the
 * server is the source of truth; local storage only remembers which request the user was working on.
 */
@Component({
  selector: 'app-send-wizard',
  standalone: true,
  imports: [FormsModule, IconComponent, FileDropComponent, PdfEditorComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './send-wizard.component.html',
  styleUrl: './send-wizard.component.scss'
})
export class SendWizardComponent implements OnInit {

  readonly tenant = input.required<number>();
  readonly permissions = input<string[]>([]);
  readonly initialDocument = input<DocumentRow | null>(null);
  readonly completed = output<number>();

  readonly maxRecipients = MAX_RECIPIENTS;
  readonly steps = ['Document', 'Recipients', 'Place fields', 'Review and send'];

  private readonly api = inject(SigningService);
  private readonly workspaces = inject(WorkspaceService);
  private readonly confirm = inject(ConfirmService);
  private readonly destroyRef = inject(DestroyRef);

  private readonly editor = viewChild(PdfEditorComponent);

  readonly step = signal(1);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly resumeInfo = signal<StoredWizard | null>(null);

  readonly document = signal<DocumentRow | null>(null);
  readonly sourceMode = signal<'upload' | 'existing'>('upload');
  readonly wordPreview = signal(false);
  readonly uploadFile = signal<File | null>(null);
  readonly uploadTitle = signal('');
  readonly uploadDescription = signal('');
  readonly departmentId = signal<number | null>(null);
  readonly departments = signal<Department[]>([]);
  readonly existingDocs = signal<DocumentRow[]>([]);
  readonly docSearch = signal('');
  readonly selectedExistingId = signal<number | null>(null);

  readonly contacts = signal<Contact[]>([]);
  readonly memberEmails = signal<Set<string>>(new Set());
  readonly recipients = signal<WizardRecipient[]>([]);
  readonly mode = signal<'sequential' | 'parallel'>('sequential');
  readonly newName = signal('');
  readonly newEmail = signal('');

  readonly draftRevision = signal(0);
  readonly draftFields = signal<DraftField[]>([]);
  readonly requestTitle = signal('');
  readonly confirmed = signal(false);
  readonly requestId = signal<number | null>(null);
  readonly sendFailed = signal(false);
  readonly emailEnabled = signal<boolean | null>(null);
  readonly guests = signal<GuestRow[]>([]);
  readonly guestLinks = signal<Record<number, string>>({});

  readonly actions = computed<Record<string, SigningAction>>(() =>
    Object.fromEntries(this.recipients().map(r => [r.id, r.action])));
  readonly hasGuests = computed(() => this.recipients().some(r => !r.member));
  readonly canManageDocuments = computed(() => this.permissions().includes('DOCUMENT_MANAGE'));
  readonly canSign = computed(() => this.permissions().includes('SIGNING_REQUEST_CREATE'));
  readonly canReadDepartments = computed(() => this.permissions().includes('USER_READ'));
  readonly filteredContacts = computed(() => {
    const taken = new Set(this.recipients().map(r => r.email.toLowerCase()));
    return this.contacts().filter(c => !taken.has(c.email.toLowerCase()));
  });
  readonly fieldCounts = computed<Partial<Record<string, number>>>(() => {
    const counts: Record<string, number> = {};
    for (const f of this.draftFields()) {
      counts[f.recipientId] = (counts[f.recipientId] ?? 0) + 1;
    }
    return counts;
  });
  readonly sequenceGroups = computed(() => {
    const list = this.recipients();
    if (this.mode() === 'parallel') {
      return list.length ? [list] : [];
    }
    return list.map(r => [r]);
  });

  ngOnInit(): void {
    this.refreshContacts();
    this.api.delivery(this.tenant()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => this.emailEnabled.set(d.emailEnabled),
      error: () => this.emailEnabled.set(null)
    });
    if (this.canReadDepartments()) {
      this.workspaces.listDepartments(this.tenant()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: list => this.departments.set(list.filter(d => d.status === 'ACTIVE')),
        error: () => this.departments.set([])
      });
    }
    const initial = this.initialDocument();
    if (initial) {
      this.setDocument(initial);
      this.step.set(1);
      return;
    }
    const stored = this.readStored();
    if (stored) {
      this.resumeInfo.set(stored);
    }
  }

  // Resume and reset

  resume(): void {
    const stored = this.resumeInfo();
    if (!stored) {
      return;
    }
    this.resumeInfo.set(null);
    this.mode.set(stored.mode);
    this.requestTitle.set(stored.requestTitle);
    this.requestId.set(stored.requestId);
    this.setDocument(stored.document);
    this.loadDraft(() => this.step.set(stored.step === 5 ? 4 : stored.step));
  }

  discardStored(): void {
    this.resumeInfo.set(null);
    this.clearStored();
  }

  async discardRequest(): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Discard this request?',
      message: 'The unsent request and its draft placement will be removed. Documents you uploaded stay in your library.',
      confirmLabel: 'Discard',
      danger: true
    });
    if (!ok) {
      return;
    }
    const id = this.requestId();
    const finish = () => {
      this.clearStored();
      this.reset();
    };
    if (id === null) {
      finish();
      return;
    }
    this.run(this.api.cancelRequest(this.tenant(), id), finish);
  }

  private reset(): void {
    this.step.set(1);
    this.document.set(null);
    this.recipients.set([]);
    this.draftFields.set([]);
    this.draftRevision.set(0);
    this.requestId.set(null);
    this.requestTitle.set('');
    this.confirmed.set(false);
    this.sendFailed.set(false);
    this.guests.set([]);
    this.guestLinks.set({});
    this.error.set('');
    this.notice.set('');
    this.mode.set('sequential');
  }

  // Step 1: document

  setSource(mode: 'upload' | 'existing'): void {
    this.sourceMode.set(mode);
    this.error.set('');
    if (mode === 'existing' && !this.existingDocs().length) {
      this.searchDocuments();
    }
  }

  onFileSelected(file: File): void {
    this.uploadFile.set(file);
    if (!this.uploadTitle().trim()) {
      this.uploadTitle.set(file.name.replace(/\.(pdf|docx?)$/i, '').slice(0, 200));
    }
    this.error.set('');
  }

  uploadAndContinue(): void {
    const file = this.uploadFile();
    const title = this.uploadTitle().trim();
    if (!file) {
      this.error.set('Choose a PDF or Word file to upload.');
      return;
    }
    if (!title || title.length > 200) {
      this.error.set('Enter a document title of up to 200 characters.');
      return;
    }
    this.run(
      this.api.uploadDocument(this.tenant(), file, title, this.uploadDescription().trim(), this.departmentId()),
      doc => {
        this.uploadFile.set(null);
        this.setDocument(doc);
        this.wordPreview.set(/\.docx?$/i.test(file.name));
        this.notice.set('Document uploaded.');
        this.continueToRecipients();
      }
    );
  }

  searchDocuments(): void {
    this.run(
      this.api.listDocuments(this.tenant(), { search: this.docSearch().trim(), status: 'ACTIVE', page: 0, size: 50 }),
      docs => this.existingDocs.set(docs)
    );
  }

  useExisting(): void {
    const id = this.selectedExistingId();
    const doc = this.existingDocs().find(d => d.id === id);
    if (!doc) {
      this.error.set('Choose a document from the list.');
      return;
    }
    this.setDocument(doc);
    this.continueToRecipients();
  }

  private setDocument(doc: DocumentRow): void {
    this.document.set(doc);
    if (!this.requestTitle().trim()) {
      this.requestTitle.set(doc.title);
    }
    this.persist();
  }

  continueToRecipients(): void {
    if (!this.document()) {
      this.error.set('Choose or upload a document first.');
      return;
    }
    this.loadDraft(() => this.step.set(2));
  }

  // Draft loading

  private loadDraft(then: () => void): void {
    const doc = this.document();
    if (!doc) {
      return;
    }
    this.run(this.api.getDraft(this.tenant(), doc.id, doc.current_version), draft => {
      this.draftRevision.set(draft.revision);
      this.draftFields.set(draft.fields);
      this.recipients.set(draft.recipients.map(r => this.toWizardRecipient(r)));
      this.refreshContacts();
      then();
    });
  }

  private toWizardRecipient(r: DraftRecipient): WizardRecipient {
    return { ...r, action: 'SIGN', member: this.memberEmails().has(r.email.toLowerCase()) };
  }

  private refreshContacts(): void {
    this.api.eligibleRecipients(this.tenant()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: list => {
        this.memberEmails.set(new Set(list.map(m => m.email.toLowerCase())));
        this.recipients.update(rs => rs.map(r => ({ ...r, member: this.memberEmails().has(r.email.toLowerCase()) })));
      },
      error: () => this.memberEmails.set(new Set())
    });
    this.api.contacts(this.tenant()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: list => this.contacts.set(list),
      error: () => this.contacts.set([])
    });
  }

  canNavigateStep(target: number): boolean {
    if (this.busy() || this.step() === 5 ||
        this.requestId() !== null) return false;

    if (target === this.step()) return false;
    if (target < this.step()) return true;

    if (target === 2) return !!this.document();

    if (target === 3) {
      return !!this.document() && this.recipients().length > 0;
    }

    return target === 4 && this.step() === 3;
  }

  async navigateStep(target: number): Promise<void> {
    if (!this.canNavigateStep(target)) return;

    this.error.set('');
    this.confirmed.set(false);

    const current = this.step();

    if (current === 3) {
      if (target === 4) {
        await this.continueFromFields();
        return;
      }

      const editor = this.editor();

      if (!editor || !(await editor.save())) {
        this.error.set('Save the field placement before leaving.');
        return;
      }

      this.loadDraft(() => {
        this.step.set(target);
        this.persist();
      });
      return;
    }

    if (current === 2) {
      this.saveDraftRecipients(() => {
        this.step.set(target);
        this.persist();
      });
      return;
    }

    if (target === 3) {
      this.continueFromRecipients();
      return;
    }

    this.step.set(target);
    this.persist();
  }

  // Step 2: recipients

  onNewEmailInput(value: string): void {
    this.newEmail.set(value);
    const match = this.contacts().find(c => c.email.toLowerCase() === value.trim().toLowerCase());
    if (match && !this.newName().trim() && match.name) {
      this.newName.set(match.name);
    }
  }

  addRecipient(): void {
    const name = this.newName().trim();
    const email = this.newEmail().trim();
    this.error.set('');
    if (!name || name.length > 150) {
      this.error.set('Enter the recipient name (up to 150 characters).');
      return;
    }
    if (!EMAIL_PATTERN.test(email) || email.length > 254) {
      this.error.set('Enter a valid email address.');
      return;
    }
    if (this.recipients().length >= MAX_RECIPIENTS) {
      this.error.set(`A request can include at most ${MAX_RECIPIENTS} recipients.`);
      return;
    }
    if (this.recipients().some(r => r.email.toLowerCase() === email.toLowerCase())) {
      this.error.set('This email address is already a recipient.');
      return;
    }
    const recipient: WizardRecipient = {
      id: crypto.randomUUID(),
      name,
      email,
      action: 'SIGN',
      member: this.memberEmails().has(email.toLowerCase())
    };
    this.recipients.update(rs => [...rs, recipient]);
    this.newName.set('');
    this.newEmail.set('');
  }

  async removeRecipient(recipient: WizardRecipient): Promise<void> {
    if ((this.fieldCounts()[recipient.id] ?? 0) > 0) {
      const ok = await this.confirm.ask({
        title: `Remove ${recipient.name}?`,
        message: 'Fields placed for this recipient will also be removed when you continue.',
        confirmLabel: 'Remove',
        danger: true
      });
      if (!ok) {
        return;
      }
    }
    this.recipients.update(rs => rs.filter(r => r.id !== recipient.id));
  }

  setAction(recipient: WizardRecipient, action: SigningAction): void {
    this.recipients.update(rs => rs.map(r => r.id === recipient.id ? { ...r, action } : r));
  }

  move(index: number, delta: number): void {
    const target = index + delta;
    this.recipients.update(rs => {
      if (target < 0 || target >= rs.length) {
        return rs;
      }
      const copy = [...rs];
      [copy[index], copy[target]] = [copy[target], copy[index]];
      return copy;
    });
  }

  setMode(mode: 'sequential' | 'parallel'): void {
    this.mode.set(mode);
  }

  /** Saves recipients to the draft and removes fields that no longer belong to a signer. */
  continueFromRecipients(): void {
    if (!this.recipients().length) {
      this.error.set('Add at least one recipient.');
      return;
    }
    this.saveDraftRecipients(() => { this.wordPreview.set(false); this.step.set(3); });
  }

  private saveDraftRecipients(then: () => void): void {
    const doc = this.document();
    if (!doc) {
      return;
    }
    const recipients = this.recipients();
    const signers = new Set(recipients.filter(r => r.action === 'SIGN').map(r => r.id));
    const known = new Set(recipients.map(r => r.id));
    const draft: Draft = {
      revision: this.draftRevision(),
      recipients: recipients.map(({ id, name, email }) => ({ id, name, email })),
      fields: this.draftFields().filter(f => known.has(f.recipientId) && signers.has(f.recipientId))
    };
    this.run(this.api.saveDraft(this.tenant(), doc.id, doc.current_version, draft), saved => {
      this.draftRevision.set(saved.revision);
      this.draftFields.set(draft.fields);
      this.persist();
      then();
    }, () => this.error.set('The draft changed in another session. Reload the page to continue.'));
  }

  // Step 3: fields

  async continueFromFields(): Promise<void> {
    const editor = this.editor();
    if (!editor) {
      return;
    }
    this.error.set('');
    const saved = await editor.save();
    if (!saved) {
      this.error.set('Placement could not be saved. Fix the problem and try again.');
      return;
    }
    if (editor.problems().length) {
      this.error.set('Complete the placement before continuing.');
      return;
    }
    this.loadDraft(() => {
      this.step.set(4);
      this.persist();
    });
  }

  onEditorDirty(_: boolean): void {
    this.error.set('');
  }

  // Step 4: review and send

  canSend(): boolean {
    return this.confirmed() && !this.busy() && this.requestTitle().trim().length > 0 && this.requestTitle().trim().length <= 200;
  }

  send(): void {
    const doc = this.document();
    if (!doc || !this.canSend()) {
      return;
    }
    const existing = this.requestId();
    if (existing !== null) {
      this.dispatchSend(existing);
      return;
    }
    const recipients = this.recipients();
    const routes: RouteInput[] = recipients.map((r, index) => ({
      recipientId: r.id,
      action: r.action,
      order: this.mode() === 'parallel' ? 1 : index + 1,
      external: !r.member
    }));
    this.run(
      this.api.createRequest(this.tenant(), {
        documentId: doc.id,
        version: doc.current_version,
        revision: this.draftRevision(),
        title: this.requestTitle().trim(),
        routes
      }),
      created => {
        this.requestId.set(created.id);
        this.persist();
        this.dispatchSend(created.id);
      }
    );
  }

  private dispatchSend(id: number): void {
    this.sendFailed.set(false);
    this.run(this.api.sendRequest(this.tenant(), id), () => {
      this.clearStored();
      this.step.set(5);
      this.loadResult(id);
    }, e => {
      this.sendFailed.set(true);
      this.error.set(`The request was saved as a draft (#${id}), but it was not sent. ${messageOf(e, 'Try again.')}`);
    });
  }

  private loadResult(id: number): void {
    this.notice.set('');
    this.api.guests(this.tenant(), id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: list => this.guests.set(list),
      error: () => this.guests.set([])
    });
  }

  createGuestLink(guest: GuestRow): void {
    const id = this.requestId();
    if (id === null) {
      return;
    }
    this.run(this.api.issueGuestLink(this.tenant(), id, guest.id), res => {
      if (!res.token) {
        this.notice.set('Email delivery is enabled, so this invitation was queued and no link is shown. Check its status under Settings > Email delivery.');
        return;
      }
      const link = `${location.origin}/guest-sign#${res.token}`;
      this.guestLinks.update(links => ({ ...links, [guest.id]: link }));
      this.notice.set('Private link created. It is shown once and expires in 48 hours. Copy it now.');
    });
  }

  async copy(link: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(link);
      this.notice.set('Link copied.');
    } catch {
      this.error.set('The link could not be copied automatically. Select it and copy it manually.');
    }
  }

  openSent(): void {
    const id = this.requestId();
    this.reset();
    if (id !== null) {
      this.completed.emit(id);
    }
  }

  startAnother(): void {
    this.reset();
  }

  // Navigation

  back(): void {
    this.error.set('');
    this.notice.set('');
    if (this.step() > 1) {
      this.step.update(s => s - 1);
      this.persist();
    }
  }

  stepLabel(index: number): string {
    return this.steps[index];
  }

  statusOf(guest: GuestRow): string {
    return guest.status === 'READY' ? 'Ready to sign' : guest.status === 'WAITING' ? 'Waiting for earlier signers' : guest.status.toLowerCase();
  }

  // Storage (convenience only; the server draft holds the data)

  private persist(): void {
    const doc = this.document();
    if (!doc) {
      return;
    }
    const value: StoredWizard = {
      tenant: this.tenant(),
      step: this.step(),
      document: doc,
      requestId: this.requestId(),
      mode: this.mode(),
      requestTitle: this.requestTitle()
    };
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(value));
    } catch {
      // Storage can be unavailable in private windows. The server draft still preserves the work.
    }
  }

  private readStored(): StoredWizard | null {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) {
        return null;
      }
      const value = JSON.parse(raw) as StoredWizard;
      return value.tenant === this.tenant() && value.document ? value : null;
    } catch {
      return null;
    }
  }

  private clearStored(): void {
    try {
      localStorage.removeItem(STORAGE_KEY);
    } catch {
      // Ignored: see persist().
    }
  }

  // Helpers

  private run<T>(request: Observable<T>, next: (value: T) => void, onError?: (e: unknown) => void): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    request.pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.busy.set(false))
    ).subscribe({
      // Clear the flag before the callback so a chained request (upload, then draft load) can start.
      next: value => {
        this.busy.set(false);
        next(value);
      },
      error: (e: unknown) => {
        if (onError) {
          onError(e);
        } else {
          this.error.set(messageOf(e, 'The request failed. Try again.'));
        }
      }
    });
  }

  initials(name: string): string {
    return name.split(/\s+/).filter(Boolean).slice(0, 2).map(p => p[0]?.toUpperCase() ?? '').join('');
  }
}

function messageOf(e: unknown, fallback: string): string {
  const err = e as { status?: number; error?: { message?: string; detail?: string } };
  if (err?.status === 413) {
    return 'The file is larger than the upload limit.';
  }
  if (err?.status === 403) {
    return 'You do not have permission to do this.';
  }
  return err?.error?.message || err?.error?.detail || fallback;
}
