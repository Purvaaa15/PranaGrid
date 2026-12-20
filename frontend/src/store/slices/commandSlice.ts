import { createSlice, PayloadAction } from "@reduxjs/toolkit";
import {
  DEMO_ALLOCATIONS,
  DEMO_AUDIT_RECORDS,
  DEMO_CASES,
  DEMO_CHAT,
  DEMO_HOSPITALS,
  DEMO_REROUTE_PROPOSAL,
  DEMO_TELEMETRY_HISTORY,
} from "../../data/demoData";
import type {
  ActiveCase,
  AllocationItem,
  AuditRecord,
  ChatMessage,
  HospitalReadinessItem,
  RerouteProposal,
  Role,
  TelemetryPoint,
} from "../../types";

interface CommandState {
  cases: ActiveCase[];
  selectedCaseId: string;
  telemetryHistory: TelemetryPoint[];
  hospitals: HospitalReadinessItem[];
  allocations: AllocationItem[];
  auditRecords: AuditRecord[];
  auditValid: boolean;
  auditMessage: string;
  rerouteProposal: RerouteProposal;
  rerouteModalOpen: boolean;
  chat: ChatMessage[];
  lastHealthCheck: string;
}

const initialState: CommandState = {
  cases: DEMO_CASES,
  selectedCaseId: DEMO_CASES[0].caseId,
  telemetryHistory: DEMO_TELEMETRY_HISTORY,
  hospitals: DEMO_HOSPITALS,
  allocations: DEMO_ALLOCATIONS,
  auditRecords: DEMO_AUDIT_RECORDS,
  auditValid: true,
  auditMessage: "All hash links verified (genesis → tip). Ed25519 checkpoint valid.",
  rerouteProposal: DEMO_REROUTE_PROPOSAL,
  rerouteModalOpen: false,
  chat: DEMO_CHAT,
  lastHealthCheck: "Not checked",
};

const commandSlice = createSlice({
  name: "command",
  initialState,
  reducers: {
    selectCase(state, action: PayloadAction<string>) {
      state.selectedCaseId = action.payload;
    },
    setRerouteModalOpen(state, action: PayloadAction<boolean>) {
      state.rerouteModalOpen = action.payload;
    },
    decideReroute(state, action: PayloadAction<{ approved: boolean; actor: string; role: Role }>) {
      const { approved, actor, role } = action.payload;
      state.rerouteProposal.status = approved ? "APPROVED" : "REJECTED";
      const target = state.cases.find((c) => c.caseId === state.rerouteProposal.caseId);
      if (target && approved) {
        target.destinationHospital = state.rerouteProposal.recommendedBackup;
        target.status = "REROUTED";
        target.etaMinutes = state.rerouteProposal.updatedEtaMinutes;
        target.destLat = 28.5274;
        target.destLon = 77.2121;
      }
      state.chat.push({
        id: `m-${Date.now()}`,
        caseId: state.rerouteProposal.caseId,
        actor,
        role,
        entryType: "EMERGENCY_ACK",
        message: approved
          ? `Reroute APPROVED → ${state.rerouteProposal.recommendedBackup}`
          : `Reroute REJECTED — maintaining ${state.rerouteProposal.currentDestination}`,
        timestamp: new Date().toISOString().slice(11, 19) + "Z",
      });
      state.rerouteModalOpen = false;
    },
    decideAllocation(
      state,
      action: PayloadAction<{ id: string; approved: boolean; rationale: string }>
    ) {
      const item = state.allocations.find((a) => a.id === action.payload.id);
      if (item) {
        item.status = action.payload.approved ? "APPROVED" : "REJECTED";
        item.rationale = action.payload.rationale;
      }
    },
    sendChatMessage(
      state,
      action: PayloadAction<{ caseId: string; actor: string; role: Role; message: string }>
    ) {
      state.chat.push({
        id: `m-${Date.now()}`,
        caseId: action.payload.caseId,
        actor: action.payload.actor,
        role: action.payload.role,
        entryType:
          action.payload.role === "AMBULANCE_PARAMEDIC" ? "PARAMEDIC_NOTE" : "CONTROL_ROOM_CHAT",
        message: action.payload.message,
        timestamp: new Date().toISOString().slice(11, 19) + "Z",
      });
    },
    toggleAuditTamperDemo(state) {
      const rec = state.auditRecords[1];
      if (!rec) return;
      if (!rec.tampered) {
        rec.tampered = true;
        rec.payload = '{"eligibleCount":1,"topCandidate":"TAMPERED_RECORD"}';
        state.auditValid = false;
        state.auditMessage =
          "TAMPER ALERT: PAYLOAD_HASH_MISMATCH detected at seq_no=2 (stored digest does not match canonical payload).";
      } else {
        rec.tampered = false;
        rec.payload = '{"eligibleCount":1,"topCandidate":"MRN-OK-BAA138"}';
        state.auditValid = true;
        state.auditMessage = "All hash links verified (genesis → tip). Ed25519 checkpoint valid.";
      }
    },
    refreshHospitalReadiness(state, action: PayloadAction<string>) {
      const h = state.hospitals.find((x) => x.hospitalId === action.payload);
      if (h) {
        h.freshness = "FRESH";
        h.confirmedAgoMinutes = 0;
        h.expiresInMinutes = 60;
        if (h.icuBedsAvailable === 0) h.icuBedsAvailable = 2;
        h.operationalStatus = "ACTIVE";
      }
    },
    setLastHealthCheck(state, action: PayloadAction<string>) {
      state.lastHealthCheck = action.payload;
    },
    probeLiveBackendsRequested() {},
  },
});

export const {
  selectCase,
  setRerouteModalOpen,
  decideReroute,
  decideAllocation,
  sendChatMessage,
  toggleAuditTamperDemo,
  refreshHospitalReadiness,
  setLastHealthCheck,
  probeLiveBackendsRequested,
} = commandSlice.actions;
export default commandSlice.reducer;
