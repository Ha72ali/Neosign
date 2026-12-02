import { HttpClient } from '@angular/common/http';
import { UserService } from '../../core/services/user.service';

import {
  Component,
  inject,
  signal,
  computed,
  OnInit,
  DestroyRef
} from '@angular/core';

import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { AuthService } from '../../core/auth/auth.service';
import { TenantService } from '../../core/services/tenant.service';
import { TenantResponse } from '../../core/models/tenant.model';

@Component({
  selector: 'app-platform-admin',
  standalone: true,
  imports: [RouterLink],

  template: `

    <section class="dashboard">

      <div class="page-heading">

        <div>
          <h1>Dashboard Overview</h1>

          <p>
            Welcome back, {{ currentUser()?.fullName }}.
            Manage your NeoSign platform from here.
          </p>
        </div>

        <button
          type="button"
          class="refresh-button"
          [disabled]="loading()"
          (click)="loadStatistics()">

          {{ loading() ? 'Refreshing...' : 'Refresh Statistics' }}

        </button>

      </div>

      @if (error()) {
        <div class="error-message" role="alert">
          {{ error() }}
        </div>
      }

      <div class="stats-grid" [attr.aria-busy]="loading()">

        <article class="stat-card">

          <span class="stat-label">Total Tenants</span>

          <strong>
            {{ loading() || !loaded() ? '—' : totalTenants() }}
          </strong>

          <small>
            {{ loading() ? 'Loading...' :
               loaded() ? 'Registered organizations' :
               'Data unavailable' }}
          </small>

        </article>

        <article class="stat-card">

          <span class="stat-label">Active Tenants</span>

          <strong>
            {{ loading() || !loaded() ? '—' : activeTenants() }}
          </strong>

          <small>
            {{ loading() ? 'Loading...' :
               loaded() ? 'Active organizations' :
               'Data unavailable' }}
          </small>

        </article>

        <article class="stat-card">

          <span class="stat-label">Total Users</span>
          <strong>
            {{ usersLoading() ? '...' : (totalUsers() ?? '-') }}
          </strong>
          <small>
            {{ usersLoading() ? 'Loading...' :
               usersError() ? 'Data unavailable' :
               'Registered users' }}
          </small>
        </article>

        <article class="stat-card">

          <span class="stat-label">Documents</span>
          <strong>{{documentCount() ?? '-'}}</strong>
          <small>All document records</small>

        </article>

      </div>

      <section class="panel">

        <h2>Platform Management</h2>

        <p>
          Manage organizations, users, access permissions
          and document signing operations.
        </p>

        <div class="module-grid">

          <div class="module-card">

            <h3>Tenant Management</h3>

            <p>Create and manage organizations.</p>

            <a
              class="module-link"
              routerLink="/platform-admin/tenants">

              Manage Tenants &rarr;

            </a>

          </div>

          <div class="module-card">
            <h3>User Management</h3>
            <p>Manage platform and organization users.</p> <a class="module-link" routerLink="/platform-admin/users">Manage Users &rarr;</a>
          </div>

          <div class="module-card">
            <h3>Roles & Permissions</h3>
            <p>Manage role-based access control.</p> <a class="module-link" routerLink="/platform-admin/roles">Manage Roles &rarr;</a>
          </div>

          <div class="module-card">
            <h3>Audit Logs</h3>
            <p>Monitor platform activities.</p>
            <span>Coming soon</span>
          </div>

        </div>

      </section>

    </section>

  `,

  styles: [`

    :host {
      display: block;
    }

    .page-heading {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 16px;
      margin-bottom: 28px;
    }

    h1 {
      margin: 0 0 10px;
      font-size: 28px;
      color: #102a43;
    }

    p {
      color: #64748b;
      font-size: 14px;
      line-height: 1.6;
    }

    .refresh-button {
      padding: 12px 18px;
      background: #102a43;
      color: white;
      border: none;
      border-radius: 7px;
      font-size: 14px;
      font-weight: 600;
      cursor: pointer;
    }

    .refresh-button:hover:not(:disabled) {
      background: #163d65;
    }

    .refresh-button:disabled {
      opacity: 0.6;
      cursor: not-allowed;
    }

    .error-message {
      padding: 14px 18px;
      margin-bottom: 20px;
      background: #fef2f2;
      color: #b91c1c;
      border: 1px solid #fecaca;
      border-radius: 8px;
      font-size: 14px;
    }

    .stats-grid {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: 18px;
      margin-bottom: 28px;
    }

    .stat-card {
      display: flex;
      flex-direction: column;
      gap: 14px;
      padding: 22px;
      background: white;
      border: 1px solid #e2e8f0;
      border-radius: 10px;
      box-shadow: 0 2px 6px #102a4305;
    }

    .stat-label {
      font-size: 14px;
      color: #64748b;
      font-weight: 600;
    }

    .stat-card strong {
      font-size: 32px;
      color: #102a43;
    }

    .stat-card small {
      color: #64748b;
      font-size: 12px;
    }

    .panel {
      background: white;
      padding: 24px;
      border: 1px solid #e2e8f0;
      border-radius: 12px;
    }

    h2 {
      font-size: 20px;
      margin-top: 0;
    }

    .module-grid {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 18px;
      margin-top: 24px;
    }

    .module-card {
      padding: 20px;
      border: 1px solid #e2e8f0;
      border-radius: 8px;
      background: #f8fafc;
    }

    .module-card h3 {
      margin-top: 0;
      font-size: 16px;
    }

    .module-card span {
      display: inline-block;
      margin-top: 8px;
      font-size: 12px;
      color: #64748b;
    }

    .module-link {
      display: inline-block;
      margin-top: 8px;
      font-size: 13px;
      font-weight: 600;
      color: #2563eb;
      text-decoration: none;
    }

    .module-link:hover {
      text-decoration: underline;
    }

    @media (max-width: 1100px) {
      .stats-grid {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }

    @media (max-width: 600px) {
      .stats-grid,
      .module-grid {
        grid-template-columns: 1fr;
      }
    }

  `]
})
export class PlatformAdminComponent implements OnInit {

