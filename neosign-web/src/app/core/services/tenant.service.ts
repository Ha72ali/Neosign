
import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import {
  TenantResponse,
  CreateTenantRequest
} from '../models/tenant.model';

@Injectable({
  providedIn: 'root'
})
export class TenantService {

  private readonly http = inject(HttpClient);

  private readonly apiUrl = '/api/v1/tenants';

  getTenants(): Observable<TenantResponse[]> {

    return this.http.get<TenantResponse[]>(
      this.apiUrl
    );

  }

  createTenant(
    request: CreateTenantRequest
  ): Observable<TenantResponse> {

    return this.http.post<TenantResponse>(
      this.apiUrl,
      request
    );

  }

}

