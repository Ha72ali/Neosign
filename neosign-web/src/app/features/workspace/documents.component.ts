import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal
} from '@angular/core';
import { DecimalPipe, NgClass, SlicePipe, TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { TenantWorkspace, Department } from '../../core/models/workspace.model';
import { DocumentRow, DocumentVersion, SigningRequestRow } from '../../core/models/signing.model';
import { SigningService } from '../../core/services/signing.service';
import { WorkspaceService } from '../../core/services/workspace.service';
import { ConfirmService } from '../../shared/ui/confirm.service';
import { FileDropComponent } from '../../shared/ui/file-drop.component';
import { IconComponent } from '../../shared/ui/icon.component';
import { ToastService } from '../../shared/ui/toast.service';
import { saveBlob } from '../../shared/ui/download';

const PAGE_SIZE = 20;

/**
 * Document library: search, status filter, pagination, upload, new versions, preview and download,
 * archive and restore, and a per-document timeline combining versions with signing requests.
 */
@Component({
  selector: 'app-documents',
  standalone: true,
  imports: [FormsModule, DecimalPipe, NgClass, SlicePipe, TitleCasePipe, IconComponent, FileDropComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './documents.component.html',
  styleUrl: './documents.component.scss'
})
export class DocumentsComponent implements OnInit {

  readonly workspace = input.required<TenantWorkspace>();
  readonly sendRequested = output<DocumentRow>();

  readonly pageSize = PAGE_SIZE;

  private readonly api = inject(SigningService);
  private readonly workspaces = inject(WorkspaceService);
  private readonly confirm = inject(ConfirmService);
  private readonly toasts = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  private searchTimer: ReturnType<typeof setTimeout> | null = null;

  readonly tenant = computed(() => this.workspace().tenantId);
  readonly canManage = computed(() => this.workspace().permissions.includes('DOCUMENT_MANAGE'));
  readonly canSign = computed(() => this.workspace().permissions.includes('SIGNING_REQUEST_CREATE'));
  readonly canReadSigning = computed(() => this.workspace().permissions.includes('SIGNING_REQUEST_READ'));
  readonly canReadDepartments = computed(() => this.workspace().permissions.includes('USER_READ'));

  readonly search = signal('');
  readonly status = signal<'ACTIVE' | 'ARCHIVED' | 'ALL'>('ACTIVE');
  readonly page = signal(0);
  readonly rows = signal<DocumentRow[]>([]);
  readonly loading = signal(false);
  readonly converting = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly hasNext = computed(() => this.rows().length === PAGE_SIZE);

  readonly uploadOpen = signal(false);
  readonly uploadFile = signal<File | null>(null);
  readonly uploadTitle = signal('');
  readonly uploadDescription = signal('');
  readonly departmentId = signal<number | null>(null);
  readonly departments = signal<Department[]>([]);

  readonly expandedId = signal<number | null>(null);
  readonly versions = signal<DocumentVersion[]>([]);
  readonly history = signal<SigningRequestRow[]>([]);
  readonly timelineLoading = signal(false);

  readonly statusOptions: ReadonlyArray<{ value: 'ACTIVE' | 'ARCHIVED' | 'ALL'; label: string }> = [
    { value: 'ACTIVE', label: 'Active' },
    { value: 'ARCHIVED', label: 'Archived' },
    { value: 'ALL', label: 'All' }
  ];

  ngOnInit(): void {
    this.load();
    if (this.canReadDepartments()) {
      this.workspaces.listDepartments(this.tenant()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: list => this.departments.set(list.filter(d => d.status === 'ACTIVE')),
        error: () => this.departments.set([])
      });
    }
    this.destroyRef.onDestroy(() => {
      if (this.searchTimer) {
        clearTimeout(this.searchTimer);
      }
    });
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.listDocuments(this.tenant(), {
      search: this.search().trim(),
      status: this.status(),
      page: this.page(),
      size: PAGE_SIZE
    }).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.loading.set(false))).subscribe({
      next: list => this.rows.set(list),
      error: e => this.error.set(messageOf(e, 'Documents could not be loaded.'))
    });
  }

  onSearch(value: string): void {
    this.search.set(value);
    if (this.searchTimer) {
      clearTimeout(this.searchTimer);
    }
    this.searchTimer = setTimeout(() => {
      this.page.set(0);
      this.load();
    }, 300);
  }

  setStatus(value: 'ACTIVE' | 'ARCHIVED' | 'ALL'): void {
    if (this.status() === value) {
      return;
    }
    this.status.set(value);
    this.page.set(0);
    this.expandedId.set(null);
    this.load();
  }

  prev(): void {
    if (this.page() > 0) {
      this.page.update(p => p - 1);
      this.load();
    }
  }

  next(): void {
    if (this.hasNext()) {
      this.page.update(p => p + 1);
      this.load();
    }
  }

  // Upload

  onFile(file: File): void {
    this.uploadFile.set(file);
    if (!this.uploadTitle().trim()) {
      this.uploadTitle.set(file.name.replace(/\.(pdf|docx?)$/i, '').slice(0, 200));
    }
  }

  upload(): void {
    const file = this.uploadFile();
    const title = this.uploadTitle().trim();
    if (!file || !title || title.length > 200) {
      this.toasts.error('Choose a PDF or Word file and enter a title of up to 200 characters.');
      return;
    }
    this.busy.set(true);
    this.converting.set(/\.docx?$/i.test(file.name));
    this.api.uploadDocument(this.tenant(), file, title, this.uploadDescription().trim(), this.departmentId()).pipe(
      takeUntilDestroyed(this.destroyRef), finalize(() => { this.busy.set(false); this.converting.set(false); })
    ).subscribe({
      next: () => {
        this.toasts.success('Document uploaded.');
        this.uploadFile.set(null);
        this.uploadTitle.set('');
        this.uploadDescription.set('');
        this.uploadOpen.set(false);
        this.page.set(0);
        this.load();
      },
      error: e => this.toasts.error(messageOf(e, 'The document could not be uploaded.'))
    });
  }

  addVersion(doc: DocumentRow, event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    this.busy.set(true);
    this.converting.set(/\.docx?$/i.test(file.name));
    this.api.uploadVersion(this.tenant(), doc.id, file).pipe(
      takeUntilDestroyed(this.destroyRef), finalize(() => { this.busy.set(false); this.converting.set(false); })
    ).subscribe({
      next: () => {
        this.toasts.success(`Version ${doc.current_version + 1} added.`);
        this.load();
        if (this.expandedId() === doc.id) {
          this.loadTimeline(doc.id);
        }
      },
      error: e => this.toasts.error(messageOf(e, 'The new version could not be added.'))
    });
  }

  // Actions

  preview(doc: DocumentRow): void {
    this.api.downloadVersion(this.tenant(), doc.id, doc.current_version).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        window.open(url, '_blank', 'noopener');
        setTimeout(() => URL.revokeObjectURL(url), 60000);
      },
      error: e => this.toasts.error(messageOf(e, 'The document could not be opened.'))
    });
  }

  download(doc: DocumentRow): void {
    this.api.downloadVersion(this.tenant(), doc.id, doc.current_version).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => saveBlob(blob, doc.filename || `${doc.title}.pdf`),
      error: e => this.toasts.error(messageOf(e, 'The document could not be downloaded.'))
    });
  }

  async toggleArchive(doc: DocumentRow): Promise<void> {
    const archiving = doc.status === 'ACTIVE';
    const ok = await this.confirm.ask({
      title: archiving ? `Archive "${doc.title}"?` : `Restore "${doc.title}"?`,
      message: archiving
        ? 'Archived documents cannot be sent for new signing requests. Existing requests are not affected.'
        : 'The document will be available for new signing requests again.',
      confirmLabel: archiving ? 'Archive' : 'Restore',
      danger: archiving
    });
    if (!ok) {
      return;
    }
    this.api.setDocumentStatus(this.tenant(), doc.id, archiving ? 'ARCHIVED' : 'ACTIVE').pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toasts.success(archiving ? 'Document archived.' : 'Document restored.');
        this.load();
      },
      error: e => this.toasts.error(messageOf(e, 'The document status could not be changed.'))
    });
  }

  send(doc: DocumentRow): void {
    this.sendRequested.emit(doc);
  }

  toggleTimeline(doc: DocumentRow): void {
    if (this.expandedId() === doc.id) {
      this.expandedId.set(null);
      return;
    }
    this.expandedId.set(doc.id);
    this.loadTimeline(doc.id);
  }

  private loadTimeline(id: number): void {
    this.timelineLoading.set(true);
    this.versions.set([]);
    this.history.set([]);
    this.api.listVersions(this.tenant(), id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: list => this.versions.set([...list].sort((a, b) => b.version_number - a.version_number)),
      error: e => this.toasts.error(messageOf(e, 'Versions could not be loaded.'))
    });
    if (this.canReadSigning()) {
      this.api.listRequests(this.tenant()).pipe(
        takeUntilDestroyed(this.destroyRef), finalize(() => this.timelineLoading.set(false))
      ).subscribe({
        next: list => this.history.set(list.filter(r => r.document_id === id)),
        error: () => this.history.set([])
      });
    } else {
      this.timelineLoading.set(false);
    }
  }

  statusTone(status: string): string {
    switch (status) {
      case 'COMPLETED': return 'badge--success';
      case 'SENT': return 'badge--primary';
      case 'REJECTED':
      case 'CANCELLED': return 'badge--danger';
      default: return '';
    }
  }
}

function messageOf(e: unknown, fallback: string): string {
  const err = e as { status?: number; error?: { message?: string; detail?: string } };
  if (err?.status === 413) {
    return 'The file is larger than the upload limit.';
  }
  if (err?.status === 403) {
    return 'You do not have permission for this action.';
  }
  return err?.error?.message || err?.error?.detail || fallback;
}
