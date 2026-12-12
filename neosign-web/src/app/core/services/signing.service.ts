import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import {
  ActivityRow,
  Contact,
  CreateRequestBody,
  Draft,
  DocumentRow,
  DocumentVersion,
  DraftField,
  DraftSummary,
  EligibleMember,
  GuestRow,
  NotificationFeed,
  RequestSummary,
  SigningRequestRow,
  TaskRow
} from '../models/signing.model';

/**
 * Typed client for document, preparation and signing endpoints. Every method is tenant-scoped by
 * the workspace identifier, so the UI never builds a cross-tenant URL.
 */
@Injectable({ providedIn: 'root' })
export class SigningService {

  private readonly http = inject(HttpClient);

  private docs(tenant: number): string {
    return `/api/v1/workspaces/${tenant}/documents`;
  }

  private signing(tenant: number): string {
    return `/api/v1/workspaces/${tenant}/signing`;
  }

  // Documents

  listDocuments(tenant: number, query: { search: string; status: 'ACTIVE' | 'ARCHIVED' | 'ALL'; page: number; size: number }): Observable<DocumentRow[]> {
    const params = new HttpParams()
      .set('search', query.search)
      .set('status', query.status)
      .set('page', String(query.page))
      .set('size', String(query.size));
    return this.http.get<DocumentRow[]>(this.docs(tenant), { params });
  }

  uploadDocument(tenant: number, file: File, title: string, description: string, departmentId: number | null): Observable<DocumentRow> {
    const form = new FormData();
    form.append('file', file, file.name);
    form.append('title', title);
    form.append('description', description);
    if (departmentId !== null) {
      form.append('departmentId', String(departmentId));
    }
    return this.http.post<DocumentRow>(this.docs(tenant), form);
  }

  uploadVersion(tenant: number, documentId: number, file: File): Observable<void> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<void>(`${this.docs(tenant)}/${documentId}/versions`, form);
  }

  listVersions(tenant: number, documentId: number): Observable<DocumentVersion[]> {
    return this.http.get<DocumentVersion[]>(`${this.docs(tenant)}/${documentId}/versions`);
  }

  setDocumentStatus(tenant: number, documentId: number, status: 'ACTIVE' | 'ARCHIVED'): Observable<void> {
    return this.http.patch<void>(`${this.docs(tenant)}/${documentId}/status`, null, { params: { status } });
  }

  downloadVersion(tenant: number, documentId: number, version: number): Observable<Blob> {
    return this.http.get(`${this.docs(tenant)}/${documentId}/versions/${version}/download`, { responseType: 'blob' });
  }

  // Preparation draft

  getDraft(tenant: number, documentId: number, version: number): Observable<Draft> {
    return this.http.get<Draft>(`${this.docs(tenant)}/${documentId}/versions/${version}/draft`);
  }

  saveDraft(tenant: number, documentId: number, version: number, draft: Draft): Observable<Draft> {
    return this.http.put<Draft>(`${this.docs(tenant)}/${documentId}/versions/${version}/draft`, draft);
  }

  downloadForPreparation(tenant: number, documentId: number, version: number): Observable<ArrayBuffer> {
    return this.http.get(`${this.docs(tenant)}/${documentId}/versions/${version}/download`, { responseType: 'arraybuffer' });
  }

  // Recipients and drafts

  eligibleRecipients(tenant: number): Observable<EligibleMember[]> {
    return this.http.get<EligibleMember[]>(`${this.signing(tenant)}/eligible-recipients`);
  }

  contacts(tenant: number): Observable<Contact[]> {
    return this.http.get<Contact[]>(`${this.signing(tenant)}/contacts`);
  }

  drafts(tenant: number): Observable<DraftSummary[]> {
    return this.http.get<DraftSummary[]>(`${this.signing(tenant)}/drafts`);
  }

  delivery(tenant: number): Observable<{ emailEnabled: boolean }> {
    return this.http.get<{ emailEnabled: boolean }>(`${this.signing(tenant)}/delivery`);
  }

  // Requests

  createRequest(tenant: number, body: CreateRequestBody): Observable<{ id: number }> {
    return this.http.post<{ id: number }>(this.signing(tenant), body);
  }

  listRequests(tenant: number): Observable<SigningRequestRow[]> {
    return this.http.get<SigningRequestRow[]>(this.signing(tenant));
  }

  summary(tenant: number, requestId: number): Observable<RequestSummary> {
    return this.http.get<RequestSummary>(`${this.signing(tenant)}/${requestId}/summary`);
  }

  sendRequest(tenant: number, requestId: number): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/${requestId}/send`, {});
  }

  cancelRequest(tenant: number, requestId: number): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/${requestId}/cancel`, {});
  }

  tasks(tenant: number): Observable<TaskRow[]> {
    return this.http.get<TaskRow[]>(`${this.signing(tenant)}/tasks`);
  }

  reviewTask(tenant: number, requestId: number): Observable<{ fields: DraftField[]; action: string }> {
    return this.http.get<{ fields: DraftField[]; action: string }>(`${this.signing(tenant)}/${requestId}/review`);
  }

  reviewPdf(tenant: number, requestId: number): Observable<ArrayBuffer> {
    return this.http.get(`${this.signing(tenant)}/${requestId}/pdf`, { responseType: 'arraybuffer' });
  }

  submitSignature(tenant: number, requestId: number, values: Record<string, string>): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/${requestId}/sign`, { consent: true, values });
  }

  actOnTask(tenant: number, requestId: number, action: 'APPROVE' | 'REJECT'): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/${requestId}/act`, { action });
  }

  completedPdf(tenant: number, requestId: number): Observable<Blob> {
    return this.http.get(`${this.signing(tenant)}/${requestId}/completed`, { responseType: 'blob' });
  }

  certificate(tenant: number, requestId: number): Observable<Blob> {
    return this.http.get(`${this.signing(tenant)}/${requestId}/certificate`, { responseType: 'blob' });
  }

  evidence(tenant: number, requestId: number): Observable<unknown> {
    return this.http.get(`${this.signing(tenant)}/${requestId}/evidence`);
  }

  verifyPdf(tenant: number, requestId: number, sha256: string): Observable<{ matches: boolean }> {
    return this.http.post<{ matches: boolean }>(`${this.signing(tenant)}/${requestId}/verify`, { sha256 });
  }

  activity(tenant: number): Observable<ActivityRow[]> {
    return this.http.get<ActivityRow[]>(`${this.signing(tenant)}/activity`);
  }

  notifications(tenant: number): Observable<NotificationFeed> {
    return this.http.get<NotificationFeed>(`${this.signing(tenant)}/notifications`);
  }

  markNotificationRead(tenant: number, notificationId: number): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/notifications/${notificationId}/read`, {});
  }

  markAllNotificationsRead(tenant: number): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/notifications/read-all`, {});
  }

  // Guest invitations (creator only)

  guests(tenant: number, requestId: number): Observable<GuestRow[]> {
    return this.http.get<GuestRow[]>(`${this.signing(tenant)}/${requestId}/guests`);
  }

  issueGuestLink(tenant: number, requestId: number, participantId: number): Observable<{ token?: string }> {
    return this.http.post<{ token?: string }>(`${this.signing(tenant)}/${requestId}/guests/${participantId}/issue`, {});
  }

  resendGuestInvitation(tenant: number, requestId: number, participantId: number): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/${requestId}/guests/${participantId}/resend`, {});
  }

  revokeGuestInvitation(tenant: number, requestId: number, participantId: number): Observable<void> {
    return this.http.post<void>(`${this.signing(tenant)}/${requestId}/guests/${participantId}/revoke`, {});
  }
}
