export interface UserResponse {
  id: number;
  email: string;
  fullName: string;
  status: string;
  createdAt: string;
  lastLoginAt: string | null;
}

export interface CreateUserRequest {
  email: string;
  fullName: string;
  password: string;
}

export interface UpdateUserRequest {
  fullName: string;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface RoleResponse {
  id: number;
  roleCode: string;
  roleName: string;
}

export interface MembershipResponse {
  id: number;
  tenantId: number;
  tenantName: string;
  userId: number;
  fullName: string;
  email: string;
  status: string;
  roles: RoleResponse[];
}