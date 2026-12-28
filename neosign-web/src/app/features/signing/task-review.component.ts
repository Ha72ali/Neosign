import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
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
import { GlobalWorkerOptions, PDFDocumentProxy, RenderTask, getDocument } from 'pdfjs-dist';
import { finalize } from 'rxjs';

import { DraftField } from '../../core/models/signing.model';
import { SigningService } from '../../core/services/signing.service';
import { ConfirmService } from '../../shared/ui/confirm.service';
import { SignaturePadComponent } from '../../shared/ui/signature-pad.component';

const VIEW_SCALE = 1.2;

/**
 * Recipient view of an assigned signing or approval task. Shows the original PDF with the fields
 * assigned to the signed-in user, collects typed or drawn signatures, then submits the real
 * sign endpoint or the approve/reject endpoint. Nothing is submitted until required fields are valid.
 */
@Component({
  selector: 'app-task-review',
  standalone: true,
  imports: [FormsModule, SignaturePadComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './task-review.component.html',
  styleUrl: './task-review.component.scss'
})
export class TaskReviewComponent implements OnInit {

  readonly tenant = input.required<number>();
  readonly requestId = input.required<number>();
  readonly title = input('');
  readonly closed = output<void>();
  readonly finished = output<string>();

  private readonly api = inject(SigningService);
  private readonly confirm = inject(ConfirmService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly canvasRef = viewChild<ElementRef<HTMLCanvasElement>>('canvas');

  private doc: PDFDocumentProxy | null = null;
  private renderTask: RenderTask | null = null;

  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly action = signal<'SIGN' | 'APPROVE'>('SIGN');
  readonly fields = signal<DraftField[]>([]);
  readonly values = signal<Partial<Record<string, string>>>({});
  readonly consent = signal(false);
  readonly page = signal(1);
  readonly pages = signal(0);
  readonly rendering = signal(false);
  readonly pageWidth = signal(0);
  readonly pageHeight = signal(0);
  readonly activeField = signal<string | null>(null);
  readonly signatureApplied = signal<string | null>(null);
  private signatureMessageTimer: ReturnType<typeof setTimeout> | null = null;

  readonly pageFields = computed(() => this.fields().filter(f => f.page === this.page()));
  readonly signing = computed(() => this.action() === 'SIGN');
  readonly invalidPhotos = signal(new Set<string>());
  setPhotoInvalid(id: string, invalid: boolean): void {
    const ids = new Set(this.invalidPhotos());
    if (invalid) ids.add(id);
    else ids.delete(id);
    this.invalidPhotos.set(ids);
  }

  readonly missing = computed(() => this.fields()
    .filter(f => f.required)
    .filter(f => {
      const v = (this.values()[f.id] ?? '').trim();
      return f.type === 'CHECKBOX' ? v !== 'true' : v === '';
    }));
  readonly canSubmit = computed(() => this.signing()
    ? this.consent() && !this.invalidPhotos().size && this.missing().length === 0 && !this.busy()
    : !this.busy());

  ngOnInit(): void {
    GlobalWorkerOptions.workerSrc = '/pdfjs/pdf.worker.min.mjs';
    this.destroyRef.onDestroy(() => {
      this.renderTask?.cancel();
      void this.doc?.destroy();
    });
    this.api.reviewTask(this.tenant(), this.requestId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => {
        this.action.set(r.action === 'APPROVE' ? 'APPROVE' : 'SIGN');
        this.fields.set(r.fields);
        this.loadPdf();
      },
      error: e => this.fail(e)
    });
  }

  private loadPdf(): void {
    this.api.reviewPdf(this.tenant(), this.requestId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: async bytes => {
        try {
          this.doc = await getDocument({ data: new Uint8Array(bytes), isEvalSupported: false }).promise;
          this.pages.set(this.doc.numPages);
          const firstSignature = [...this.fields()]
            .filter(f =>
              (f.type === 'SIGNATURE' || f.type === 'INITIALS') &&
              f.page >= 1 && f.page <= this.pages())
            .sort((a, b) =>
              a.page - b.page || a.y - b.y || a.x - b.x)[0];

          if (firstSignature) {
            this.page.set(firstSignature.page);
          }
          this.loading.set(false);
          // The canvas is created by the next change-detection pass after loading completes.
          setTimeout(async () => {
            await this.renderPage();

            if (firstSignature &&
                this.page() === firstSignature.page) {
              requestAnimationFrame(() => {
                const target = document.getElementById(
                  'pdf-field-' + firstSignature.id
                );
                target?.scrollIntoView({
                  block: 'center',
                  inline: 'center',
                  behavior: 'smooth'
                });
                target?.focus({ preventScroll: true });
              });
            }
          });
        } catch {
          this.loading.set(false);
          this.error.set('The document could not be displayed.');
        }
      },
      error: e => this.fail(e)
    });
  }

  async renderPage(): Promise<void> {
    if (!this.doc) {
      return;
    }
    this.renderTask?.cancel();
    this.rendering.set(true);
    try {
      const page = await this.doc.getPage(this.page());
      const viewport = page.getViewport({ scale: VIEW_SCALE });
      const canvas = this.canvasRef()?.nativeElement;
      if (!canvas) {
        return;
      }
      canvas.width = Math.floor(viewport.width);
      canvas.height = Math.floor(viewport.height);
      this.pageWidth.set(canvas.width);
      this.pageHeight.set(canvas.height);
      this.renderTask = page.render({ canvas, viewport });
      await this.renderTask.promise;
    } catch {
      // A cancelled render during navigation is expected; anything else keeps the last page visible.
    } finally {
      this.rendering.set(false);
    }
  }

  goTo(page: number): void {
    if (page < 1 || page > this.pages() || page === this.page() || this.rendering()) {
      return;
    }
    this.page.set(page);
    void this.renderPage();
  }

  focusField(field: DraftField): void {
    if (field.page !== this.page()) {
      this.goTo(field.page);
    }
    this.activeField.set(field.id);
    document.getElementById('task-field-' + field.id)?.scrollIntoView({ block: 'center', behavior: 'smooth' });
  }

  setValue(id: string, value: string): void {
    this.values.update(v => ({ ...v, [id]: value }));
  }

  markSignatureApplied(id: string): void {
    if (!(this.values()[id] ?? '').trim()) return;
    this.signatureApplied.set(id);
    if (this.signatureMessageTimer) clearTimeout(this.signatureMessageTimer);
    this.signatureMessageTimer = setTimeout(() => this.signatureApplied.set(null), 2600);
  }

  setCheckbox(id: string, checked: boolean): void {
    this.setValue(id, checked ? 'true' : 'false');
  }

  async submit(): Promise<void> {
    if (!this.canSubmit()) {
      return;
    }
    if (this.signing()) {
      const ok = await this.confirm.ask({
        title: 'Sign this document?',
        message: 'Your signature and entries will be applied to the document. This cannot be undone.',
        confirmLabel: 'Sign document'
      });
      if (!ok) {
        return;
      }
      this.run(this.api.submitSignature(this.tenant(), this.requestId(), this.cleanValues()), () => this.finished.emit('SIGNED'));
    }
  }

  async act(action: 'APPROVE' | 'REJECT'): Promise<void> {
    const ok = await this.confirm.ask({
      title: action === 'APPROVE' ? 'Approve this document?' : 'Reject this document?',
      message: action === 'APPROVE'
        ? 'Approving moves the request to the next recipient or completes it.'
        : 'Rejecting stops the request for every recipient.',
      confirmLabel: action === 'APPROVE' ? 'Approve' : 'Reject',
      danger: action === 'REJECT'
    });
    if (ok) {
      this.run(this.api.actOnTask(this.tenant(), this.requestId(), action), () => this.finished.emit(action));
    }
  }

  private cleanValues(): Record<string, string> {
    const out: Record<string, string> = {};
    for (const f of this.fields()) {
      const v = this.values()[f.id];
      if (v !== undefined && v !== '') {
        out[f.id] = v;
      }
    }
    return out;
  }

  fieldLabel(field: DraftField): string {
    return field.type.replace('_', ' ').toLowerCase();
  }

  private run(request: ReturnType<SigningService['submitSignature']>, next: () => void): void {
    this.busy.set(true);
    this.error.set('');
    request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.busy.set(false))).subscribe({
      next: () => next(),
      error: e => this.error.set(messageOf(e))
    });
  }

  private fail(e: unknown): void {
    this.loading.set(false);
    this.error.set(messageOf(e));
  }
}

function messageOf(e: unknown): string {
  const err = e as { status?: number; error?: { message?: string } };
  if (err?.status === 403 || err?.status === 404) {
    return 'This task is no longer available to you.';
  }
  return err?.error?.message || 'The request failed. Try again.';
}
