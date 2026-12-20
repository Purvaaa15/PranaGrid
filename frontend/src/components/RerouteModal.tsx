import React from "react";
import { AlertTriangle, BookOpen, CheckCircle2, X, XCircle } from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import type { RootState } from "../store";
import { decideReroute, setRerouteModalOpen } from "../store/slices/commandSlice";

export const RerouteModal: React.FC = () => {
  const dispatch = useDispatch();
  const { rerouteModalOpen, rerouteProposal } = useSelector((s: RootState) => s.command);
  const { role, email } = useSelector((s: RootState) => s.auth);

  if (!rerouteModalOpen) return null;
  const canAuthorize = role === "TRANSPLANT_SURGEON" || role === "SUPER_ADMIN";

  return (
    <div className="fixed inset-0 z-50 bg-slate-950/80 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="w-full max-w-xl bg-slate-900 border border-slate-700 rounded-2xl shadow-2xl overflow-hidden">
        <div className="bg-rose-950/60 border-b border-rose-800/60 px-5 py-4 flex items-start justify-between gap-3">
          <div className="flex items-start gap-3">
            <AlertTriangle className="h-5 w-5 text-rose-400 mt-0.5 shrink-0" />
            <div>
              <h2 className="font-bold text-white">Emergency Reroute Proposal</h2>
              <p className="text-xs text-rose-200/80">
                Case {rerouteProposal.caseId} • AI-assisted recommendation — explicit human approval required
              </p>
            </div>
          </div>
          <button
            onClick={() => dispatch(setRerouteModalOpen(false))}
            className="text-slate-400 hover:text-white"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="p-5 space-y-4 text-sm">
          <div className="bg-slate-950 border border-slate-800 rounded-lg p-3">
            <div className="text-[11px] uppercase tracking-wider text-slate-400">Emergency Reason</div>
            <p className="mt-1 text-slate-200">{rerouteProposal.reason}</p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div className="bg-slate-950 border border-slate-800 rounded-lg p-3">
              <div className="text-[11px] uppercase text-slate-400">Current Destination</div>
              <div className="font-semibold text-rose-300 mt-1">{rerouteProposal.currentDestination}</div>
            </div>
            <div className="bg-emerald-950/30 border border-emerald-700/50 rounded-lg p-3">
              <div className="text-[11px] uppercase text-emerald-300">Recommended Backup</div>
              <div className="font-semibold text-emerald-200 mt-1">{rerouteProposal.recommendedBackup}</div>
              <div className="text-xs text-emerald-300/80 mt-1">
                Updated ETA: {rerouteProposal.updatedEtaMinutes} min • ICU: {rerouteProposal.icuBeds} • OR:{" "}
                {rerouteProposal.orReady ? "Ready" : "No"} • Surgeon: {rerouteProposal.surgeonReady ? "Ready" : "No"}
              </div>
            </div>
          </div>

          <div>
            <div className="flex items-center gap-1.5 text-xs uppercase tracking-wider text-slate-400 mb-2">
              <BookOpen className="h-3.5 w-3.5" /> Supporting SOP Citations
            </div>
            <div className="space-y-1.5">
              {rerouteProposal.sopCitations.map((c) => (
                <div
                  key={c.docCode}
                  className="text-xs bg-slate-950 border border-slate-800 rounded-md px-3 py-2 flex items-center justify-between gap-2"
                >
                  <span>
                    <strong className="text-sky-300">
                      {c.docCode}:v{c.version}
                    </strong>{" "}
                    — {c.title}
                  </span>
                  <span className="text-[10px] px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-300 shrink-0">
                    {c.authorityStatus}
                  </span>
                </div>
              ))}
            </div>
          </div>

          {!canAuthorize && (
            <p className="text-xs text-amber-300 bg-amber-500/10 border border-amber-500/30 rounded-md p-2.5">
              Your active role (<strong>{role}</strong>) cannot authorize emergency reroutes. Switch to{" "}
              <strong>TRANSPLANT_SURGEON</strong> or <strong>SUPER_ADMIN</strong> to approve/reject.
            </p>
          )}
        </div>

        <div className="bg-slate-950 border-t border-slate-800 px-5 py-3.5 flex justify-end gap-2.5">
          <button
            disabled={!canAuthorize}
            onClick={() => dispatch(decideReroute({ approved: false, actor: email, role }))}
            className="inline-flex items-center gap-1.5 text-xs font-semibold px-3.5 py-2 rounded-lg border border-slate-700 text-slate-200 hover:bg-slate-800 disabled:opacity-40"
          >
            <XCircle className="h-4 w-4" /> Reject Reroute
          </button>
          <button
            disabled={!canAuthorize}
            onClick={() => dispatch(decideReroute({ approved: true, actor: email, role }))}
            className="inline-flex items-center gap-1.5 text-xs font-semibold px-4 py-2 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white disabled:opacity-40"
          >
            <CheckCircle2 className="h-4 w-4" /> Authorize Reroute
          </button>
        </div>
      </div>
    </div>
  );
};
