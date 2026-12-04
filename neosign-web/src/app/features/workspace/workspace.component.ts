import { SigningComponent } from './signing.component';
import { DocumentsComponent } from './documents.component';
import { WebhookManagementComponent } from '../integrations/webhook-management.component';
import { EmailDeliveryComponent } from '../integrations/email-delivery.component';
import {
  Component,
  OnInit,
  inject,
  signal,
  computed,
  DestroyRef,
  effect
} from '@angular/core';

import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize, Observable } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { AuthService } from '../../core/auth/auth.service';
import { WorkspaceService } from '../../core/services/workspace.service';

import {
  TenantWorkspace,
  Department,
  DepartmentRequest
} from '../../core/models/workspace.model';

@Component({
  selector: 'app-workspace',
  standalone: true,
  imports: [CommonModule, FormsModule, DocumentsComponent, SigningComponent, WebhookManagementComponent, EmailDeliveryComponent],
  templateUrl: './workspace.component.html',
  styleUrl: './workspace.component.scss'
})
export class WorkspaceComponent implements OnInit {

  readonly auth = inject(AuthService);

  private readonly service = inject(WorkspaceService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly workspaces = signal<TenantWorkspace[]>([]);
  readonly selected = signal<TenantWorkspace | null>(null);
  readonly departments = signal<Department[]>([]);

  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  readonly page = signal<'dashboard' | 'departments' | 'documents' | 'signing' | 'webhooks' | 'email'>('dashboard');

  readonly canReadDepartments = computed(() =>
    this.selected()?.permissions.includes('USER_READ') ?? false
  );

  readonly canManageDepartments = computed(() =>
    this.selected()?.permissions.includes('TENANT_UPDATE') ?? false
  );

  readonly editingId = signal<number | null>(null);
  readonly formVisible = signal(false);

  form: DepartmentRequest = this.emptyForm();

  private requestVersion = 0;

  constructor() {
    effect(() => {
      if (!this.auth.isAuthenticated()) {
        this.selected.set(null);
        this.workspaces.set([]);
        this.departments.set([]);
        void this.router.navigate(['/login'], {
          replaceUrl: true
        });
      }
    });
  }

  ngOnInit(): void {
    this.loadWorkspaces();
  }

  loadWorkspaces(): void {

    if (this.loading() || this.saving()) return;

    this.loading.set(true);
    this.error.set('');
    this.success.set('');
    this.selected.set(null);
    this.workspaces.set([]);
    this.departments.set([]);
    this.formVisible.set(false);
    this.page.set('dashboard');

    this.service.listWorkspaces()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: items => {
          this.workspaces.set(items);

          if (items.length === 1) {
            this.selected.set(items[0]);
          }
        },
        error: err => this.error.set(this.message(err))
      });
  }

  selectWorkspace(tenantId: number | null): void {

    if (this.loading() || this.saving()) return;

    this.selected.set(null);
    this.departments.set([]);
    this.page.set('dashboard');
    this.formVisible.set(false);
    this.error.set('');
    this.success.set('');

    const version = ++this.requestVersion;

    if (tenantId === null) return;

    this.loading.set(true);

    this.service.getWorkspace(tenantId)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: workspace => {
          if (version === this.requestVersion) {
            this.selected.set(workspace);
          }
        },
        error: err => this.error.set(this.message(err))
      });
  }

  openDepartments(): void {

    const tenantId = this.selected()?.tenantId;

    if (!tenantId || !this.canReadDepartments()
        || this.loading() || this.saving()) return;

    this.page.set('departments');
    this.formVisible.set(false);
    this.departments.set([]);
    this.error.set('');
    this.success.set('');
    this.loading.set(true);

    this.service.listDepartments(tenantId)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: items => this.departments.set(items),
        error: err => this.error.set(this.message(err))
      });
  }

  openCreate(): void {

    if (!this.canManageDepartments() || this.saving()) return;

    this.editingId.set(null);
    this.form = this.emptyForm();
    this.formVisible.set(true);
  }

  openEdit(department: Department): void {

    if (!this.canManageDepartments() || this.saving()) return;

    this.editingId.set(department.id);

    this.form = {
      departmentCode: department.departmentCode,
      departmentName: department.departmentName,
      description: department.description ?? '',
      status: department.status
    };

    this.formVisible.set(true);
  }

  saveDepartment(): void {

    const tenantId = this.selected()?.tenantId;

    if (!tenantId || !this.canManageDepartments()
        || this.saving() || this.loading()) return;

    const request: DepartmentRequest = {
      ...this.form,
      departmentCode: this.form.departmentCode.trim(),
      departmentName: this.form.departmentName.trim()
    };

    if (!/^[A-Za-z0-9_-]+$/.test(request.departmentCode)
        || !request.departmentName) {

      this.error.set('Enter a valid department code and name.');
      return;
    }

    const id = this.editingId();

    const operation: Observable<Department> = id === null
      ? this.service.createDepartment(tenantId, request)
      : this.service.updateDepartment(tenantId, id, request);

    this.saving.set(true);
    this.error.set('');
    this.success.set('');

    operation.pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false))
    ).subscribe({
      next: updated => {

        this.departments.update(items =>
          [
            ...items.filter(item => item.id !== updated.id),
            updated
          ].sort((a, b) =>
            a.departmentName.localeCompare(b.departmentName)
          )
        );

        this.formVisible.set(false);
        this.success.set('Department saved successfully.');
      },
      error: err => this.error.set(this.message(err))
    });
  }

  openDocuments(): void {
    if (this.loading() || this.saving() || !this.selected()?.permissions.includes('DOCUMENT_READ')) return;
    this.page.set('documents');
    this.error.set('');
    this.success.set('');
    this.formVisible.set(false);
  }

  openDashboard(): void {
    if (this.saving() || this.loading()) return;
    this.page.set('dashboard');
    this.formVisible.set(false);
  }

  openPlatformAdmin(): void {
    if (this.auth.isPlatformAdmin()) {
      void this.router.navigate(['/platform-admin']);
    }
  }

  logout(): void {
    this.auth.logout();
    void this.router.navigate(['/login'], {
      replaceUrl: true
    });
  }

  private emptyForm(): DepartmentRequest {
    return {
      departmentCode: '',
      departmentName: '',
      description: '',
      status: 'ACTIVE'
    };
  }

  private message(err: any): string {
    return err?.error?.detail
      || err?.error?.message
      || (err?.status === 403
        ? 'Workspace access denied.'
        : `Request failed (${err?.status || 'network error'}).`);
  }
}
