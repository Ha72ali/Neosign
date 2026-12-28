import {
  ChangeDetectionStrategy,
  DestroyRef,
  Component,
  ElementRef,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild
} from '@angular/core';
import { SignatureAnimationEngine } from './signature-animation.engine';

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
  styleUrl: './signature-pad.component.scss',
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
            <span class="sig__typed" [class.sig__typed--writing]="animationState() === 'running'"
                  [style.clip-path]="'inset(0 ' + (100 - revealProgress() * 100) + '% 0 0)'">{{ typedText().trim() }}</span>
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
          <img [src]="photo()" alt="Signature preview" class="sig__photo"
               [class.sig__photo--revealing]="animationState() === 'running'" />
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
      <div class="sig__animation-tools">
        <label>Preview animation
          <select [value]="animationPreference()" (change)="setAnimationPreference($any($event.target).value)">
            <option value="smooth">Smooth</option>
            <option value="fast">Fast</option>
            <option value="off">Off</option>
          </select>
        </label>
        @if (hasValue()) {
          <button type="button" class="btn btn--ghost btn--small" (click)="replay()">Replay</button>
        }
        @if (animationState() === 'complete') {
          <span class="sig__verified" role="status">✓ Signature preview ready</span>
        }
      </div>
    </div>
  `
})
export class SignaturePadComponent {
  readonly label = input('Signature');
  readonly valueChange = output<string>();
  readonly animationComplete = output<void>();

  readonly maxPoints = MAX_DRAWN_POINTS;
  readonly mode = signal<SignatureMode>('typed');
  readonly typedText = signal('');
  readonly strokes = signal<Array<Array<[number, number]>>>([]);
  readonly pointCount = computed(() => this.strokes().reduce((n, s) => n + s.length, 0));

  private readonly canvas = viewChild<ElementRef<HTMLCanvasElement>>('pad');
  private drawing = false;
  readonly animationPreference = signal<'smooth' | 'fast' | 'off'>(this.defaultAnimationPreference());
  readonly animationState = signal<'idle' | 'running' | 'complete'>('idle');
  readonly revealProgress = signal(1);
  readonly hasValue = computed(() => this.mode() === 'drawn'
    ? this.strokes().some(stroke => stroke.length >= 2)
    : this.mode() === 'photo' ? !!this.photo() : !!this.typedText().trim());
  private readonly animation = new SignatureAnimationEngine();
  private readonly destroyRef = inject(DestroyRef);
  private typedTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.cancelAnimation();
    });
  }

  readonly photo = signal('');
  readonly photoError = signal('');
  readonly photoInvalid = output<boolean>();
  private selection = 0;

  resetPhoto(): void {
    this.cancelAnimation();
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
      this.playPreview(this.photo().length);
    } catch {
      if (selection === this.selection) this.photoError.set('Choose a valid PNG or JPEG up to 4 megapixels.');
    }
  }

  setMode(mode: SignatureMode): void {
    if (this.mode() === mode) {
      return;
    }
    this.resetPhoto();
    this.cancelAnimation();
    this.mode.set(mode);
    this.emit();
  }

  onType(event: Event): void {
    const value = (event.target as HTMLInputElement).value.slice(0, TYPED_MAX);
    this.typedText.set(value);
    this.emit();
    if (this.typedTimer) clearTimeout(this.typedTimer);
    this.typedTimer = setTimeout(() => this.playPreview(this.typedText().trim().length), 180);
  }

  start(event: PointerEvent): void {
    if (!event.isPrimary || event.button !== 0 || this.pointCount() >= this.maxPoints) {
      return;
    }
    const canvas = this.canvas()?.nativeElement;
    this.cancelAnimation();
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
    this.playPreview(this.totalSegments());
  }

  undo(): void {
    this.cancelAnimation();
    this.strokes.update(s => s.slice(0, -1));
    this.redraw();
    this.emit();
  }

  clear(): void {
    this.cancelAnimation();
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
    this.drawFrame(this.strokes().map(stroke => stroke.length));
  }

  private drawFrame(visibleCounts: number[]): void {
    const canvas = this.canvas()?.nativeElement;
    const ctx = canvas?.getContext('2d');
    if (!canvas || !ctx) {
      return;
    }
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.lineWidth = 4;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    const animated = this.animationState() === 'running';
    ctx.strokeStyle = animated ? '#2563eb' : '#111827';
    ctx.shadowColor = animated ? 'rgba(37, 99, 235, .3)' : 'transparent';
    ctx.shadowBlur = animated ? 8 : 0;
    this.strokes().forEach((stroke, index) => {
      const count = Math.min(stroke.length, visibleCounts[index] ?? stroke.length);
      if (stroke.length < 2) {
        return;
      }
      ctx.beginPath();
      ctx.moveTo(stroke[0][0] * canvas.width, stroke[0][1] * canvas.height);
      for (let i = 1; i < count; i++) {
        ctx.lineTo(stroke[i][0] * canvas.width, stroke[i][1] * canvas.height);
      }
      ctx.stroke();
    });
    ctx.shadowBlur = 0;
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

  setAnimationPreference(value: string): void {
    if (value === 'smooth' || value === 'fast' || value === 'off') {
      this.animationPreference.set(value);
      if (value === 'off') this.finishAnimation();
    }
  }

  replay(): void {
    if (!this.hasValue()) return;
    const units = this.mode() === 'drawn' ? this.totalSegments()
      : this.mode() === 'typed' ? this.typedText().trim().length : this.photo().length;
    this.playPreview(units);
  }

  private playPreview(units: number): void {
    this.cancelAnimation();
    if (!this.hasValue()) return;
    if (this.animationPreference() === 'off') {
      this.finishAnimation();
      return;
    }
    this.animationState.set('running');
    this.revealProgress.set(0);
    const duration = this.animationPreference() === 'fast' ? 360 : 900;
    this.animation.play(Math.max(1, units), duration, (completed, progress) => {
      this.revealProgress.set(progress);
      if (this.mode() === 'drawn') {
        const visible: number[] = [];
        let left = completed;
        for (const stroke of this.strokes()) {
          visible.push(Math.min(stroke.length, Math.max(0, left + (stroke.length ? 1 : 0))));
          left -= Math.max(0, stroke.length - 1);
        }
        this.drawFrame(visible);
      }
    }, () => this.finishAnimation());
  }

  private finishAnimation(): void {
    this.animation.cancel();
    this.animationState.set('complete');
    this.revealProgress.set(1);
    this.redraw();
    this.animationComplete.emit();
  }

  private cancelAnimation(): void {
    this.animation.cancel();
    if (this.typedTimer) clearTimeout(this.typedTimer);
    this.animationState.set('idle');
    this.revealProgress.set(1);
  }

  private totalSegments(): number {
    return this.strokes().reduce((total, stroke) => total + Math.max(0, stroke.length - 1), 0);
  }

  private defaultAnimationPreference(): 'smooth' | 'fast' | 'off' {
    return typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ? 'off' : 'smooth';
  }
}

function clamp01(value: number): number {
  return Math.max(0, Math.min(1, Number.isFinite(value) ? value : 0));
}

function round3(value: number): number {
  return Math.round(value * 1000) / 1000;
}
