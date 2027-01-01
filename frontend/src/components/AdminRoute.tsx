import { Navigate, Outlet, useLocation } from "react-router-dom";

import { useSession } from "../hooks/useSession";
import { LoadingState } from "./ui";

/**
 * Yalnızca arayüz koruması: asıl yetki kontrolü backend'de (/api/admin/** → ROLE_ADMIN).
 * Giriş yoksa giriş sayfasına, ADMIN değilse Forbidden sayfasına yönlendirir.
 * Rol, tarayıcıda saklanan kullanıcı bilgisinden değil sunucunun yanıtından alınır.
 */
function AdminRoute() {
    const location = useLocation();
    const { status, systemRole } = useSession();

    if (status === "checking") {
        return <LoadingState message="Yetki kontrol ediliyor..." />;
    }

    if (status === "anonymous") {
        return <Navigate to="/login" replace state={{ from: location }} />;
    }

    if (systemRole !== "ADMIN") {
        return <Navigate to="/forbidden" replace />;
    }

    return <Outlet />;
}

export default AdminRoute;
