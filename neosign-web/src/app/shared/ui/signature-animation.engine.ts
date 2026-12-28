export type SignatureAnimationFrame = (completedUnits: number, progress: number) => void;

/** Visual-only timeline. It never mutates the captured signature value. */
export class SignatureAnimationEngine {
  private frameId: number | null = null;

  play(totalUnits: number, durationMs: number, frame: SignatureAnimationFrame, done: () => void): void {
    this.cancel();
    if (totalUnits <= 0 || durationMs <= 0 || typeof requestAnimationFrame === 'undefined') {
      frame(totalUnits, 1);
      done();
      return;
    }
    const started = performance.now();
    const tick = (now: number): void => {
      const raw = Math.min(1, (now - started) / durationMs);
      const progress = 1 - Math.pow(1 - raw, 3);
      frame(Math.max(0, Math.ceil(totalUnits * progress)), progress);
      if (raw >= 1) {
        this.frameId = null;
        done();
      } else {
        this.frameId = requestAnimationFrame(tick);
      }
    };
    this.frameId = requestAnimationFrame(tick);
  }

  cancel(): void {
    if (this.frameId !== null && typeof cancelAnimationFrame !== 'undefined') {
      cancelAnimationFrame(this.frameId);
    }
    this.frameId = null;
  }
}
