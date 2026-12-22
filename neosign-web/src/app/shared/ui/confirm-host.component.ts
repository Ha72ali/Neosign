import { ChangeDetectionStrategy, Component, inject } from '@angular/core';

import { ConfirmService } from './confirm.service';

@Component({
  selector: 'ns-confirm-host',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (confirmService.pending(); as p) {
      <div class="confirm-backdrop" (click)="confirmService.answer(false)">
        <div class="confirm-dialog" role="alertdialog" aria-modal="true"
             aria-labelledby="ns-confirm-title" aria-describedby="ns-confirm-message"
             (click)="$event.stopPropagation()" (keydown.escape)="confirmService.answer(false)">
          <h2 id="ns-confirm-title" class="confirm-dialog__title">{{ p.title }}</h2>
          <p id="ns-confirm-message" class="confirm-dialog__message">{{ p.message }}</p>
          <div class="confirm-dialog__actions">
            <button type="button" class="btn btn--ghost" autofocus (click)="confirmService.answer(false)">
              {{ p.cancelLabel ?? 'Cancel' }}
            </button>
            <button type="button" class="btn" [class.btn--danger]="p.danger" [class.btn--primary]="!p.danger"
                    (click)="confirmService.answer(true)">
              {{ p.confirmLabel ?? 'Confirm' }}
            </button>
          </div>
        </div>
      </div>
    }
  `
})
export class ConfirmHostComponent {
  readonly confirmService = inject(ConfirmService);
}
