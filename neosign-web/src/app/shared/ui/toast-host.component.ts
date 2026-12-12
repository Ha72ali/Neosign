import { Component, inject } from '@angular/core';
import { IconComponent } from './icon.component';
import { ToastService } from './toast.service';

@Component({
  selector: 'ns-toast-host',
  standalone: true,
  imports: [IconComponent],
  template: `
    <div class="ns-toasts" role="region" aria-label="Notifications">
      @for (toast of toasts.toasts(); track toast.id) {
        <div class="ns-toast" [class]="'ns-toast ns-toast--' + toast.kind" role="status">
          <ns-icon [name]="toast.kind === 'error' ? 'alert' : 'check'" />
          <span class="ns-toast__text">{{ toast.message }}</span>
          <button type="button" class="ns-toast__close" aria-label="Dismiss notification"
                  (click)="toasts.dismiss(toast.id)">
            <ns-icon name="plus" />
          </button>
        </div>
      }
    </div>
  `,
  styles: [`
    :host { display: contents; }
    .ns-toasts {
      position: fixed; right: 1rem; bottom: 1rem; z-index: 1000;
      display: grid; gap: .5rem; width: min(24rem, calc(100vw - 2rem));
    }
    .ns-toast {
      display: flex; align-items: flex-start; gap: .65rem;
      padding: .8rem .9rem; border-radius: var(--ns-radius);
      background: var(--ns-surface); color: var(--ns-text);
      border: 1px solid var(--ns-border); box-shadow: var(--ns-shadow);
    }
    .ns-toast--success { border-left: 4px solid var(--ns-success); }
    .ns-toast--error { border-left: 4px solid var(--ns-danger); }
    .ns-toast--info { border-left: 4px solid var(--ns-primary); }
    .ns-toast__text { flex: 1; min-width: 0; overflow-wrap: anywhere; font-size: .92rem; }
    .ns-toast__close {
      display: inline-flex; background: transparent; border: 0; padding: .15rem;
      color: var(--ns-muted); cursor: pointer; border-radius: .25rem;
    }
    .ns-toast__close ns-icon { transform: rotate(45deg); }
    .ns-toast__close:focus-visible { outline: 2px solid var(--ns-focus); outline-offset: 2px; }
  `]
})
export class ToastHostComponent {
  readonly toasts = inject(ToastService);
}
