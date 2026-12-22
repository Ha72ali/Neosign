import { Component, OnInit, inject } from '@angular/core';
import { CommonModule, TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { UserService } from '../../../core/services/user.service';
import { ConfirmService } from '../../../shared/ui/confirm.service';
import { UserResponse } from '../../../core/models/user.model';

@Component({
  selector: 'app-user-list',
  standalone: true,
  imports: [CommonModule, FormsModule, TitleCasePipe],
  templateUrl: './user-list.component.html',
  styles: [`
    .overlay { position: fixed; inset: 0; z-index: 50; display: grid; place-items: center; padding: 1rem; background: rgb(15 23 42 / 0.45); }
    .modal { width: min(480px, 100%); max-height: 90vh; overflow: auto; display: grid; gap: 1rem; padding: 1.25rem; border-radius: var(--ns-radius); background: var(--ns-surface); border: 1px solid var(--ns-border); box-shadow: var(--ns-shadow, 0 12px 32px rgb(0 0 0 / 0.2)); }
    .modal form { display: grid; gap: 0.85rem; }
    .modal__actions { display: flex; justify-content: flex-end; gap: 0.5rem; }
    .modal h2 { margin: 0; font-size: 1.1rem; }
  `]
})
export class UserListComponent implements OnInit {

  private readonly service = inject(UserService);
  private readonly confirm = inject(ConfirmService);

  users: UserResponse[] = [];
  search = '';
  status = '';
  page = 0;
  size = 20;
  total = 0;
  totalPages = 0;

  loading = false;
  saving = false;
  error = '';
  success = '';

  modalOpen = false;
  editingId: number | null = null;

  form = {
    fullName: '',
    email: '',
    password: ''
  };

  ngOnInit(): void {
    this.loadUsers();
  }

  loadUsers(): void {
    this.loading = true;
    this.error = '';

    this.service.listUsers(
      this.search, this.status, this.page, this.size
    ).subscribe({
      next: result => {
        this.users = result.content;
        this.total = result.totalElements;
        this.totalPages = result.totalPages;
        this.loading = false;
      },
      error: err => {
        this.error = this.getError(err);
        this.loading = false;
      }
    });
  }

  applyFilters(): void {
    this.page = 0;
    this.loadUsers();
  }

  changePage(page: number): void {
    if (page < 0 || page >= this.totalPages) return;
    this.page = page;
    this.loadUsers();
  }

  openCreate(): void {
    this.editingId = null;
    this.form = { fullName: '', email: '', password: '' };
    this.error = '';
    this.success = '';
    this.modalOpen = true;
  }

  openEdit(user: UserResponse): void {
    this.editingId = user.id;
    this.form = {
      fullName: user.fullName,
      email: user.email,
      password: ''
    };
    this.error = '';
    this.success = '';
    this.modalOpen = true;
  }

  closeModal(): void {
    if (this.saving) return;
    this.form.password = '';
    this.modalOpen = false;
  }

  save(): void {
    if (this.saving) return;

    this.error = '';
    this.success = '';

    if (!this.form.fullName.trim()) {
      this.error = 'Full name is required.';
      return;
    }

    if (this.editingId === null) {
      if (!this.form.email.trim()) {
        this.error = 'Email is required.';
        return;
      }

      if (this.form.password.length < 12) {
        this.error = 'Password must contain at least 12 characters.';
        return;
      }

      if (new TextEncoder().encode(this.form.password).length > 72) {
        this.error = 'Password exceeds the 72-byte limit.';
        return;
      }
    }

    this.saving = true;

    const request = this.editingId === null
      ? this.service.createUser({
          fullName: this.form.fullName.trim(),
          email: this.form.email.trim(),
          password: this.form.password
        })
      : this.service.updateUser(this.editingId, {
          fullName: this.form.fullName.trim()
        });

    request.subscribe({
      next: () => {
        this.saving = false;
        this.closeModal();
        this.success = 'User saved successfully.';
        this.loadUsers();
      },
      error: err => {
        this.saving = false;
        this.error = this.getError(err);
      }
    });
  }

  async changeStatus(user: UserResponse, status: string): Promise<void> {
    if (this.saving) return;

    const destructive = status !== 'ACTIVE';
    const ok = await this.confirm.ask({
      title: status === 'ACTIVE' ? 'Activate account?' : `${status === 'DISABLED' ? 'Disable' : 'Suspend'} account?`,
      message: `${user.fullName} (${user.email}) will be set to ${status.toLowerCase()}. ${destructive ? 'They will not be able to sign in until the account is activated again.' : 'They will be able to sign in again.'}`,
      confirmLabel: status === 'ACTIVE' ? 'Activate' : (status === 'DISABLED' ? 'Disable' : 'Suspend'),
      danger: destructive
    });
    if (!ok) return;

    this.saving = true;
    this.error = '';
    this.success = '';

    this.service.updateStatus(user.id, status).subscribe({
      next: () => {
        this.saving = false;
        this.success = 'Account status updated.';
        this.loadUsers();
      },
      error: err => {
        this.saving = false;
        this.error = this.getError(err);
      }
    });
  }

  private getError(err: any): string {
    return err?.error?.detail
      || err?.error?.message
      || `Request failed (${err?.status || 'network error'}).`;
  }
}