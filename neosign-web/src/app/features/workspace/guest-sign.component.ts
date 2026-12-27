import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  computed,
  inject,
  signal,
  viewChild
} from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { GlobalWorkerOptions, PDFDocumentProxy, RenderTask, getDocument } from 'pdfjs-dist';
import { finalize } from 'rxjs';

import { DraftField } from '../../core/models/signing.model';
import { ConfirmService } from '../../shared/ui/confirm.service';
import { IconComponent } from '../../shared/ui/icon.component';
import { SignaturePadComponent } from '../../shared/ui/signature-pad.component';

interface GuestReview {
  title: string;
  action: 'SIGN' | 'APPROVE';
  fields: DraftField[];
}

const VIEW_SCALE = 1.2;

/**
 * Public signing page reached through a private invitation link. The token is read from the URL
 * fragment (so it is not sent to a server in a query string) and then removed from the address bar.
 * The page never shows account navigation and never reveals other documents.
 */
@Component({
  selector: 'app-guest-sign',
  standalone: true,
  imports: [FormsModule, IconComponent, SignaturePadComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './guest-sign.component.html',
  styleUrl: './guest-sign.component.scss'
})
export class GuestSignComponent implements OnInit {

  private readonly http = inject(HttpClient);
  private readonly confirm = inject(ConfirmService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly canvasRef = viewChild<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly base = '/api/v1/guest-sign/';

  private token = '';
  private doc: PDFDocumentProxy | null = null;
  private renderTask: RenderTask | null = null;

  readonly phase = signal<'loading' | 'invalid' | 'ready' | 'done'>('loading');
  readonly review = signal<GuestReview | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly outcome = signal<'SIGN' | 'APPROVE' | 'REJECT' | null>(null);
  readonly consent = signal(false);
  readonly values = signal<Partial<Record<string, string>>>({});
  readonly pdfReady = signal(false);
  readonly page = signal(1);
  readonly pages = signal(0);
  readonly pageWidth = signal(0);
  readonly pageHeight = signal(0);
  readonly fields = computed(() => this.review()?.fields ?? []);
  readonly pageFields = computed(() => this.fields().filter(f => f.page === this.page()));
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
  readonly isSigning = computed(() => this.review()?.action === 'SIGN');
  readonly canSign = computed(() => this.consent() && !this.invalidPhotos().size && this.missing().length === 0 && !this.busy());

  ngOnInit(): void {
    GlobalWorkerOptions.workerSrc = '/pdfjs/pdf.worker.min.mjs';
    this.token = location.hash.slice(1);
    history.replaceState(null, '', location.pathname + location.search);
    this.destroyRef.onDestroy(() => {
      this.renderTask?.cancel();
      void this.doc?.destroy();
    });
    if (!this.token) {
      this.phase.set('invalid');
      return;
    }
    this.http.post<GuestReview>(this.base + 'review', { token: this.token }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => {
        this.review.set(r);
        this.phase.set('ready');
        this.loadPdf();
      },
      error: (e: HttpErrorResponse) => {
        this.phase.set('invalid');
        this.error.set(this.explain(e, 'This invitation is no longer available. Ask the sender for a new link.'));
      }
    });
  }

  private loadPdf(): void {
    this.http.post(this.base + 'pdf', { token: this.token }, { responseType: 'arraybuffer' }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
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
          this.error.set('The document could not be displayed. Try again later.');
        }
      },
      error: (e: HttpErrorResponse) => this.error.set(this.explain(e, 'The document is unavailable right now.'))
    });
  }

  async renderPage(): Promise<void> {
    if (!this.doc) {
      return;
    }
    this.renderTask?.cancel();
    this.pdfReady.set(false);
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
      this.pdfReady.set(true);
    } catch {
      // A render cancelled by page navigation is expected.
    }
  }

  goTo(page: number): void {
    if (page < 1 || page > this.pages() || page === this.page()) {
      return;
    }
    this.page.set(page);
    void this.renderPage();
  }

  setValue(id: string, value: string): void {
    this.values.update(v => ({ ...v, [id]: value }));
  }

  focusField(id: string): void {
    document.getElementById('field-' + id)?.scrollIntoView({ block: 'center', behavior: 'smooth' });
  }

  setCheckbox(id: string, checked: boolean): void {
    this.setValue(id, checked ? 'true' : 'false');
  }

  fieldLabel(field: DraftField): string {
    return field.type.replace('_', ' ').toLowerCase();
  }

  async submit(action: 'SIGN' | 'APPROVE' | 'REJECT'): Promise<void> {
    if (this.busy()) {
      return;
    }
    if (action === 'SIGN' && !this.canSign()) {
      return;
    }
    const ok = await this.confirm.ask({
      title: action === 'SIGN' ? 'Sign this document?' : action === 'APPROVE' ? 'Approve this document?' : 'Reject this document?',
      message: action === 'SIGN'
        ? 'Your signature and entries will be applied to the document. This cannot be undone.'
        : action === 'APPROVE'
          ? 'Approving records your approval for this document.'
          : 'Rejecting stops this request for everyone.',
      confirmLabel: action === 'SIGN' ? 'Sign' : action === 'APPROVE' ? 'Approve' : 'Reject',
      danger: action === 'REJECT'
    });
    if (!ok) {
      return;
    }
    const values: Record<string, string> = {};
    for (const f of this.fields()) {
      const v = this.values()[f.id];
      if (v) {
        values[f.id] = v;
      }
    }
    this.busy.set(true);
    this.error.set('');
    this.http.post(this.base + 'act', {
      token: this.token,
      action,
      consent: action === 'SIGN' ? this.consent() : false,
      values: action === 'SIGN' ? values : {}
    }).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.busy.set(false))).subscribe({
      next: () => {
        this.token = '';
        this.outcome.set(action);
        this.phase.set('done');
      },
      error: (e: HttpErrorResponse) => this.error.set(this.explain(e, 'Your response could not be recorded. Check the required fields and try again.'))
    });
  }

  private explain(e: HttpErrorResponse, fallback: string): string {
    if (e.status === 429) {
      return 'Too many attempts. Wait a minute and try again.';
    }
    return fallback;
  }
}
