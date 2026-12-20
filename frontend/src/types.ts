export type Role =
  | "SUPER_ADMIN"
  | "HOSPITAL_COORDINATOR"
  | "TRANSPLANT_SURGEON"
  | "AMBULANCE_PARAMEDIC"
  | "TRAFFIC_OPERATOR"
  | "COMPLIANCE_AUDITOR";

export type NavTab =
  | "dashboard"
  | "war-room"
  | "allocations"
  | "readiness"
  | "audit"
  | "paramedic";

export interface ActiveCase {
  caseId: string;
  ambulanceId: string;
  productType: string;
  originHospital: string;
  destinationHospital: string;
  status: "IN_TRANSIT" | "BREACH_ALERT" | "REROUTE_PROPOSED" | "REROUTED" | "DELIVERED";
  lat: number;
  lon: number;
  destLat: number;
  destLon: number;
  speedKmph: number;
  temperatureC: number;
  etaMinutes: number;
  remainingWindowMinutes: number;
  uncertaintyMinutes: number;
  storageCompliance: "COMPLIANT" | "EXCURSION_ACTIVE";
  breachReason?: string;
}

export interface TelemetryPoint {
  time: string;
  temperatureC: number;
  thresholdMax: number;
  shockG: number;
}

export interface HospitalReadinessItem {
  hospitalId: string;
  hospitalName: string;
  city: string;
  regionCode: string;
  icuBedsAvailable: number;
  orAvailable: boolean;
  surgeonAvailable: boolean;
  transplantTeamReady: boolean;
  operationalStatus: "ACTIVE" | "LIMITED" | "SUSPENDED";
  freshness: "FRESH" | "EXPIRING_SOON" | "EXPIRED";
  confirmedAgoMinutes: number;
  expiresInMinutes: number;
}

export interface AllocationItem {
  id: string;
  caseId: string;
  donorCode: string;
  recipientMrn: string;
  organType: string;
  bloodGroup: string;
  policyVersion: string;
  score: number;
  scoreBreakdown: Record<string, number>;
  hardChecksPassed: boolean;
  receivingHospital: string;
  status: "PENDING_APPROVAL" | "APPROVED" | "REJECTED";
  rationale?: string;
}

export interface AuditRecord {
  seqNo: number;
  eventId: string;
  entityType: string;
  operationType: string;
  actorRole: string;
  occurredAt: string;
  policyVersion: string;
  payload: string;
  prevHash: string;
  currHash: string;
  tampered?: boolean;
}

export interface RerouteProposal {
  workflowId: string;
  caseId: string;
  reason: string;
  currentDestination: string;
  recommendedBackup: string;
  updatedEtaMinutes: number;
  icuBeds: number;
  orReady: boolean;
  surgeonReady: boolean;
  sopCitations: Array<{ docCode: string; version: number; title: string; authorityStatus: string }>;
  status: "AWAITING_HUMAN_APPROVAL" | "APPROVED" | "REJECTED";
}

export interface ChatMessage {
  id: string;
  caseId: string;
  actor: string;
  role: Role | "SYSTEM";
  entryType: "CONTROL_ROOM_CHAT" | "PARAMEDIC_NOTE" | "EMERGENCY_ACK" | "SYSTEM_EVENT";
  message: string;
  timestamp: string;
}

export interface OfflineNote {
  id: string;
  caseId: string;
  note: string;
  createdAt: string;
  synced: boolean;
}
