export interface TenantWorkspace {
  tenantId: number;
  tenantCode: string;
  tenantName: string;
  membershipId: number;
  permissions: string[];
}

export interface Department {
  id: number;
  tenantId: number;
  departmentCode: string;
  departmentName: string;
  description: string | null;
  status: 'ACTIVE' | 'INACTIVE';
}

export interface DepartmentRequest {
  departmentCode: string;
  departmentName: string;
  description: string;
  status: 'ACTIVE' | 'INACTIVE';
}
