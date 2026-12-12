import { Component, input } from '@angular/core';

/** Placeholder shown while data loads. Respects reduced-motion preferences. */
@Component({
  selector: 'ns-skeleton',
  standalone: true,
  template: `
    <div class="ns-skeleton" aria-hidden="true">
      @for (line of lineIndexes(); track line) {
        <span class="ns-skeleton__line" [style.width]="line === lineIndexes().length - 1 ? '60%' : '100%'"></span>
      }
    </div>
  `,
  styles: [`
    .ns-skeleton { display: grid; gap: .6rem; }
    .ns-skeleton__line {
      display: block; height: .9rem; border-radius: .3rem;
      background: linear-gradient(90deg, var(--ns-skeleton) 25%, var(--ns-skeleton-strong) 37%, var(--ns-skeleton) 63%);
      background-size: 400% 100%;
      animation: ns-shimmer 1.4s ease infinite;
    }
    @keyframes ns-shimmer { 0% { background-position: 100% 50%; } 100% { background-position: 0 50%; } }
    @media (prefers-reduced-motion: reduce) { .ns-skeleton__line { animation: none; } }
  `]
})
export class SkeletonComponent {
  readonly lines = input(3);

  lineIndexes(): number[] {
    return Array.from({ length: this.lines() }, (_, i) => i);
  }
}
