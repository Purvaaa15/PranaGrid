import React from "react";
import {
  Activity,
  Ambulance,
  Building2,
  ClipboardCheck,
  LayoutDashboard,
  Map as MapIcon,
  ShieldCheck,
  RefreshCw,
} from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import type { RootState } from "../store";
import { setActiveTab, switchRole } from "../store/slices/authSlice";
import { probeLiveBackendsRequested, setRerouteModalOpen } from "../store/slices/commandSlice";
import type { NavTab, Role } from "../types";

const NAV_ITEMS: Array<{ id: NavTab; label: string; icon: React.ReactNode }> = [
  { id: "dashboard", label: "Command Overview", icon: <LayoutDashboard className="h-4 w-4" /> },
  { id: "war-room", label: "Live War Room", icon: <MapIcon className="h-4 w-4" /> },
  { id: "allocations", label: "Allocation & Waitlist", icon: <ClipboardCheck className="h-4 w-4" /> },
  { id: "readiness", label: "Hospital Readiness", icon: <Building2 className="h-4 w-4" /> },
  { id: "audit", label: "Audit Verifier", icon: <ShieldCheck className="h-4 w-4" /> },
  { id: "paramedic", label: "Paramedic PWA", icon: <Ambulance className="h-4 w-4" /> },
];

const ROLES: Role[] = [
  "SUPER_ADMIN",
  "HOSPITAL_COORDINATOR",
  "TRANSPLANT_SURGEON",
  "AMBULANCE_PARAMEDIC",
  "TRAFFIC_OPERATOR",
  "COMPLIANCE_AUDITOR",
];

export const Layout: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const dispatch = useDispatch();
  const { role, activeTab, mode } = useSelector((s: RootState) => s.auth);
  const { rerouteProposal, lastHealthCheck } = useSelector((s: RootState) => s.command);

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 flex flex-col lg:flex-row">
      {/* Sidebar */}
      <aside className="w-full lg:w-64 bg-slate-900 border-b lg:border-b-0 lg:border-r border-slate-800 flex flex-col shrink-0">
        <div className="p-4 border-b border-slate-800 flex items-center gap-2.5">
          <div className="h-9 w-9 rounded-lg bg-emerald-500/15 border border-emerald-500/40 flex items-center justify-center text-emerald-400">
            <Activity className="h-5 w-5" />
          </div>
          <div>
            <h1 className="font-bold tracking-tight text-white leading-tight">PranaGrid</h1>
            <p className="text-[11px] text-slate-400">Golden-Hour Command OS</p>
          </div>
        </div>

        <nav className="p-2 flex lg:flex-col gap-1 overflow-x-auto">
          {NAV_ITEMS.map((item) => {
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => dispatch(setActiveTab(item.id))}
                className={`flex items-center gap-2.5 px-3 py-2 rounded-lg text-sm font-medium whitespace-nowrap transition ${
                  active
                    ? "bg-emerald-500/15 text-emerald-300 border border-emerald-500/30"
                    : "text-slate-300 hover:bg-slate-800 border border-transparent"
                }`}
              >
                {item.icon}
                {item.label}
              </button>
            );
          })}
        </nav>

        <div className="mt-auto p-3 border-t border-slate-800 hidden lg:block">
          <label className="block text-[11px] uppercase tracking-wider text-slate-400 mb-1.5">
            Active Role (RBAC View)
          </label>
          <select
            value={role}
            onChange={(e) => dispatch(switchRole(e.target.value as Role))}
            className="w-full bg-slate-950 border border-slate-700 rounded-md px-2.5 py-1.5 text-xs text-slate-100 focus:outline-none focus:border-emerald-500"
          >
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {r}
              </option>
            ))}
          </select>
          <p className="mt-2 text-[10px] text-slate-500 leading-snug">
            Synthetic dev environment. No real patient records or live traffic-signal control.
          </p>
        </div>
      </aside>

      {/* Main Content */}
      <div className="flex-1 flex flex-col min-w-0">
        <header className="bg-slate-900/70 backdrop-blur border-b border-slate-800 px-4 lg:px-6 py-3 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <span
              className={`inline-flex items-center gap-1.5 text-[11px] font-semibold px-2.5 py-1 rounded-full border ${
                mode === "LIVE_API"
                  ? "bg-emerald-500/10 text-emerald-300 border-emerald-500/30"
                  : "bg-amber-500/10 text-amber-300 border-amber-500/30"
              }`}
            >
              <span className={`h-1.5 w-1.5 rounded-full ${mode === "LIVE_API" ? "bg-emerald-400" : "bg-amber-400"}`} />
              {mode === "LIVE_API" ? "LIVE LOCAL SERVICES" : "SIMULATED DEMO DATA"}
            </span>
            <span className="text-xs text-slate-400 hidden sm:inline">{lastHealthCheck}</span>
          </div>

          <div className="flex items-center gap-2">
            <button
              onClick={() => dispatch(probeLiveBackendsRequested())}
              className="inline-flex items-center gap-1.5 text-xs px-2.5 py-1.5 rounded-md bg-slate-800 hover:bg-slate-700 border border-slate-700 text-slate-200"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Check Backends
            </button>
            {rerouteProposal.status === "AWAITING_HUMAN_APPROVAL" && (
              <button
                onClick={() => dispatch(setRerouteModalOpen(true))}
                className="text-xs font-semibold px-3 py-1.5 rounded-md bg-rose-600 hover:bg-rose-500 text-white animate-pulse"
              >
                Action Needed: Reroute Proposal
              </button>
            )}
          </div>
        </header>

        <main className="flex-1 p-4 lg:p-6 overflow-auto">{children}</main>
      </div>
    </div>
  );
};
