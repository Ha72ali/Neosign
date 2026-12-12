export type SigningStatus = 'DRAFT' | 'SENT' | 'COMPLETED' | 'REJECTED' | 'CANCELLED';
export type SigningAction = 'SIGN' | 'APPROVE';
export type FieldType = 'SIGNATURE' | 'INITIALS' | 'NAME' | 'DATE' | 'TEXT' | 'CHECKBOX' | 'COMPANY' | 'JOB_TITLE';

export const FIELD_TYPES: readonly FieldType[] = [
  'SIGNATURE', 'INITIALS', 'NAME', 'DATE', 'TEXT', 'CHECKBOX', 'COMPANY', 'JOB_TITLE'
];

export interface DocumentRow {
  id: number;
  tenant_id: number;
  department_id: number | null;
  owner_id: number;
  title: string;
  description: string;
  status: 'ACTIVE' | 'ARCHIVED';
  current_version: number;
  filename: string;
  size_bytes: number;
  sha256: string;
}

export interface DocumentVersion {
  version_number: number;
  filename: string;
  size_bytes: number;
  sha256: string;
}

export interface SigningRequestRow {
  id: number;
  title: string;
  status: SigningStatus;
  document_id: number;
  version_number: number;
  created_by: number;
}

export interface Participant {
  id: number;
  name: string;
  email: string;
  kind: 'INTERNAL' | 'EXTERNAL';
  action: SigningAction;
  order: number;
  status: string;
  actedAt: string;
}

export interface RequestSummary {
  id: number;
  title: string;
  status: SigningStatus;
  documentId: number;
  documentTitle: string;
  versionNumber: number;
  createdAt: string;
  isCreator: boolean;
  participants: Participant[];
}

export interface Contact {
  email: string;
  name: string;
  kind: 'MEMBER' | 'EXTERNAL';
}

export interface EligibleMember {
  id: number;
  email: string;
  full_name: string;
}

export interface TaskRow {
  id: number;
  title: string;
  action_type: SigningAction;
  status: string;
  routing_order: number;
}

export interface NotificationItem {
  id: number;
  event_type: string;
  created_at: string;
  read_at: string | null;
  title: string;
}

export interface NotificationFeed {
  unread: number;
  items: NotificationItem[];
}

export interface ActivityRow {
  request_id: number;
  title: string;
  event_type: string;
  event_time: string;
  actor_id: number | null;
  guest_participant_id: number | null;
}

export interface DraftRecipient {
  id: string;
  name: string;
  email: string;
}

export interface DraftField {
  id: string;
  recipientId: string;
  type: FieldType;
  page: number;
  x: number;
  y: number;
  width: number;
  height: number;
  required: boolean;
}

export interface Draft {
  revision: number;
  recipients: DraftRecipient[];
  fields: DraftField[];
}

export interface RouteInput {
  recipientId: string;
  action: SigningAction;
  order: number;
  external: boolean;
}

export interface CreateRequestBody {
  documentId: number;
  version: number;
  revision: number;
  title: string;
  routes: RouteInput[];
}

export interface GuestRow {
  id: number;
  guest_email: string;
  status: string;
}

export interface DraftSummary {
  document_id: number;
  version_number: number;
  revision: number;
  title: string;
  payload: string | Draft;
}
