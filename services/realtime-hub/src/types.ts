export type Role =
  | "SUPER_ADMIN"
  | "HOSPITAL_COORDINATOR"
  | "TRANSPLANT_SURGEON"
  | "AMBULANCE_PARAMEDIC"
  | "TRAFFIC_OPERATOR"
  | "COMPLIANCE_AUDITOR";

export interface AuthUser {
  userId: string;
  email: string;
  role: Role;
  hospitalId?: string | null;
  ambulanceId?: string | null;
  regionId?: string | null;
  allowedCaseIds?: string[];
}

export type IncidentEntryType =
  | "CONTROL_ROOM_CHAT"
  | "PARAMEDIC_NOTE"
  | "VOICE_TRANSCRIPT"
  | "SHIFT_HANDOVER"
  | "EMERGENCY_ACK"
  | "SYSTEM_EVENT";

export interface IncidentLogEntry {
  id: string;
  eventId: string;
  caseId: string;
  entryType: IncidentEntryType;
  actorId: string;
  actorEmail: string;
  actorRole: Role | "SYSTEM";
  message: string;
  metadata?: Record<string, unknown>;
  createdAt: string;
}

export interface EventEnvelope {
  event_id: string;
  event_type: string;
  event_version: number;
  occurred_at: string;
  producer: string;
  correlation_id: string;
  case_id?: string | null;
  causation_id?: string | null;
  payload: Record<string, unknown>;
}

export interface AckResponse {
  ok: boolean;
  error?: string;
  room?: string;
  id?: string;
  duplicate?: boolean;
  timestamp: string;
}
