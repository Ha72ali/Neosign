import { Component, input } from '@angular/core';
import { IconComponent } from './icon.component';

@Component({
  selector: 'ns-empty-state',
  standalone: true,
  imports: [IconComponent],
  template: `
    <div class="ns-empty">
      <span class="ns-empty__icon"><ns-icon [name]="icon()" /></span>
      <h3 class="ns-empty__title">{{ title() }}</h3>
      @if (message()) {
        <p class="ns-empty__message">{{ message() }}</p>
      }
      <ng-content />
    </div>
  `,
  styles: [`
    .ns-empty {
      display: grid; justify-items: center; gap: .4rem; text-align: center;
      padding: 2rem 1rem; color: var(--ns-muted);
    }
    .ns-empty__icon {
      display: inline-flex; align-items: center; justify-content: center;
      width: 2.75rem; height: 2.75rem; border-radius: 999px;
      background: var(--ns-primary-soft); color: var(--ns-primary);
    }
    .ns-empty__title { margin: .4rem 0 0; font-size: 1rem; color: var(--ns-text); }
    .ns-empty__message { margin: 0; max-width: 32rem; font-size: .92rem; }
  `]
})
export class EmptyStateComponent {
  readonly icon = input('inbox');
  readonly title = input.required<string>();
  readonly message = input('');
}