  private readonly authService = inject(AuthService);
  private readonly tenantService = inject(TenantService);
  private readonly userService = inject(UserService);

  private readonly http = inject(HttpClient);
  readonly documentCount = signal<number|null>(null);
  readonly totalUsers = signal<number | null>(null);
  readonly usersLoading = signal(false);
  readonly usersError = signal(false);
  private readonly destroyRef = inject(DestroyRef);

  readonly currentUser = this.authService.currentUser;

  readonly tenants = signal<TenantResponse[]>([]);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');

  readonly totalTenants = computed(
    () => this.tenants().length
  );

  readonly activeTenants = computed(
    () => this.tenants().filter(
      tenant => tenant.status === 'ACTIVE'
    ).length
  );

  ngOnInit(): void {
    this.loadStatistics();
  }

  loadStatistics(): void {

    if (this.loading()) {
      return;
    }

    this.documentCount.set(null);
    this.http.get<{count:number}>('/api/v1/platform/document-count').pipe(takeUntilDestroyed(this.destroyRef)).subscribe({next:r=>this.documentCount.set(r.count),error:()=>this.documentCount.set(null)});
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

        next: (tenants) => {

          this.tenants.set(tenants);
          this.loaded.set(true);

        },

        error: (err: HttpErrorResponse) => {

          this.tenants.set([]);
          this.loaded.set(false);

          switch (err.status) {

            case 401:
              this.error.set(
                'Your session has expired. Please sign in again.'
              );
              break;

            case 403:
              this.error.set(
                'You do not have permission to view platform statistics.'
              );
              break;

            case 0:
              this.error.set(
                'Unable to connect to the backend server.'
              );
              break;

            default:
              this.error.set(
                'Unable to load dashboard statistics. Please try again.'
              );

          }

        }

      });

  }


  private loadUserStatistics(): void {

    if (this.usersLoading()) return;

    this.usersLoading.set(true);
    this.usersError.set(false);
    this.totalUsers.set(null);

    this.userService.listUsers('', '', 0, 1)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.usersLoading.set(false))
      )
      .subscribe({
        next: result => {
          this.totalUsers.set(result.totalElements);
        },
        error: () => {
          this.totalUsers.set(null);
          this.usersError.set(true);
        }
      });
  }
}