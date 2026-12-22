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

export type SignatureMode = 'typed' | 'drawn' | 'photo';

/**
 * Typed, photographed or handwritten signature capture. Emits the value the server stores:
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
        <button type="button" role="tab" class="sig__tab" [attr.aria-selected]="mode() === 'photo'"
                [class.sig__tab--active]="mode() === 'photo'" (click)="setMode('photo')">Photo Upload</button>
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
      } @else if (mode() === 'photo') {
        <label>Signature photo (PNG or JPEG, 100–512 KB, up to 4 megapixels)
          <input type="file" accept="image/png,image/jpeg" (change)="selectPhoto($event)" />
        </label>
        @if (photoError()) { <p role="alert">{{ photoError() }}</p> }
        @if (photo()) {
          <img [src]="photo()" alt="Signature preview" style="display:block;max-width:100%;max-height:160px" />
          <button type="button" class="btn btn--ghost" (click)="resetPhoto()">Remove photo</button>
        }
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

  readonly photo = signal('');
  readonly photoError = signal('');
  readonly photoInvalid = output<boolean>();
  private selection = 0;

  resetPhoto(): void {
    this.selection++;
    this.photo.set('');
    this.photoError.set('');
    this.photoInvalid.emit(false);
    this.valueChange.emit('');
  }

  async selectPhoto(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    this.resetPhoto();
    if (!file) return;
    this.photoInvalid.emit(true);
    const selection = this.selection;
    if (file.size < 100 * 1024 || file.size > 512 * 1024) {
      this.photoError.set('Choose a file between 100 and 512 KB.');
      return;
    }
    try {
      const bytes = new Uint8Array(await file.arrayBuffer());
      const png = file.type === 'image/png' && bytes[0] === 137 && bytes[1] === 80;
      const jpeg = file.type === 'image/jpeg' && bytes[0] === 255 && bytes[1] === 216;
      if (!png && !jpeg) throw new Error();
      const bitmap = await createImageBitmap(file);
      const { width, height } = bitmap;
      bitmap.close();
      if (width > 4096 || height > 4096 || width * height > 4_000_000) throw new Error();
      if (selection !== this.selection) return;
      let binary = '';
      for (let i = 0; i < bytes.length; i += 8192) {
        binary += String.fromCharCode(...bytes.subarray(i, i + 8192));
      }
      this.photo.set('data:' + file.type + ';base64,' + btoa(binary));
      this.photoInvalid.emit(false);
      this.emit();
    } catch {
      if (selection === this.selection) this.photoError.set('Choose a valid PNG or JPEG up to 4 megapixels.');
    }
  }

  setMode(mode: SignatureMode): void {
    if (this.mode() === mode) {
      return;
    }
    this.resetPhoto();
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
    if (this.mode() === 'photo') {
      this.valueChange.emit(this.photo());
    } else if (this.mode() === 'typed') {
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
