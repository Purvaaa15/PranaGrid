import React from "react";
import { AlertTriangle, Ambulance, Building2, ClipboardList, ShieldCheck } from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import {
  CartesianGrid,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import type { RootState } from "../store";
import { setActiveTab } from "../store/slices/authSlice";
import { setRerouteModalOpen } from "../store/slices/commandSlice";

export const DashboardPage: React.FC = () => {
  const dispatch = useDispatch();
  const { cases, hospitals, allocations, telemetryHistory, auditValid, rerouteProposal } = useSelector(
    (s: RootState) => s.command
  );

  const breachCount = cases.filter((c) => c.storageCompliance === "EXCURSION_ACTIVE").length;
  const pendingAllocs = allocations.filter((a) => a.status === "PENDING_APPROVAL").length;
  const readyHospitals = hospitals.filter(
    (h) => h.freshness !== "EXPIRED" && h.operationalStatus === "ACTIVE" && h.icuBedsAvailable > 0
  ).length;

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-white">Command Overview</h2>
        <p className="text-xs text-slate-400">
          Unified operational visibility across active transports, readiness, pending approvals, and audit integrity.
        </p>
      </div>

      {/* KPI Row */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <KpiCard
          label="Active Transports"
          value={String(cases.length)}
          sub={`${breachCount} cold-chain alert(s)`}
          icon={<Ambulance className="h-4 w-4 text-emerald-400" />}
          tone={breachCount > 0 ? "danger" : "ok"}
        />
        <KpiCard
          label="Ready Backup Hospitals"
          value={`${readyHospitals}/${hospitals.length}`}
          sub="Fresh non-expired confirmations"
          icon={<Building2 className="h-4 w-4 text-sky-400" />}
          tone="info"
        />
        <KpiCard
          label="Pending Approvals"
          value={String(pendingAllocs + (rerouteProposal.status === "AWAITING_HUMAN_APPROVAL" ? 1 : 0))}
          sub="Human sign-off required"
          icon={<ClipboardList className="h-4 w-4 text-amber-400" />}
          tone="warn"
        />
        <KpiCard
          label="Audit Ledger Integrity"
          value={auditValid ? "VALID" : "TAMPERED"}
          sub="SHA-256 chain + Ed25519"
          icon={<ShieldCheck className="h-4 w-4 text-emerald-400" />}
          tone={auditValid ? "ok" : "danger"}
        />
      </div>

      <div className="grid grid-cols-1 xl:grid-cols-3 gap-5">
        {/* Temperature trend */}
        <div className="xl:col-span-2 bg-slate-900 border border-slate-800 rounded-xl p-4">
          <div className="flex items-center justify-between mb-3">
            <div>
              <h3 className="font-semibold text-sm text-white">Temperature Trend — SIM-CASE-BREACH-02 (Heart)</h3>
              <p className="text-[11px] text-slate-400">
                Demo storage compliance envelope [2.0–8.0°C] • Unvalidated synthetic model
              </p>
            </div>
            <span className="text-[11px] px-2 py-0.5 rounded bg-rose-500/15 text-rose-300 border border-rose-500/30">
              EXCURSION_ACTIVE
            </span>
          </div>
          <div className="h-56">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart data={telemetryHistory}>
                <CartesianGrid strokeDasharray="3 3" stroke="#1e293b" />
                <XAxis dataKey="time" stroke="#94a3b8" fontSize={11} />
                <YAxis stroke="#94a3b8" fontSize={11} domain={[0, 14]} unit="°C" />
                <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155", fontSize: 12 }} />
                <ReferenceLine y={8} stroke="#f59e0b" strokeDasharray="5 5" label={{ value: "Demo Max 8°C", fill: "#f59e0b", fontSize: 10 }} />
                <Line type="monotone" dataKey="temperatureC" stroke="#ef4444" strokeWidth={2.5} dot={{ r: 3 }} name="Temp (°C)" />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </div>

        {/* Active Incident Feed */}
        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4 flex flex-col gap-3">
          <h3 className="font-semibold text-sm text-white">Active Alerts & Cases</h3>
          {cases.map((c) => (
            <div key={c.caseId} className="bg-slate-950 border border-slate-800 rounded-lg p-3 space-y-1">
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-semibold text-white">{c.caseId}</span>
                <span
                  className={`text-[10px] font-semibold px-2 py-0.5 rounded-full ${
                    c.storageCompliance === "EXCURSION_ACTIVE"
                      ? "bg-rose-500/15 text-rose-300"
                      : "bg-emerald-500/15 text-emerald-300"
                  }`}
                >
                  {c.status}
                </span>
              </div>
              <div className="text-[11px] text-slate-400">
                {c.ambulanceId} • {c.productType} • {c.temperatureC}°C • ETA {c.etaMinutes}m
              </div>
              {c.breachReason && (
                <div className="text-[11px] text-rose-300 flex items-center gap-1 pt-1">
                  <AlertTriangle className="h-3.5 w-3.5 shrink-0" /> {c.breachReason}
                </div>
              )}
            </div>
          ))}
          <div className="mt-auto flex gap-2 pt-1">
            <button
              onClick={() => dispatch(setActiveTab("war-room"))}
              className="flex-1 text-xs py-2 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-100"
            >
              Open War Room
            </button>
            <button
              onClick={() => dispatch(setRerouteModalOpen(true))}
              className="flex-1 text-xs py-2 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold"
            >
              Review Reroute
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

const KpiCard: React.FC<{
  label: string;
  value: string;
  sub: string;
  icon: React.ReactNode;
  tone: "ok" | "warn" | "danger" | "info";
}> = ({ label, value, sub, icon, tone }) => {
  const borderTone =
    tone === "danger"
      ? "border-rose-500/40"
      : tone === "warn"
      ? "border-amber-500/40"
      : tone === "info"
      ? "border-sky-500/40"
      : "border-slate-800";
  return (
    <div className={`bg-slate-900 border ${borderTone} rounded-xl p-4`}>
      <div className="flex items-center justify-between text-xs text-slate-400">
        <span>{label}</span>
        {icon}
      </div>
      <div className="text-2xl font-bold text-white mt-2">{value}</div>
      <div className="text-[11px] text-slate-400 mt-0.5">{sub}</div>
    </div>
  );
};
