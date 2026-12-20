import { createSlice, PayloadAction } from "@reduxjs/toolkit";
import type { OfflineNote } from "../../types";

interface ParamedicState {
  gpsConsentGranted: boolean;
  simulatedOffline: boolean;
  notes: OfflineNote[];
  syncStatus: string;
}

const initialState: ParamedicState = {
  gpsConsentGranted: false,
  simulatedOffline: false,
  notes: [
    {
      id: "n-1",
      caseId: "SIM-CASE-BREACH-02",
      note: "Container sealed at retrieval dock; sensor online.",
      createdAt: "12:12:00Z",
      synced: true,
    },
  ],
  syncStatus: "All notes synced",
};

const paramedicSlice = createSlice({
  name: "paramedic",
  initialState,
  reducers: {
    toggleGpsConsent(state) {
      state.gpsConsentGranted = !state.gpsConsentGranted;
    },
    toggleSimulatedOffline(state) {
      state.simulatedOffline = !state.simulatedOffline;
      state.syncStatus = state.simulatedOffline
        ? "Offline — queuing updates locally"
        : "Online — ready to sync";
    },
    addParamedicNote(state, action: PayloadAction<{ caseId: string; note: string }>) {
      const offline = state.simulatedOffline;
      state.notes.unshift({
        id: `n-${Date.now()}`,
        caseId: action.payload.caseId,
        note: action.payload.note,
        createdAt: new Date().toISOString().slice(11, 19) + "Z",
        synced: !offline,
      });
      if (offline) {
        const pending = state.notes.filter((n) => !n.synced).length;
        state.syncStatus = `${pending} note(s) queued offline`;
      }
    },
    syncPendingNotesRequested() {},
    markAllNotesSynced(state) {
      state.notes.forEach((n) => (n.synced = true));
      state.syncStatus = `Synced at ${new Date().toISOString().slice(11, 19)}Z`;
    },
  },
});

export const {
  toggleGpsConsent,
  toggleSimulatedOffline,
  addParamedicNote,
  syncPendingNotesRequested,
  markAllNotesSynced,
} = paramedicSlice.actions;
export default paramedicSlice.reducer;
