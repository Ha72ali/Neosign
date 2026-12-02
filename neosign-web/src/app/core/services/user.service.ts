import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';

import {
  UserResponse,
  CreateUserRequest,
  UpdateUserRequest,
  PageResponse,
  MembershipResponse,
  RoleResponse
} from '../models/user.model';

@Injectable({ providedIn: 'root' })
export class UserService {

  private readonly http = inject(HttpClient);
  private readonly api = '/api/v1/platform';

  listUsers(
    search = '',
    status = '',
    page = 0,
    size = 20
  ) {
    let params = new HttpParams()
      .set('search', search)
      .set('page', page)
      .set('size', size);

    if (status) {
      params = params.set('status', status);
    }

    return this.http.get<PageResponse<UserResponse>>(
      `${this.api}/users`, { params }
    );
  }

  getUser(id: number) {
    return this.http.get<UserResponse>(
      `${this.api}/users/${id}`
    );
  }

  createUser(request: CreateUserRequest) {
    return this.http.post<UserResponse>(
      `${this.api}/users`, request
    );
  }

  updateUser(id: number, request: UpdateUserRequest) {
    return this.http.put<UserResponse>(
      `${this.api}/users/${id}`, request
    );
  }

  updateStatus(id: number, status: string) {
    return this.http.patch<UserResponse>(
      `${this.api}/users/${id}/status`, { status }
    );
  }

  listMemberships(tenantId: number) {
    return this.http.get<MembershipResponse[]>(
      `${this.api}/tenants/${tenantId}/memberships`
    );
  }

  listRoles(tenantId: number) {
    return this.http.get<RoleResponse[]>(
      `${this.api}/tenants/${tenantId}/roles`
    );
  }

  createMembership(
    tenantId: number,
    userId: number,
    roleId: number
  ) {
    return this.http.post<MembershipResponse>(
      `${this.api}/tenants/${tenantId}/memberships`,
      { userId, roleId }
    );
  }

  updateMembershipStatus(
    tenantId: number,
    membershipId: number,
    status: string
  ) {
    return this.http.patch<MembershipResponse>(
      `${this.api}/tenants/${tenantId}/memberships/${membershipId}/status`,
      { status }
    );
  }

  assignRole(
    tenantId: number,
    membershipId: number,
    roleId: number
  ) {
    return this.http.put<MembershipResponse>(
      `${this.api}/tenants/${tenantId}/memberships/${membershipId}/roles/${roleId}`,
      {}
    );
  }

  removeRole(
    tenantId: number,
    membershipId: number,
    roleId: number
  ) {
    return this.http.delete<MembershipResponse>(
      `${this.api}/tenants/${tenantId}/memberships/${membershipId}/roles/${roleId}`
    );
  }
}