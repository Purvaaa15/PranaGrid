import React from "react";
import { RefreshCw } from "lucide-react";
import { useDispatch, useSelector } from "react-redux";
import type { RootState } from "../store";
import { refreshHospitalReadiness } from "../store/slices/commandSlice";

export const ReadinessPage: React.FC = () => {
  const dispatch = useDispatch();
  const { hospitals } = useSelector((s: RootState) => s.command);

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-xl font-bold text-white">Hospital Readiness Dashboard</h2>
        <p className="text-xs text-slate-400">
          Every readiness record carries confirmation timestamps & expiration rules so stale capacity is never treated as current.
        </p>
      </div>

      <div className="bg-slate-900 border border-slate-800 rounded-xl overflow-x-auto">
        <table className="w-full text-left text-xs">
          <thead className="bg-slate-950 text-slate-400 uppercase text-[10px]">
            <tr>
              <th className="px-4 py-3">Hospital</th>
              <th className="px-4 py-3">Region</th>
              <th className="px-4 py-3">ICU Beds</th>
              <th className="px-4 py-3">OR</th>
              <th className="px-4 py-3">Surgeon</th>
              <th className="px-4 py-3">Team</th>
              <th className="px-4 py-3">Freshness</th>
              <th className="px-4 py-3 text-right">Action</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800">
            {hospitals.map((h) => (
              <tr key={h.hospitalId} className="hover:bg-slate-800/40">
                <td className="px-4 py-3">
                  <div className="font-semibold text-white">{h.hospitalName}</div>
                  <div className="text-[11px] text-slate-400">
                    {h.hospitalId} • {h.city}
                  </div>
                </td>
                <td className="px-4 py-3 text-slate-300">{h.regionCode}</td>
                <td className="px-4 py-3 font-bold text-white">{h.icuBedsAvailable}</td>
                <td className="px-4 py-3">{badge(h.orAvailable)}</td>
                <td className="px-4 py-3">{badge(h.surgeonAvailable)}</td>
                <td className="px-4 py-3">{badge(h.transplantTeamReady)}</td>
                <td className="px-4 py-3">
                  <span
                    className={`px-2 py-0.5 rounded-full text-[10px] font-semibold ${
                      h.freshness === "FRESH"
                        ? "bg-emerald-500/15 text-emerald-300"
                        : h.freshness === "EXPIRING_SOON"
                        ? "bg-amber-500/15 text-amber-300"
                        : "bg-rose-500/15 text-rose-300"
                    }`}
                  >
                    {h.freshness} ({h.expiresInMinutes > 0 ? `${h.expiresInMinutes}m left` : "expired"})
                  </span>
                </td>
                <td className="px-4 py-3 text-right">
                  <button
                    onClick={() => dispatch(refreshHospitalReadiness(h.hospitalId))}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-slate-800 hover:bg-slate-700 border border-slate-700 text-slate-200"
                  >
                    <RefreshCw className="h-3 w-3" /> Confirm Now
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};

function badge(ok: boolean) {
  return (
    <span className={`px-2 py-0.5 rounded text-[10px] font-semibold ${ok ? "bg-emerald-500/15 text-emerald-300" : "bg-rose-500/15 text-rose-300"}`}>
      {ok ? "YES" : "NO"}
    </span>
  );
}
