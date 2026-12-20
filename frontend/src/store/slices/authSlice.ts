import { createSlice, PayloadAction } from "@reduxjs/toolkit";
import type { NavTab, Role } from "../../types";

interface AuthState {
  email: string;
  role: Role;
  mode: "SIMULATED_DEMO" | "LIVE_API";
  activeTab: NavTab;
}

const DEFAULT_TAB_BY_ROLE: Record<Role, NavTab> = {
  SUPER_ADMIN: "dashboard",
  HOSPITAL_COORDINATOR: "dashboard",
  TRANSPLANT_SURGEON: "allocations",
  AMBULANCE_PARAMEDIC: "paramedic",
  TRAFFIC_OPERATOR: "war-room",
  COMPLIANCE_AUDITOR: "audit",
};

const initialState: AuthState = {
  email: "surgeon@pranagrid.local",
  role: "TRANSPLANT_SURGEON",
  mode: "SIMULATED_DEMO",
  activeTab: "dashboard",
};

const authSlice = createSlice({
  name: "auth",
  initialState,
  reducers: {
    switchRole(state, action: PayloadAction<Role>) {
      state.role = action.payload;
      state.email = `${action.payload.toLowerCase().split("_")[0]}@pranagrid.local`;
      state.activeTab = DEFAULT_TAB_BY_ROLE[action.payload];
    },
    setActiveTab(state, action: PayloadAction<NavTab>) {
      state.activeTab = action.payload;
    },
    setMode(state, action: PayloadAction<"SIMULATED_DEMO" | "LIVE_API">) {
      state.mode = action.payload;
    },
  },
});

export const { switchRole, setActiveTab, setMode } = authSlice.actions;
export default authSlice.reducer;
