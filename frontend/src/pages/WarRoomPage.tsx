import React, { useState } from "react";
import { Send } from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import { WarRoomMap } from "../components/WarRoomMap";
import type { RootState } from "../store";
import { selectCase, sendChatMessage, setRerouteModalOpen } from "../store/slices/commandSlice";

export const WarRoomPage: React.FC = () => {
  const dispatch = useDispatch();
  const { cases, selectedCaseId, chat } = useSelector((s: RootState) => s.command);
  const { role, email } = useSelector((s: RootState) => s.auth);
  const [draft, setDraft] = useState("");

  const activeCase = cases.find((c) => c.caseId === selectedCaseId) ?? cases[0];
  const caseMessages = chat.filter((m) => m.caseId === activeCase.caseId);

  const handleSend = (e: React.FormEvent) => {
    e.preventDefault();
    if (!draft.trim()) return;
    dispatch(sendChatMessage({ caseId: activeCase.caseId, actor: email, role, message: draft.trim() }));
    setDraft("");
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-white">Live Green-Corridor War Room</h2>
          <p className="text-xs text-slate-400">
            Simulated GPS route & ETA display (no live municipal traffic-signal integration claimed).
          </p>
        </div>
        <div className="flex gap-2">
          {cases.map((c) => (
            <button
              key={c.caseId}
              onClick={() => dispatch(selectCase(c.caseId))}
              className={`text-xs px-3 py-1.5 rounded-lg border ${
                c.caseId === activeCase.caseId
                  ? "bg-emerald-500/15 border-emerald-500/40 text-emerald-300"
                  : "bg-slate-900 border-slate-700 text-slate-300"
              }`}
            >
              {c.caseId}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 xl:grid-cols-3 gap-5">
        <div className="xl:col-span-2 space-y-3">
          <WarRoomMap activeCase={activeCase} />
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs">
            <Stat label="Temp" value={`${activeCase.temperatureC}°C`} warn={activeCase.storageCompliance === "EXCURSION_ACTIVE"} />
            <Stat label="Speed" value={`${activeCase.speedKmph} km/h`} />
            <Stat label="ETA" value={`${activeCase.etaMinutes} min`} />
            <Stat label="Demo Window" value={`${activeCase.remainingWindowMinutes} ± ${activeCase.uncertaintyMinutes}m`} />
          </div>
          <div className="flex justify-end">
            <button
              onClick={() => dispatch(setRerouteModalOpen(true))}
              className="text-xs font-semibold px-3.5 py-2 rounded-lg bg-rose-600 hover:bg-rose-500 text-white"
            >
              Open Emergency Reroute Modal
            </button>
          </div>
        </div>

        {/* Incident Chat */}
        <div className="bg-slate-900 border border-slate-800 rounded-xl flex flex-col h-[480px]">
          <div className="px-4 py-3 border-b border-slate-800">
            <h3 className="font-semibold text-sm text-white">Room: case_{activeCase.caseId}</h3>
            <p className="text-[11px] text-slate-400">Incident timeline & multi-stakeholder comms</p>
          </div>
          <div className="flex-1 p-3 space-y-2 overflow-y-auto">
            {caseMessages.map((m) => (
              <div
                key={m.id}
                className={`rounded-lg p-2.5 text-xs border ${
                  m.role === "SYSTEM"
                    ? "bg-slate-950 border-slate-800 text-amber-200"
                    : "bg-slate-800/70 border-slate-700 text-slate-100"
                }`}
              >
                <div className="flex justify-between text-[10px] text-slate-400 mb-1">
                  <span>
                    {m.actor} ({m.role})
                  </span>
                  <span>{m.timestamp}</span>
                </div>
                <div>{m.message}</div>
              </div>
            ))}
          </div>
          <form onSubmit={handleSend} className="p-3 border-t border-slate-800 flex gap-2">
            <input
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              placeholder="Send operational update..."
              className="flex-1 bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-xs text-slate-100 focus:outline-none focus:border-emerald-500"
            />
            <button
              type="submit"
              className="px-3 py-2 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white"
            >
              <Send className="h-3.5 w-3.5" />
            </button>
          </form>
        </div>
      </div>
    </div>
  );
};

const Stat: React.FC<{ label: string; value: string; warn?: boolean }> = ({ label, value, warn }) => (
  <div className={`bg-slate-900 border ${warn ? "border-rose-500/50" : "border-slate-800"} rounded-lg p-3`}>
    <div className="text-[10px] uppercase text-slate-400">{label}</div>
    <div className={`text-sm font-bold mt-1 ${warn ? "text-rose-300" : "text-white"}`}>{value}</div>
  </div>
);
