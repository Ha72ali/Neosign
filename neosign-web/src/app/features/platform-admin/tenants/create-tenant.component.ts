
import {
  Component,
  inject,
  signal,
  output,
  DestroyRef
} from '@angular/core';

import {
  ReactiveFormsModule,
  FormBuilder,
  Validators
} from '@angular/forms';

import { HttpErrorResponse } from '@angular/common/http';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { TenantService } from '../../../core/services/tenant.service';

import {
  TenantResponse
} from '../../../core/models/tenant.model';

@Component({
  selector: 'app-create-tenant',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './create-tenant.component.html',
  styles: [`
    .create-card { display: grid; gap: 1rem; }
    .create-card__header p { margin: 0.25rem 0 0; }
    .create-form { display: grid; gap: 1rem; }
    .create-form__actions { margin-top: 0.25rem; }
  `]
})
export class CreateTenantComponent {

  private readonly fb = inject(FormBuilder);
  private readonly tenantService = inject(TenantService);
  private readonly destroyRef = inject(DestroyRef);

  readonly created = output<TenantResponse>();
  readonly cancelled = output<void>();

  readonly submitting = signal(false);
  readonly error = signal('');

  readonly form = this.fb.nonNullable.group({

    tenantCode: [
      '',
      [
        Validators.required,
        Validators.maxLength(50),
        Validators.pattern(/^[A-Z0-9_]+$/)
      ]
    ],

    tenantName: [
      '',
      [
        Validators.required,
        Validators.maxLength(150),
        Validators.pattern(/\S/)
      ]
    ]

  });

  submit(): void {

    if (this.submitting()) {
      return;
    }

    this.form.markAllAsTouched();

    if (this.form.invalid) {
      return;
    }

    this.error.set('');
    this.submitting.set(true);

    const values = this.form.getRawValue();

    const request = {
      tenantCode: values.tenantCode.trim(),
      tenantName: values.tenantName.trim()
    };

    this.tenantService.createTenant(request).pipe(

      takeUntilDestroyed(this.destroyRef),

      finalize(() => this.submitting.set(false))

    ).subscribe({

      next: (tenant) => {
        this.created.emit(tenant);
      },

      error: (err: HttpErrorResponse) => {

        switch (err.status) {

          case 400:
            this.error.set(
              'Invalid tenant details. Please check your input.'
            );
            break;

          case 401:
            this.error.set(
              'Your session has expired. Please sign in again.'
            );
            break;

          case 403:
            this.error.set(
              'You do not have permission to create tenants.'
            );
            break;

          case 409:
            this.error.set(
              'A conflicting tenant record already exists.'
            );
            break;

          case 0:
            this.error.set(
              'Unable to reach the backend. Refresh the tenant list before retrying.'
            );
            break;

          default:
            this.error.set(
              'Unable to confirm tenant creation. Refresh the tenant list before retrying.'
            );

        }

      }

    });

  }

  cancel(): void {

    if (!this.submitting()) {
      this.cancelled.emit();
    }

  }

}
