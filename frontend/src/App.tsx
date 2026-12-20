import React from "react";
import { useSelector } from "react-redux";
import { Layout } from "./components/Layout";
import { RerouteModal } from "./components/RerouteModal";
import { AllocationPage } from "./pages/AllocationPage";
import { AuditVerifierPage } from "./pages/AuditVerifierPage";
import { DashboardPage } from "./pages/DashboardPage";
import { ParamedicPwaPage } from "./pages/ParamedicPwaPage";
import { ReadinessPage } from "./pages/ReadinessPage";
import { WarRoomPage } from "./pages/WarRoomPage";
import type { RootState } from "./store";

export const App: React.FC = () => {
  const activeTab = useSelector((s: RootState) => s.auth.activeTab);

  return (
    <Layout>
      {activeTab === "dashboard" && <DashboardPage />}
      {activeTab === "war-room" && <WarRoomPage />}
      {activeTab === "allocations" && <AllocationPage />}
      {activeTab === "readiness" && <ReadinessPage />}
      {activeTab === "audit" && <AuditVerifierPage />}
      {activeTab === "paramedic" && <ParamedicPwaPage />}
      <RerouteModal />
    </Layout>
  );
};

export default App;
