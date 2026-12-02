import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';

import {
  TenantWorkspace,
  Department,
  DepartmentRequest
} from '../models/workspace.model';

@Injectable({ providedIn: 'root' })
export class WorkspaceService {

  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/workspaces';

  listWorkspaces() {
    return this.http.get<TenantWorkspace[]>(this.baseUrl);
  }

  getWorkspace(tenantId: number) {
    return this.http.get<TenantWorkspace>(
      `${this.baseUrl}/${tenantId}`
    );
  }

  listDepartments(tenantId: number) {
    return this.http.get<Department[]>(
      `${this.baseUrl}/${tenantId}/departments`
    );
  }

  createDepartment(
    tenantId: number,
    request: DepartmentRequest
  ) {
    return this.http.post<Department>(
      `${this.baseUrl}/${tenantId}/departments`,
      request
    );
  }

  updateDepartment(
    tenantId: number,
    departmentId: number,
    request: DepartmentRequest
  ) {
    return this.http.put<Department>(
      `${this.baseUrl}/${tenantId}/departments/${departmentId}`,
      request
    );
  }
}
