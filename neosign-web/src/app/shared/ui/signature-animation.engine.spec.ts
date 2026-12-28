import { SignatureAnimationEngine } from './signature-animation.engine';

describe('SignatureAnimationEngine', () => {
  it('completes an empty visual timeline without changing any input data', () => {
    const engine = new SignatureAnimationEngine();
    const frames: Array<[number, number]> = [];
    let completed = false;

    engine.play(0, 900, (units, progress) => frames.push([units, progress]), () => completed = true);

    expect(frames).toEqual([[0, 1]]);
    expect(completed).toBe(true);
  });

  it('can cancel a scheduled visual timeline', () => {
    const original = globalThis.requestAnimationFrame;
    const cancelled: number[] = [];
    let callback: FrameRequestCallback | undefined;
    globalThis.requestAnimationFrame = ((next: FrameRequestCallback) => {
      callback = next;
      return 7;
    }) as typeof requestAnimationFrame;
    globalThis.cancelAnimationFrame = ((id: number) => cancelled.push(id)) as typeof cancelAnimationFrame;

    try {
      const engine = new SignatureAnimationEngine();
      let frameCount = 0;
      engine.play(10, 900, () => frameCount++, () => undefined);
      engine.cancel();
      expect(cancelled).toEqual([7]);
      expect(frameCount).toBe(0);
      expect(callback).toBeDefined();
    } finally {
      globalThis.requestAnimationFrame = original;
    }
  });
});
