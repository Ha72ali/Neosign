import { Component, DestroyRef, OnInit, inject, input, output, signal } from '@angular/core';
import { CommonModule, DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { WorkspaceService } from '../../core/services/workspace.service';
import { DashboardSummary } from '../../core/models/dashboard.model';
import { TenantWorkspace } from '../../core/models/workspace.model';
import { IconComponent } from '../../shared/ui/icon.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { EmptyStateComponent } from '../../shared/ui/empty-state.component';

/**
 * Dashboard driven entirely by the GET /dashboard endpoint. No figures are hardcoded.
 */
@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [CommonModule, DatePipe, IconComponent, SkeletonComponent, EmptyStateComponent],
  templateUrl: './dashboard.component.html',
  styleUrl: './dashboard.component.scss'
})
export class DashboardComponent implements OnInit {

  readonly workspace = input.required<TenantWorkspace>();
  readonly openDocuments = output<void>();
  readonly openSigning = output<void>();

  private readonly service = inject(WorkspaceService);
  private readonly destroyRef = inject(DestroyRef);

  readonly loading = signal(true);
  readonly error = signal('');
  readonly data = signal<DashboardSummary | null>(null);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.service.getDashboard(this.workspace().tenantId)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: summary => this.data.set(summary),
        error: () => this.error.set('The dashboard could not be loaded. Try again.')
      });
  }

  percent(done: number, total: number): number {
    return total > 0 ? Math.round((done / total) * 100) : 0;
  }

  label(status: string): string {
    const labels: Record<string, string> = {
      SENT: 'Awaiting signatures',
      COMPLETED: 'Completed',
      REJECTED: 'Declined',
      CANCELLED: 'Cancelled',
      DRAFT: 'Draft',
      ACTIVE: 'Active',
      ARCHIVED: 'Archived'
    };
    return labels[status] ?? status;
  }

  eventLabel(type: string): string {
    return type.toLowerCase().replace(/_/g, ' ').replace(/^\w/, c => c.toUpperCase());
  }
}
