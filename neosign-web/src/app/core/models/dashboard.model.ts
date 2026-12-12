export interface DashboardCounts {
  totalDocuments: number;
  awaitingSignatures: number;
  completed: number;
  declinedOrCancelled: number;
  actionRequired: number;
}

export interface DashboardDocument {
  id: number;
  title: string;
  status: string;
  current_version: number;
  created_at: string;
}

export interface DashboardProgress {
  id: number;
  title: string;
  status: string;
  total_recipients: number;
  completed_recipients: number;
}

export interface DashboardActivity {
  request_id: number;
  title: string;
  event_type: string;
  event_time: string;
  seq: number;
}

export interface DashboardSummary {
  tenantId: number;
  counts: DashboardCounts;
  recentDocuments: DashboardDocument[];
  signingProgress: DashboardProgress[];
  recentActivity: DashboardActivity[];
}
