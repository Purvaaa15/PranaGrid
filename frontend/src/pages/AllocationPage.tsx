import React from "react";
import { CheckCircle2, XCircle } from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import type { RootState } from "../store";
import { decideAllocation } from "../store/slices/commandSlice";

export const AllocationPage: React.FC = () => {
  const dispatch = useDispatch();
  const { allocations } = useSelector((s: RootState) => s.command);
  const { role } = useSelector((s: RootState) => s.auth);
  const canApprove = role === "TRANSPLANT_SURGEON" || role === "SUPER_ADMIN";

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-xl font-bold text-white">Allocation & Deterministic Matching</h2>
        <p className="text-xs text-slate-400">
          Policy-versioned matching explanations. Autonomous organ allocation is prohibited — human sign-off required.
        </p>
      </div>

      <div className="space-y-4">
        {allocations.map((a) => (
          <div key={a.id} className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 className="font-bold text-white">
                  {a.caseId} — {a.organType} ({a.bloodGroup})
                </h3>
                <p className="text-xs text-slate-400">
                  Donor {a.donorCode} → Recipient {a.recipientMrn} • {a.receivingHospital}
                </p>
              </div>
              <span
                className={`text-[11px] font-semibold px-2.5 py-1 rounded-full ${
                  a.status === "APPROVED"
                    ? "bg-emerald-500/15 text-emerald-300"
                    : a.status === "REJECTED"
                    ? "bg-rose-500/15 text-rose-300"
                    : "bg-amber-500/15 text-amber-300"
                }`}
              >
                {a.status}
              </span>
            </div>

            <div className="text-[11px] text-amber-300 bg-amber-500/10 border border-amber-500/30 rounded-md px-3 py-1.5 inline-block">
              Policy: {a.policyVersion}
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-6 gap-2 text-xs">
              <div className="bg-slate-950 border border-slate-800 rounded-lg p-2.5">
                <div className="text-[10px] text-slate-400">Total Score</div>
                <div className="font-bold text-emerald-300 text-sm">{a.score}</div>
              </div>
              {Object.entries(a.scoreBreakdown).map(([k, v]) => (
                <div key={k} className="bg-slate-950 border border-slate-800 rounded-lg p-2.5">
                  <div className="text-[10px] text-slate-400 truncate">{k}</div>
                  <div className="font-semibold text-slate-100 mt-0.5">{v}</div>
                </div>
              ))}
            </div>

            {a.rationale && <p className="text-xs text-slate-300">Decision rationale: {a.rationale}</p>}

            {a.status === "PENDING_APPROVAL" && (
              <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-slate-800">
                <span className="text-[11px] text-slate-400">
                  {canApprove
                    ? `Authorized as ${role}`
                    : `Role ${role} cannot approve — switch to TRANSPLANT_SURGEON or SUPER_ADMIN`}
                </span>
                <div className="flex gap-2">
                  <button
                    disabled={!canApprove}
                    onClick={() =>
                      dispatch(decideAllocation({ id: a.id, approved: false, rationale: "Rejected in UI review" }))
                    }
                    className="inline-flex items-center gap-1 text-xs px-3 py-1.5 rounded-lg border border-slate-700 hover:bg-slate-800 disabled:opacity-40"
                  >
                    <XCircle className="h-3.5 w-3.5" /> Reject
                  </button>
                  <button
                    disabled={!canApprove}
                    onClick={() =>
                      dispatch(
                        decideAllocation({
                          id: a.id,
                          approved: true,
                          rationale: `Approved by ${role} after reviewing deterministic explanation`,
                        })
                      )
                    }
                    className="inline-flex items-center gap-1 text-xs font-semibold px-3.5 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white disabled:opacity-40"
                  >
                    <CheckCircle2 className="h-3.5 w-3.5" /> Approve Allocation
                  </button>
                </div>
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  );
};
