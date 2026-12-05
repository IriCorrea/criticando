import { Navigate, Route, Routes } from "react-router-dom";
import { useSession } from "./auth/SessionContext";
import { DashboardPage } from "./pages/DashboardPage";
import { LoginPage } from "./pages/LoginPage";
import { MuralPage } from "./pages/MuralPage";

function ProtectedDashboard() {
  const { isAuthenticated } = useSession();
  return isAuthenticated ? <DashboardPage /> : <Navigate to="/login" replace />;
}

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/login" replace />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/dashboard" element={<ProtectedDashboard />} />
      <Route path="/admin" element={<ProtectedDashboard />} />
      <Route path="/mural/:publicSlug" element={<MuralPage />} />
      <Route path="*" element={<Navigate to="/login" replace />} />
    </Routes>
  );
}
