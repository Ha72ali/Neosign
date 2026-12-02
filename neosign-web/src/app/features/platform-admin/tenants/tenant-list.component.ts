
import {
  Component,
  inject,
  signal,
  computed,
  OnInit,
  DestroyRef
} from '@angular/core';

import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { TenantService } from '../../../core/services/tenant.service';
import { TenantResponse } from '../../../core/models/tenant.model';
import { CreateTenantComponent } from './create-tenant.component';

@Component({
  selector: 'app-tenant-list',
  standalone: true,
 imports: [
  CommonModule,
  FormsModule,
  CreateTenantComponent
],
  templateUrl: './tenant-list.component.html',
  styleUrl: './tenant-list.component.scss'
})
export class TenantListComponent implements OnInit {

  private readonly tenantService = inject(TenantService);
  private readonly destroyRef = inject(DestroyRef);

  readonly tenants = signal<TenantResponse[]>([]);
  readonly loading = signal(false);
  readonly showCreateModal = signal(false);
  readonly successMessage = signal('');
  openCreateModal(): void {
  this.successMessage.set('');
  this.showCreateModal.set(true);
}

closeCreateModal(): void {
  this.showCreateModal.set(false);
}

onTenantCreated(tenant: TenantResponse): void {
  this.showCreateModal.set(false);
  this.searchTerm.set('');

  this.successMessage.set(
    `Tenant "${tenant.tenantName}" created successfully.`
  );

  this.loadTenants();
}
  readonly error = signal('');
  readonly searchTerm = signal('');

  readonly filteredTenants = computed(() => {

    const search = this.searchTerm().trim().toLowerCase();

    if (!search) {
      return this.tenants();
    }

    return this.tenants().filter(tenant =>
      tenant.tenantCode.toLowerCase().includes(search) ||
      tenant.tenantName.toLowerCase().includes(search) ||
      tenant.status.toLowerCase().includes(search)
    );

  });

  ngOnInit(): void {
    this.loadTenants();
  }

  loadTenants(): void {

    if (this.loading()) {
      return;
    }

    this.loading.set(true);
    this.error.set('');

    this.tenantService.getTenants().pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false))
    ).subscribe({

      next: (response) => {
        this.tenants.set(response);
      },

      error: (err: HttpErrorResponse) => {

        this.tenants.set([]);

        switch (err.status) {

          case 401:
            this.error.set(
              'Your session has expired. Please sign in again.'
            );
            break;

          case 403:
            this.error.set(
              'You do not have permission to view tenants.'
            );
            break;

          case 0:
            this.error.set(
              'Unable to connect to the backend server.'
            );
            break;

          default:
            this.error.set(
              'Unable to load tenants. Please try again.'
            );

        }

      }

    });

  }

}
