
export interface TenantResponse {
  id: number;
  tenantCode: string;
  tenantName: string;
  status: string;
  createdAt: string;
  updatedAt: string;
}

export interface CreateTenantRequest {
  tenantCode: string;
  tenantName: string;
}

export interface UpdateTenantRequest {
  tenantName: string;
}
