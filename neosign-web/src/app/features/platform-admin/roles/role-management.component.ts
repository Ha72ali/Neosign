import {
  Component,
  OnInit,
  inject,
  signal,
  computed,
  DestroyRef
} from '@angular/core';

import { CommonModule, TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Observable, forkJoin, finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { TenantService } from '../../../core/services/tenant.service';
import { UserService } from '../../../core/services/user.service';
import { ConfirmService } from '../../../shared/ui/confirm.service';

import { TenantResponse } from '../../../core/models/tenant.model';

import {
  UserResponse,
  MembershipResponse,
  RoleResponse
} from '../../../core/models/user.model';

@Component({
  selector: 'app-role-management',
  standalone: true,
  imports: [CommonModule, FormsModule, TitleCasePipe],
  templateUrl: './role-management.component.html',
  styles: [`
    .kpi-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 0.85rem; }
    .kpi { display: grid; gap: 0.3rem; }
    .kpi__value { font-size: 1.6rem; line-height: 1.1; font-variant-numeric: tabular-nums; }
    .add-form { display: grid; gap: 0.85rem; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); }
    .add-form__submit { grid-column: 1 / -1; justify-content: flex-end; }
    .search-row { display: flex; gap: 0.5rem; }
    .search-row .input { flex: 1 1 auto; min-width: 0; }
  `]
})
export class RoleManagementComponent implements OnInit {

  private readonly tenantService = inject(TenantService);
  private readonly userService = inject(UserService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly confirm = inject(ConfirmService);

  readonly tenants = signal<TenantResponse[]>([]);
  readonly users = signal<UserResponse[]>([]);
  readonly roles = signal<RoleResponse[]>([]);
  readonly memberships = signal<MembershipResponse[]>([]);

  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly searching = signal(false);

  readonly error = signal('');
  readonly success = signal('');

  readonly tenantId = signal<number | null>(null);

  selectedUserId: number | null = null;
  selectedRoleId: number | null = null;
  userSearch = '';

  roleSelections: Record<number, number | null> = {};

  private userSearchVersion = 0;

  readonly selectedTenant = computed(() =>
    this.tenants().find(t => t.id === this.tenantId())
  );

  readonly activeMembers = computed(() =>
    this.memberships().filter(m => m.status === 'ACTIVE').length
  );

  readonly availableUsers = computed(() =>
    this.users().filter(user =>
      !this.memberships().some(m => m.userId === user.id)
    )
  );

  ngOnInit(): void {
    this.loadTenants();
  }

  loadTenants(): void {

    this.loading.set(true);
    this.error.set('');

    this.tenantService.getTenants()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: tenants => this.tenants.set(tenants),
        error: err => this.error.set(this.message(err))
      });
  }

  selectTenant(id: number | null): void {

    if (this.saving() || this.loading()) return;

    this.tenantId.set(id);
    this.selectedUserId = null;
    this.selectedRoleId = null;
    this.roleSelections = {};
    this.memberships.set([]);
    this.roles.set([]);
    this.users.set([]);
    this.error.set('');
    this.success.set('');

    if (id !== null) {
      this.refresh();
      this.searchUsers();
    }
  }

  refresh(): void {

    const id = this.tenantId();

    if (id === null || this.loading()) return;

    this.loading.set(true);

    forkJoin({
      memberships: this.userService.listMemberships(id),
      roles: this.userService.listRoles(id)
    })
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: result => {
          this.memberships.set(result.memberships);
          this.roles.set(result.roles);
        },
        error: err => {
          this.error.set(this.message(err));
        }
      });
  }

  searchUsers(): void {

    const version = ++this.userSearchVersion;

    this.searching.set(true);
    this.selectedUserId = null;

    this.userService.listUsers(
      this.userSearch.trim(), 'ACTIVE', 0, 100
    )
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          if (version === this.userSearchVersion) {
            this.searching.set(false);
          }
        })
      )
      .subscribe({
        next: result => {
          if (version === this.userSearchVersion) {
            this.users.set(result.content);
          }
        },
        error: err => {
          if (version === this.userSearchVersion) {
            this.users.set([]);
            this.error.set(this.message(err));
          }
        }
      });
  }

  addMember(): void {

    const tenantId = this.tenantId();

    if (
      tenantId === null ||
      this.selectedUserId === null ||
      this.selectedRoleId === null ||
      this.selectedTenant()?.status !== 'ACTIVE'
    ) return;

    this.execute(
      this.userService.createMembership(
        tenantId,
        this.selectedUserId,
        this.selectedRoleId
      ),
      'Member added successfully.',
      () => {
        this.selectedUserId = null;
        this.selectedRoleId = null;
      }
    );
  }

  availableRoles(member: MembershipResponse): RoleResponse[] {

    return this.roles().filter(role =>
      !member.roles.some(assigned => assigned.id === role.id)
    );
  }

  assignRole(member: MembershipResponse): void {

    const tenantId = this.tenantId();
    const roleId = this.roleSelections[member.id];

    if (
      tenantId === null ||
      roleId == null ||
      member.status === 'REMOVED'
    ) return;

    this.execute(
      this.userService.assignRole(
        tenantId, member.id, roleId
      ),
      'Role assigned successfully.',
      () => this.roleSelections[member.id] = null
    );
  }

  async removeRole(
    member: MembershipResponse,
    role: RoleResponse
  ): Promise<void> {

    const tenantId = this.tenantId();

    if (tenantId === null) return;

    const ok = await this.confirm.ask({
      title: 'Remove role?',
      message: `${role.roleName} will be removed from ${member.fullName} in this organization.`,
      confirmLabel: 'Remove role',
      danger: true
    });
    if (!ok) return;

    this.execute(
      this.userService.removeRole(
        tenantId, member.id, role.id
      ),
      'Role removed successfully.'
    );
  }

  async changeStatus(
    member: MembershipResponse,
    status: string
  ): Promise<void> {

    const tenantId = this.tenantId();

    if (tenantId === null) return;

    const label = status === 'REMOVED' ? 'Remove member' : status === 'SUSPENDED' ? 'Suspend member' : 'Activate member';
    const ok = await this.confirm.ask({
      title: `${label}?`,
      message: `${member.fullName} will be set to ${status.toLowerCase()} in this organization.`,
      confirmLabel: label,
      danger: status === 'REMOVED'
    });
    if (!ok) return;

    this.execute(
      this.userService.updateMembershipStatus(
        tenantId, member.id, status
      ),
      'Membership status updated.'
    );
  }

  private execute(
    request: Observable<MembershipResponse>,
    successMessage: string,
    after?: () => void
  ): void {

    if (this.saving() || this.loading()) return;

    this.saving.set(true);
    this.error.set('');
    this.success.set('');

    request
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.saving.set(false))
      )
      .subscribe({
        next: updated => {

          this.memberships.update(current => {

            if (current.some(m => m.id === updated.id)) {
              return current.map(m =>
                m.id === updated.id ? updated : m
              );
            }

            return [...current, updated];
          });

          after?.();
          this.success.set(successMessage);
        },
        error: err => this.error.set(this.message(err))
      });
  }

  private message(err: any): string {
    return err?.error?.detail
      || err?.error?.message
      || `Request failed (${err?.status || 'network error'}).`;
  }
}