import React from "react";
import { AlertOctagon, ShieldAlert, ShieldCheck } from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import type { RootState } from "../store";
import { toggleAuditTamperDemo } from "../store/slices/commandSlice";

export const AuditVerifierPage: React.FC = () => {
  const dispatch = useDispatch();
  const { auditRecords, auditValid, auditMessage } = useSelector((s: RootState) => s.command);

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-white">Cryptographic Audit Verifier</h2>
          <p className="text-xs text-slate-400">
            SHA-256 hash-chain inspection & Ed25519 checkpoint verification. Tamper-evidence is distinct from allocation fairness.
          </p>
        </div>
        <button
          onClick={() => dispatch(toggleAuditTamperDemo())}
          className={`inline-flex items-center gap-1.5 text-xs font-semibold px-3.5 py-2 rounded-lg border ${
            auditValid
              ? "bg-rose-950/50 border-rose-700/60 text-rose-200 hover:bg-rose-900/60"
              : "bg-emerald-700 border-emerald-500 text-white hover:bg-emerald-600"
          }`}
        >
          <AlertOctagon className="h-4 w-4" />
          {auditValid ? "Simulate Tampering on seq_no=2" : "Restore Record & Re-Verify"}
        </button>
      </div>

      <div
        className={`rounded-xl border p-4 flex items-center gap-3 ${
          auditValid
            ? "bg-emerald-950/30 border-emerald-700/50 text-emerald-200"
            : "bg-rose-950/40 border-rose-600/60 text-rose-200"
        }`}
      >
        {auditValid ? (
          <ShieldCheck className="h-6 w-6 text-emerald-400 shrink-0" />
        ) : (
          <ShieldAlert className="h-6 w-6 text-rose-400 shrink-0" />
        )}
        <div className="text-xs">
          <div className="font-bold text-sm">{auditValid ? "CHAIN INTEGRITY VERIFIED" : "INTEGRITY VIOLATION DETECTED"}</div>
          <div className="mt-0.5 opacity-90">{auditMessage}</div>
        </div>
      </div>

      <div className="space-y-3">
        {auditRecords.map((r) => (
          <div
            key={r.seqNo}
            className={`bg-slate-900 border rounded-xl p-4 text-xs space-y-2 ${
              r.tampered ? "border-rose-500" : "border-slate-800"
            }`}
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="font-semibold text-white">
                #{r.seqNo} • {r.operationType}{" "}
                <span className="text-slate-400 font-normal">({r.entityType} • {r.actorRole})</span>
              </div>
              <span className="text-[11px] text-slate-400">{r.occurredAt}</span>
            </div>
            <div className="font-mono text-[11px] bg-slate-950 border border-slate-800 rounded p-2 text-slate-200 break-all">
              payload: {r.payload}
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-2 font-mono text-[10px]">
              <div className="bg-slate-950 border border-slate-800 rounded p-2 break-all text-slate-400">
                prev_hash: <span className="text-slate-200">{r.prevHash}</span>
              </div>
              <div className="bg-slate-950 border border-slate-800 rounded p-2 break-all text-slate-400">
                curr_hash: <span className={r.tampered ? "text-rose-400" : "text-emerald-300"}>{r.currHash}</span>
              </div>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};
