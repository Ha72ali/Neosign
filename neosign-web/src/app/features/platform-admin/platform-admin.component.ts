import {
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal
} from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { AuthService } from '../../core/auth/auth.service';
import { TenantService } from '../../core/services/tenant.service';
import { UserService } from '../../core/services/user.service';
import { TenantResponse } from '../../core/models/tenant.model';

@Component({
  selector: 'app-platform-admin',
  standalone: true,
  imports: [RouterLink],
  template: `
    <section class="page" aria-labelledby="platform-title">
      <header class="page-header">
        <div>
          <h1 id="platform-title">Platform overview</h1>
          <p>Welcome back, {{ currentUser()?.fullName }}. These figures are read live from the platform database.</p>
        </div>
        <div class="page-actions">
          <button type="button" class="btn btn--ghost" [disabled]="loading()" (click)="loadStatistics()">
            {{ loading() ? 'Refreshing…' : 'Refresh' }}
          </button>
        </div>
      </header>

      @if (error()) {
        <p class="notice notice--warning" role="alert">{{ error() }}</p>
      }

      <div class="kpi-grid" [attr.aria-busy]="loading()">
        <article class="card kpi">
          <span class="cell-sub">Tenants</span>
          <strong class="kpi__value">{{ loading() || !loaded() ? '—' : totalTenants() }}</strong>
          <span class="cell-sub">{{ loaded() ? 'Registered organizations' : 'Data unavailable' }}</span>
        </article>

        <article class="card kpi">
          <span class="cell-sub">Active tenants</span>
          <strong class="kpi__value">{{ loading() || !loaded() ? '—' : activeTenants() }}</strong>
          <span class="cell-sub">{{ loaded() ? 'Currently active' : 'Data unavailable' }}</span>
        </article>

        <article class="card kpi">
          <span class="cell-sub">Users</span>
          <strong class="kpi__value">{{ usersLoading() ? '…' : (totalUsers() ?? '—') }}</strong>
          <span class="cell-sub">{{ usersError() ? 'Data unavailable' : 'Registered accounts' }}</span>
        </article>

        <article class="card kpi">
          <span class="cell-sub">Documents</span>
          <strong class="kpi__value">{{ documentCount() ?? '—' }}</strong>
          <span class="cell-sub">Document records across tenants</span>
        </article>
      </div>

      <section class="card" aria-labelledby="modules-title">
        <h2 id="modules-title" class="card__title">Administration</h2>
        <div class="module-grid">
          <a class="card module" routerLink="/platform-admin/tenants">
            <strong>Tenants</strong>
            <span class="cell-sub">Create and manage organizations, their status and their administrators.</span>
          </a>
          <a class="card module" routerLink="/platform-admin/users">
            <strong>Users</strong>
            <span class="cell-sub">Find platform and organization users and manage their access.</span>
          </a>
          <a class="card module" routerLink="/platform-admin/roles">
            <strong>Roles and permissions</strong>
            <span class="cell-sub">Review role-based access control and the permissions each role grants.</span>
          </a>
        </div>
      </section>
    </section>
  `,
  styles: [`
    .kpi-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 0.85rem; }
    .kpi { display: grid; gap: 0.3rem; }
    .kpi__value { font-size: 1.75rem; line-height: 1.1; font-variant-numeric: tabular-nums; color: var(--ns-text); }
    .module-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 0.85rem; }
    .module { display: grid; gap: 0.4rem; text-decoration: none; color: var(--ns-text); transition: border-color 0.15s; }
    .module:hover { border-color: var(--ns-primary); }
    .module:focus-visible { outline: 3px solid var(--ns-focus, var(--ns-primary)); outline-offset: 2px; }
  `]
})
export class PlatformAdminComponent implements OnInit {

  private readonly authService = inject(AuthService);
  private readonly tenantService = inject(TenantService);
  private readonly userService = inject(UserService);
  private readonly http = inject(HttpClient);
  private readonly destroyRef = inject(DestroyRef);

  readonly currentUser = this.authService.currentUser;

  readonly documentCount = signal<number | null>(null);
  readonly totalUsers = signal<number | null>(null);
  readonly usersLoading = signal(false);
  readonly usersError = signal(false);

  readonly tenants = signal<TenantResponse[]>([]);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');

  readonly totalTenants = computed(() => this.tenants().length);
  readonly activeTenants = computed(() => this.tenants().filter(t => t.status === 'ACTIVE').length);

  ngOnInit(): void {
    this.loadStatistics();
  }

  loadStatistics(): void {
    if (this.loading()) {
      return;
    }

    this.documentCount.set(null);
    this.http.get<{ count: number }>('/api/v1/platform/document-count')
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: r => this.documentCount.set(r.count), error: () => this.documentCount.set(null) });

    this.loadUserStatistics();
    this.loading.set(true);
    this.loaded.set(false);
    this.error.set('');

    this.tenantService.getTenants()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: tenants => {
          this.tenants.set(tenants);
          this.loaded.set(true);
        },
        error: (err: HttpErrorResponse) => {
          this.tenants.set([]);
          this.loaded.set(false);
          this.error.set(this.messageFor(err.status));
        }
      });
  }

  private messageFor(status: number): string {
    switch (status) {
      case 401: return 'Your session has expired. Please sign in again.';
      case 403: return 'You do not have permission to view platform statistics.';
      case 0: return 'Unable to connect to the backend server.';
      default: return 'Unable to load dashboard statistics. Please try again.';
    }
  }

  private loadUserStatistics(): void {
    if (this.usersLoading()) {
      return;
    }

    this.usersLoading.set(true);
    this.usersError.set(false);
    this.totalUsers.set(null);

    this.userService.listUsers('', '', 0, 1)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.usersLoading.set(false))
      )
      .subscribe({
        next: result => this.totalUsers.set(result.totalElements),
        error: () => {
          this.totalUsers.set(null);
          this.usersError.set(true);
        }
      });
  }
}
