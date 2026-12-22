import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  input,
  output,
  signal,
  viewChild
} from '@angular/core';

/** Maximum points kept per signature. Keeps the encoded value under the server's 10,000 character limit. */
export const MAX_DRAWN_POINTS = 698;
const TYPED_MAX = 100;

export type SignatureMode = 'typed' | 'drawn';

/**
 * Typed or handwritten signature capture. Emits the value the server stores:
 *  - typed: plain text (letters, digits, punctuation; no control characters)
 *  - drawn: "draw:" followed by normalised x,y points separated by ';' with '|' between strokes
 * Emits an empty string until the signature is complete, so the parent can require it.
 */
@Component({
  selector: 'ns-signature-pad',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="sig" role="group" [attr.aria-label]="label()">
      <div class="sig__tabs" role="tablist" aria-label="Signature method">
        <button type="button" role="tab" class="sig__tab" [attr.aria-selected]="mode() === 'typed'"
                [class.sig__tab--active]="mode() === 'typed'" (click)="setMode('typed')">Type</button>
        <button type="button" role="tab" class="sig__tab" [attr.aria-selected]="mode() === 'drawn'"
                [class.sig__tab--active]="mode() === 'drawn'" (click)="setMode('drawn')">Draw</button>
      </div>

      @if (mode() === 'typed') {
        <label class="sig__label">
          Type your full name
          <input class="sig__text" type="text" maxlength="100" autocomplete="name"
                 [value]="typedText()" (input)="onType($event)" />
        </label>
        <div class="sig__preview" aria-live="polite">
          @if (typedText().trim()) {
            <span class="sig__typed" style="font-family: Arial, sans-serif !important; font-style: normal !important; font-weight: 400 !important; letter-spacing: normal !important; color: #000000 !important;">{{ typedText().trim() }}</span>
          } @else {
            <span class="sig__placeholder">Your typed signature appears here</span>
          }
        </div>
      } @else {
        <canvas #pad class="sig__canvas" width="960" height="320"
                aria-label="Drawing area. Use a mouse, pen or finger to sign."
                (pointerdown)="start($event)" (pointermove)="move($event)"
                (pointerup)="end()" (pointercancel)="end()" (pointerleave)="end()"></canvas>
        <div class="sig__actions">
          <span class="sig__count">{{ pointCount() }} / {{ maxPoints }} points</span>
          <button type="button" class="btn btn--ghost btn--small" (click)="undo()" [disabled]="!strokes().length">Undo stroke</button>
          <button type="button" class="btn btn--ghost btn--small" (click)="clear()" [disabled]="!strokes().length">Clear</button>
        </div>
      }
    </div>
  `
})
export class SignaturePadComponent {
  readonly label = input('Signature');
  readonly valueChange = output<string>();

  readonly maxPoints = MAX_DRAWN_POINTS;
  readonly mode = signal<SignatureMode>('typed');
  readonly typedText = signal('');
  readonly strokes = signal<Array<Array<[number, number]>>>([]);
  readonly pointCount = computed(() => this.strokes().reduce((n, s) => n + s.length, 0));

  private readonly canvas = viewChild<ElementRef<HTMLCanvasElement>>('pad');
  private drawing = false;

  setMode(mode: SignatureMode): void {
    if (this.mode() === mode) {
      return;
    }
    this.mode.set(mode);
    this.emit();
  }

  onType(event: Event): void {
    const value = (event.target as HTMLInputElement).value.slice(0, TYPED_MAX);
    this.typedText.set(value);
    this.emit();
  }

  start(event: PointerEvent): void {
    if (!event.isPrimary || event.button !== 0 || this.pointCount() >= this.maxPoints) {
      return;
    }
    const canvas = this.canvas()?.nativeElement;
    canvas?.setPointerCapture(event.pointerId);
    this.drawing = true;
    this.strokes.update(s => [...s, []]);
    this.addPoint(event);
  }

  move(event: PointerEvent): void {
    if (!this.drawing || !event.isPrimary) {
      return;
    }
    this.addPoint(event);
  }

  end(): void {
    if (!this.drawing) {
      return;
    }
    this.drawing = false;
    this.strokes.update(s => s.filter(stroke => stroke.length > 0));
    this.emit();
  }

  undo(): void {
    this.strokes.update(s => s.slice(0, -1));
    this.redraw();
    this.emit();
  }

  clear(): void {
    this.strokes.set([]);
    this.redraw();
    this.emit();
  }

  private addPoint(event: PointerEvent): void {
    const canvas = this.canvas()?.nativeElement;
    if (!canvas || this.pointCount() >= this.maxPoints) {
      return;
    }
    const rect = canvas.getBoundingClientRect();
    const x = clamp01((event.clientX - rect.left) / rect.width);
    const y = clamp01((event.clientY - rect.top) / rect.height);
    const rounded: [number, number] = [round3(x), round3(y)];
    this.strokes.update(s => {
      const copy = s.map(stroke => [...stroke]);
      copy[copy.length - 1].push(rounded);
      return copy;
    });
    this.redraw();
  }

  private redraw(): void {
    const canvas = this.canvas()?.nativeElement;
    const ctx = canvas?.getContext('2d');
    if (!canvas || !ctx) {
      return;
    }
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.lineWidth = 4;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = '#111827';
    for (const stroke of this.strokes()) {
      if (stroke.length < 2) {
        continue;
      }
      ctx.beginPath();
      ctx.moveTo(stroke[0][0] * canvas.width, stroke[0][1] * canvas.height);
      for (let i = 1; i < stroke.length; i++) {
        ctx.lineTo(stroke[i][0] * canvas.width, stroke[i][1] * canvas.height);
      }
      ctx.stroke();
    }
  }

  /** Builds the server encoding. Single-point strokes are dropped because they draw nothing. */
  encodeDrawing(): string {
    const usable = this.strokes().filter(stroke => stroke.length >= 2);
    if (!usable.length) {
      return '';
    }
    return 'draw:' + usable
      .map(stroke => stroke.map(([x, y]) => `${x.toFixed(3)},${y.toFixed(3)}`).join(';'))
      .join(';|;');
  }

  private emit(): void {
    if (this.mode() === 'typed') {
      this.valueChange.emit(this.typedText().trim());
    } else {
      this.valueChange.emit(this.encodeDrawing());
    }
  }
}

function clamp01(value: number): number {
  return Math.max(0, Math.min(1, Number.isFinite(value) ? value : 0));
}

function round3(value: number): number {
  return Math.round(value * 1000) / 1000;
}
