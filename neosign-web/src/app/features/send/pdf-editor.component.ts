import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  HostListener,
  Injector,
  OnInit,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild
} from '@angular/core';
import { TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { forkJoin } from 'rxjs';
import { finalize } from 'rxjs/operators';
import { GlobalWorkerOptions, PDFDocumentLoadingTask, PDFDocumentProxy, RenderTask, getDocument } from 'pdfjs-dist';

import { Draft, DraftField, DraftRecipient, FIELD_TYPES, FieldType, SigningAction } from '../../core/models/signing.model';
import { SigningService } from '../../core/services/signing.service';
import { IconComponent } from '../../shared/ui/icon.component';

const BASE_SCALE = 1.25;
const MIN_ZOOM = 0.5;
const MAX_ZOOM = 2.5;
const MIN_SIZE = 0.01;
const MAX_FIELDS = 500;
const HISTORY_LIMIT = 100;
const THUMBNAIL_LIMIT = 200;
const PALETTE = ['#2453d4', '#17794a', '#7c3aed', '#b06a00', '#be123c', '#0e7490'];

const DEFAULT_SIZE: Record<FieldType, [number, number]> = {
  SIGNATURE: [0.26, 0.07],
  INITIALS: [0.1, 0.05],
  NAME: [0.24, 0.03],
  DATE: [0.16, 0.03],
  TEXT: [0.24, 0.03],
  CHECKBOX: [0.025, 0.025],
  COMPANY: [0.24, 0.03],
  JOB_TITLE: [0.24, 0.03]
};

/**
 * Prepares a PDF for signing: places typed fields for each signer, with thumbnails, zoom, undo and
 * redo, drag and resize, and exact coordinate inputs. Coordinates are stored as fractions of the page
 * (top-left origin), which is what the server validates and renders.
 */
@Component({
  selector: 'app-pdf-editor',
  standalone: true,
  imports: [FormsModule, TitleCasePipe, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './pdf-editor.component.html',
  styleUrl: './pdf-editor.component.scss'
})
export class PdfEditorComponent implements OnInit {

  readonly tenant = input.required<number>();
  readonly documentId = input.required<number>();
  readonly version = input.required<number>();
  /** Recipient id to action. Only SIGN recipients may own fields. */
  readonly actions = input<Record<string, SigningAction>>({});
  readonly dirtyChange = output<boolean>();

  readonly fieldTypes = FIELD_TYPES;
  readonly minZoom = MIN_ZOOM;
  readonly maxZoom = MAX_ZOOM;

  private readonly api = inject(SigningService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);

  private readonly canvasRef = viewChild<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly overlayRef = viewChild<ElementRef<HTMLDivElement>>('overlay');

  private doc: PDFDocumentProxy | null = null;
  private loadingTask: PDFDocumentLoadingTask | null = null;
  private renderTask: RenderTask | null = null;
  private renderGeneration = 0;
  private destroyed = false;
  private revision = 0;
  private recipients: DraftRecipient[] = [];
  private undoStack: string[] = [];
  private redoStack: string[] = [];

  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly ready = signal(false);
  readonly rendering = signal(false);
  readonly dirty = signal(false);
  readonly pageCount = signal(0);
  readonly currentPage = signal(1);
  readonly zoom = signal(1);
  readonly pageWidth = signal(0);
  readonly pageHeight = signal(0);
  readonly fields = signal<DraftField[]>([]);
  readonly selectedId = signal<string | null>(null);
  readonly activeRecipientId = signal<string>('');
  readonly activeType = signal<FieldType>('SIGNATURE');
  readonly thumbnails = signal<string[]>([]);
  readonly undoCount = signal(0);
  readonly redoCount = signal(0);
  readonly recipientList = signal<DraftRecipient[]>([]);

  readonly signers = computed(() => this.recipientList().filter(r => this.actions()[r.id] === 'SIGN'));
  readonly pageFields = computed(() => this.fields().filter(f => f.page === this.currentPage()));
  readonly selected = computed(() => this.fields().find(f => f.id === this.selectedId()) ?? null);
  readonly canPlace = computed(() => this.actions()[this.activeRecipientId()] === 'SIGN' && !this.rendering());
  readonly zoomLabel = computed(() => `${Math.round(this.zoom() * 100)}%`);

  /** Problems that block continuing to review. Empty when every signer can sign. */
  readonly problems = computed(() => {
    const out: string[] = [];
    const fields = this.fields();
    for (const recipient of this.signers()) {
      if (!fields.some(f => f.recipientId === recipient.id)) {
        out.push(`${recipient.name} needs at least one field.`);
      }
    }
    for (const field of fields) {
      if (this.actions()[field.recipientId] !== 'SIGN') {
        out.push('Approvers cannot own fields. Remove the field or change the recipient to Sign.');
        break;
      }
    }
    return out;
  });

  ngOnInit(): void {
    GlobalWorkerOptions.workerSrc = '/pdfjs/pdf.worker.min.mjs';
    this.destroyRef.onDestroy(() => {
      this.destroyed = true;
      this.renderTask?.cancel();
      void this.loadingTask?.destroy();
    });
    this.load();
  }

  private load(): void {
    this.loading.set(true);
    this.error.set('');
    forkJoin({
      pdf: this.api.downloadForPreparation(this.tenant(), this.documentId(), this.version()),
      draft: this.api.getDraft(this.tenant(), this.documentId(), this.version())
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: ({ pdf, draft }) => void this.open(pdf, draft),
      error: (e: unknown) => this.fail(e)
    });
  }

  private async open(bytes: ArrayBuffer, draft: Draft): Promise<void> {
    try {
      this.loadingTask = getDocument({ data: new Uint8Array(bytes.slice(0)), isEvalSupported: false });
      this.doc = await this.loadingTask.promise;
      if (this.destroyed) {
        return;
      }
      this.pageCount.set(this.doc.numPages);
      this.revision = draft.revision;
      this.recipients = draft.recipients;
      this.recipientList.set(draft.recipients);
      const known = new Set(draft.recipients.map(r => r.id));
      this.fields.set(draft.fields.filter(f => known.has(f.recipientId)));
      this.activeRecipientId.set(this.signers()[0]?.id ?? draft.recipients[0]?.id ?? '');
      this.undoStack = [];
      this.redoStack = [];
      this.syncCounts();
      this.dirty.set(false);
      this.ready.set(true);
      this.loading.set(false);
      // The canvas exists only after Angular renders the ready block, so draw on the next render pass.
      afterNextRender(() => void this.renderPage(), { injector: this.injector });
      void this.buildThumbnails();
    } catch (e) {
      this.fail(e);
    }
  }

  private fail(e: unknown): void {
    this.loading.set(false);
    this.rendering.set(false);
    this.error.set(messageOf(e, 'The document could not be prepared.'));
  }

  // Rendering

  async renderPage(): Promise<void> {
    if (!this.doc || this.destroyed) {
      return;
    }
    const generation = ++this.renderGeneration;
    this.renderTask?.cancel();
    this.rendering.set(true);
    try {
      const page = await this.doc.getPage(this.currentPage());
      const viewport = page.getViewport({ scale: BASE_SCALE * this.zoom() });
      const canvas = this.canvasRef()?.nativeElement;
      if (!canvas || generation !== this.renderGeneration) {
        return;
      }
      const width = Math.floor(viewport.width);
      const height = Math.floor(viewport.height);
      canvas.width = width;
      canvas.height = height;
      this.pageWidth.set(width);
      this.pageHeight.set(height);
      this.renderTask = page.render({ canvas, viewport });
      await this.renderTask.promise;
    } catch (e) {
      if (!this.isCancel(e) && generation === this.renderGeneration) {
        this.error.set('This page could not be drawn. Try another page.');
      }
    } finally {
      if (generation === this.renderGeneration) {
        this.rendering.set(false);
      }
    }
  }

  private async buildThumbnails(): Promise<void> {
    if (!this.doc) {
      return;
    }
    const count = Math.min(this.doc.numPages, THUMBNAIL_LIMIT);
    const list: string[] = [];
    for (let i = 1; i <= count && !this.destroyed; i++) {
      const page = await this.doc.getPage(i);
      const viewport = page.getViewport({ scale: 0.2 });
      const canvas = document.createElement('canvas');
      canvas.width = Math.floor(viewport.width);
      canvas.height = Math.floor(viewport.height);
      await page.render({ canvas, viewport }).promise;
      list.push(canvas.toDataURL('image/jpeg', 0.8));
      if (i % 5 === 0 || i === count) {
        this.thumbnails.set([...list]);
      }
    }
  }

  goTo(page: number): void {
    if (this.rendering() || page < 1 || page > this.pageCount() || page === this.currentPage()) {
      return;
    }
    this.selectedId.set(null);
    this.currentPage.set(page);
    void this.renderPage();
  }

  setZoom(value: number): void {
    if (this.rendering()) {
      return;
    }
    const next = Math.round(Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, value)) * 100) / 100;
    if (next === this.zoom()) {
      return;
    }
    this.zoom.set(next);
    void this.renderPage();
  }

  fitWidth(container: HTMLElement): void {
    const available = container.clientWidth - 32;
    if (available > 0 && this.pageWidth() > 0) {
      this.setZoom(available / (this.pageWidth() / this.zoom()));
    }
  }

  // Selection and placement

  select(id: string | null): void {
    this.selectedId.set(id);
  }

  setActiveRecipient(id: string): void {
    this.activeRecipientId.set(id);
  }

  setActiveType(type: FieldType): void {
    this.activeType.set(type);
  }

  onOverlayClick(event: MouseEvent): void {
    if (event.target !== event.currentTarget) {
      return;
    }
    const overlay = this.overlayRef()?.nativeElement;
    if (!overlay) {
      return;
    }
    this.select(null);
    if (!this.canPlace()) {
      this.notice.set('Choose a recipient who signs before placing a field.');
      return;
    }
    if (this.fields().length >= MAX_FIELDS) {
      this.error.set(`A document can have at most ${MAX_FIELDS} fields.`);
      return;
    }
    const rect = overlay.getBoundingClientRect();
    const [w, h] = DEFAULT_SIZE[this.activeType()];
    const x = clamp((event.clientX - rect.left) / rect.width - w / 2, 0, 1 - w);
    const y = clamp((event.clientY - rect.top) / rect.height - h / 2, 0, 1 - h);
    const field: DraftField = {
      id: crypto.randomUUID(),
      recipientId: this.activeRecipientId(),
      type: this.activeType(),
      page: this.currentPage(),
      x: round4(x),
      y: round4(y),
      width: w,
      height: h,
      required: true
    };
    this.commit(() => this.fields.update(list => [...list, field]));
    this.select(field.id);
    this.error.set('');
    this.notice.set('');
  }

  remove(id: string): void {
    this.commit(() => this.fields.update(list => list.filter(f => f.id !== id)));
    if (this.selectedId() === id) {
      this.select(null);
    }
  }

  toggleRequired(id: string): void {
    this.commit(() => this.fields.update(list => list.map(f => f.id === id ? { ...f, required: !f.required } : f)));
  }

  changeType(id: string, type: FieldType): void {
    this.commit(() => this.fields.update(list => list.map(f => f.id === id ? { ...f, type } : f)));
  }

  changeRecipient(id: string, recipientId: string): void {
    if (this.actions()[recipientId] !== 'SIGN') {
      this.error.set('Only recipients who sign can own fields.');
      return;
    }
    this.commit(() => this.fields.update(list => list.map(f => f.id === id ? { ...f, recipientId } : f)));
  }

  /** Applies a coordinate typed as a percentage of the page. Values are clamped to the page. */
  setCoordinate(id: string, key: 'x' | 'y' | 'width' | 'height', percent: number): void {
    if (!Number.isFinite(percent)) {
      return;
    }
    const value = percent / 100;
    const change: Partial<DraftField> = {};
    change[key] = value;
    this.commit(() => this.patch(id, change));
  }

  // Dragging

  startDrag(event: PointerEvent, field: DraftField, mode: 'move' | 'resize'): void {
    if (event.button !== 0) {
      return;
    }
    event.stopPropagation();
    event.preventDefault();
    this.select(field.id);
    const overlay = this.overlayRef()?.nativeElement;
    if (!overlay) {
      return;
    }
    const target = event.currentTarget as HTMLElement;
    const rect = overlay.getBoundingClientRect();
    const startX = event.clientX;
    const startY = event.clientY;
    const original = { ...field };
    let moved = false;
    this.snapshot();
    target.setPointerCapture(event.pointerId);

    const onMove = (e: PointerEvent) => {
      if (e.pointerId !== event.pointerId) {
        return;
      }
      const dx = (e.clientX - startX) / rect.width;
      const dy = (e.clientY - startY) / rect.height;
      if (Math.abs(dx) < 0.0005 && Math.abs(dy) < 0.0005) {
        return;
      }
      moved = true;
      if (mode === 'move') {
        this.patch(field.id, { x: original.x + dx, y: original.y + dy });
      } else {
        this.patch(field.id, { width: original.width + dx, height: original.height + dy });
      }
      this.dirty.set(true);
    };
    const onEnd = (e: PointerEvent) => {
      if (e.pointerId !== event.pointerId) {
        return;
      }
      target.removeEventListener('pointermove', onMove);
      target.removeEventListener('pointerup', onEnd);
      target.removeEventListener('pointercancel', onEnd);
      if (!moved) {
        this.undoStack.pop();
        this.syncCounts();
      } else {
        this.emitDirty();
      }
    };
    target.addEventListener('pointermove', onMove);
    target.addEventListener('pointerup', onEnd);
    target.addEventListener('pointercancel', onEnd);
  }

  // Keyboard

  @HostListener('window:beforeunload', ['$event'])
  onBeforeUnload(event: BeforeUnloadEvent): void {
    if (this.dirty()) {
      event.preventDefault();
      event.returnValue = '';
    }
  }

  onKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement;
    const typing = target.closest('input, textarea, select') !== null;
    const mod = event.ctrlKey || event.metaKey;
    if (mod && !event.shiftKey && event.key.toLowerCase() === 'z') {
      event.preventDefault();
      this.undo();
      return;
    }
    if (mod && (event.key.toLowerCase() === 'y' || (event.shiftKey && event.key.toLowerCase() === 'z'))) {
      event.preventDefault();
      this.redo();
      return;
    }
    if (typing) {
      return;
    }
    const id = this.selectedId();
    if (!id) {
      return;
    }
    if (event.key === 'Delete' || event.key === 'Backspace') {
      event.preventDefault();
      this.remove(id);
      return;
    }
    const step = event.shiftKey ? 0.02 : 0.005;
    const moves: Record<string, [number, number]> = {
      ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step]
    };
    const delta = moves[event.key];
    if (delta) {
      event.preventDefault();
      const field = this.fields().find(f => f.id === id);
      if (field) {
        this.commit(() => this.patch(id, { x: field.x + delta[0], y: field.y + delta[1] }));
      }
    }
  }

  // History

  undo(): void {
    if (!this.undoStack.length) {
      return;
    }
    this.redoStack.push(JSON.stringify(this.fields()));
    this.fields.set(JSON.parse(this.undoStack.pop() as string) as DraftField[]);
    this.afterHistory();
  }

  redo(): void {
    if (!this.redoStack.length) {
      return;
    }
    this.undoStack.push(JSON.stringify(this.fields()));
    this.fields.set(JSON.parse(this.redoStack.pop() as string) as DraftField[]);
    this.afterHistory();
  }

  private snapshot(): void {
    this.undoStack.push(JSON.stringify(this.fields()));
    if (this.undoStack.length > HISTORY_LIMIT) {
      this.undoStack.shift();
    }
    this.redoStack = [];
    this.syncCounts();
  }

  private commit(mutate: () => void): void {
    this.snapshot();
    mutate();
    this.emitDirty();
  }

  private afterHistory(): void {
    this.syncCounts();
    this.emitDirty();
    if (this.selectedId() && !this.fields().some(f => f.id === this.selectedId())) {
      this.select(null);
    }
  }

  private emitDirty(): void {
    this.dirty.set(true);
    this.dirtyChange.emit(true);
  }

  private syncCounts(): void {
    this.undoCount.set(this.undoStack.length);
    this.redoCount.set(this.redoStack.length);
  }

  private patch(id: string, change: Partial<DraftField>): void {
    this.fields.update(list => list.map(f => {
      if (f.id !== id) {
        return f;
      }
      const width = clamp(change.width ?? f.width, MIN_SIZE, 1);
      const height = clamp(change.height ?? f.height, MIN_SIZE, 1);
      const x = clamp(change.x ?? f.x, 0, 1 - width);
      const y = clamp(change.y ?? f.y, 0, 1 - height);
      return { ...f, x: round4(x), y: round4(y), width: round4(width), height: round4(height) };
    }));
  }

  // Saving

  /** Saves the placement. Resolves true on success so the wizard can continue. */
  save(): Promise<boolean> {
    if (this.saving() || this.loading()) {
      return Promise.resolve(false);
    }
    this.saving.set(true);
    this.error.set('');
    this.notice.set('');
    const body: Draft = { revision: this.revision, recipients: this.recipients, fields: this.fields() };
    return new Promise<boolean>(resolve => {
      this.api.saveDraft(this.tenant(), this.documentId(), this.version(), body).pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.saving.set(false))
      ).subscribe({
        next: saved => {
          this.revision = saved.revision;
          this.dirty.set(false);
          this.dirtyChange.emit(false);
          this.notice.set('Placement saved.');
          resolve(true);
        },
        error: (e: unknown) => {
          this.error.set(messageOf(e, 'Placement could not be saved.'));
          resolve(false);
        }
      });
    });
  }

  // Helpers used by the template

  colorOf(recipientId: string): string {
    const index = this.recipientList().findIndex(r => r.id === recipientId);
    return PALETTE[Math.max(0, index) % PALETTE.length];
  }

  nameOf(recipientId: string): string {
    return this.recipientList().find(r => r.id === recipientId)?.name ?? 'Unknown recipient';
  }

  labelOf(field: DraftField): string {
    return `${field.type.replace('_', ' ').toLowerCase()} · ${this.nameOf(field.recipientId)}`;
  }

  round(value: number): number {
    return Math.round(value * 10) / 10;
  }

  trackField(_: number, field: DraftField): string {
    return field.id;
  }

  private isCancel(e: unknown): boolean {
    return typeof e === 'object' && e !== null && (e as { name?: string }).name === 'RenderingCancelledException';
  }
}

function clamp(value: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, value));
}

function round4(value: number): number {
  return Math.round(value * 10000) / 10000;
}

function messageOf(e: unknown, fallback: string): string {
  const err = e as { error?: { message?: string; detail?: string }; message?: string };
  return err?.error?.message || err?.error?.detail || (err?.message && err.message.length < 200 ? err.message : fallback);
}
