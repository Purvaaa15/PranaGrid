import React, { useState } from "react";
import { MapPin, Wifi, WifiOff, RefreshCw } from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import type { RootState } from "../store";
import {
  addParamedicNote,
  syncPendingNotesRequested,
  toggleGpsConsent,
  toggleSimulatedOffline,
} from "../store/slices/paramedicSlice";

export const ParamedicPwaPage: React.FC = () => {
  const dispatch = useDispatch();
  const { gpsConsentGranted, simulatedOffline, notes, syncStatus } = useSelector((s: RootState) => s.paramedic);
  const { selectedCaseId } = useSelector((s: RootState) => s.command);
  const [note, setNote] = useState("");

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!note.trim()) return;
    dispatch(addParamedicNote({ caseId: selectedCaseId, note: note.trim() }));
    setNote("");
  };

  return (
    <div className="max-w-lg mx-auto space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold text-white">Paramedic Field PWA</h2>
          <p className="text-xs text-slate-400">Mobile-first offline note queue (no indiscriminate patient data caching).</p>
        </div>
        <span
          className={`inline-flex items-center gap-1 text-[11px] font-semibold px-2.5 py-1 rounded-full ${
            simulatedOffline ? "bg-amber-500/15 text-amber-300" : "bg-emerald-500/15 text-emerald-300"
          }`}
        >
          {simulatedOffline ? <WifiOff className="h-3.5 w-3.5" /> : <Wifi className="h-3.5 w-3.5" />}
          {simulatedOffline ? "Offline" : "Online"}
        </span>
      </div>

      <div className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-3">
        <div className="flex flex-wrap gap-2">
          <button
            onClick={() => dispatch(toggleSimulatedOffline())}
            className="flex-1 text-xs py-2 rounded-lg bg-slate-800 hover:bg-slate-700 border border-slate-700"
          >
            {simulatedOffline ? "Reconnect Network" : "Simulate Offline"}
          </button>
          <button
            onClick={() => dispatch(syncPendingNotesRequested())}
            className="flex-1 inline-flex items-center justify-center gap-1.5 text-xs py-2 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold"
          >
            <RefreshCw className="h-3.5 w-3.5" /> Sync Queue
          </button>
        </div>

        <button
          onClick={() => dispatch(toggleGpsConsent())}
          className={`w-full flex items-center justify-between px-3 py-2.5 rounded-lg border text-xs ${
            gpsConsentGranted
              ? "bg-emerald-950/40 border-emerald-700/60 text-emerald-200"
              : "bg-slate-950 border-slate-800 text-slate-300"
          }`}
        >
          <span className="flex items-center gap-2">
            <MapPin className="h-4 w-4" /> Consent-based GPS sharing
          </span>
          <span className="font-bold">{gpsConsentGranted ? "ENABLED" : "DISABLED"}</span>
        </button>

        <div className="text-[11px] text-slate-400">Status: {syncStatus}</div>
      </div>

      <form onSubmit={handleSubmit} className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-2.5">
        <label className="block text-xs font-semibold text-white">Add Incident Note ({selectedCaseId})</label>
        <textarea
          value={note}
          onChange={(e) => setNote(e.target.value)}
          rows={3}
          placeholder="Container seal intact, coolant pack replaced..."
          className="w-full bg-slate-950 border border-slate-700 rounded-lg p-2.5 text-xs text-slate-100 focus:outline-none focus:border-emerald-500"
        />
        <button
          type="submit"
          className="w-full py-2 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold"
        >
          {simulatedOffline ? "Queue Offline" : "Log Incident Note"}
        </button>
      </form>

      <div className="space-y-2">
        {notes.map((n) => (
          <div key={n.id} className="bg-slate-900 border border-slate-800 rounded-lg p-3 text-xs">
            <div className="flex justify-between text-[10px] text-slate-400 mb-1">
              <span>{n.caseId} • {n.createdAt}</span>
              <span className={n.synced ? "text-emerald-400" : "text-amber-300"}>
                {n.synced ? "SYNCED" : "QUEUED OFFLINE"}
              </span>
            </div>
            <div className="text-slate-100">{n.note}</div>
          </div>
        ))}
      </div>
    </div>
  );
};
