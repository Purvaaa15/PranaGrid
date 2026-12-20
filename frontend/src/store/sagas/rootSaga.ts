import { all, call, delay, put, takeLatest } from "redux-saga/effects";
import { probeLiveBackendsRequested, setLastHealthCheck } from "../slices/commandSlice";
import { setMode } from "../slices/authSlice";
import { markAllNotesSynced, syncPendingNotesRequested } from "../slices/paramedicSlice";

async function pingEndpoint(url: string): Promise<boolean> {
  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 1500);
    const res = await fetch(url, { signal: controller.signal });
    clearTimeout(timer);
    return res.ok;
  } catch {
    return false;
  }
}

function* handleProbeBackends() {
  const [allocOk, telemOk, coordOk, hubOk]: boolean[] = yield all([
    call(pingEndpoint, "http://127.0.0.1:8081/actuator/health"),
    call(pingEndpoint, "http://127.0.0.1:8082/healthz"),
    call(pingEndpoint, "http://127.0.0.1:8083/healthz"),
    call(pingEndpoint, "http://127.0.0.1:8084/healthz"),
  ]);
  const summary = `Alloc:${allocOk ? "UP" : "OFF"} • Telem:${telemOk ? "UP" : "OFF"} • Coord:${coordOk ? "UP" : "OFF"} • Hub:${hubOk ? "UP" : "OFF"}`;
  yield put(setLastHealthCheck(summary));
  yield put(setMode(allocOk && telemOk ? "LIVE_API" : "SIMULATED_DEMO"));
}

function* handleSyncNotes() {
  yield delay(400);
  yield put(markAllNotesSynced());
}

export default function* rootSaga() {
  yield all([
    takeLatest(probeLiveBackendsRequested.type, handleProbeBackends),
    takeLatest(syncPendingNotesRequested.type, handleSyncNotes),
  ]);
}
