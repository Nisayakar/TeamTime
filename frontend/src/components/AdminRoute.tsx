import { useEffect, useState } from "react";
import { Navigate, Outlet, useLocation } from "react-router-dom";

import { getStoredUser, isAuthenticated, refreshSystemRole } from "../api";
import { LoadingState } from "./ui";

/**
 * Yalnızca arayüz koruması: asıl yetki kontrolü backend'de (/api/admin/** → ROLE_ADMIN).
 * Giriş yoksa giriş sayfasına, ADMIN değilse Forbidden sayfasına yönlendirir.
 */
function AdminRoute() {
    const location = useLocation();
    const [roleChecked, setRoleChecked] = useState(() => getStoredUser()?.systemRole !== undefined);

    useEffect(() => {
        if (roleChecked || !isAuthenticated()) {
            return;
        }

        // Rol bilgisi olmayan eski bir oturum: karar vermeden önce /profile'dan alınır
        let ignore = false;
        refreshSystemRole().finally(() => {
            if (!ignore) {
                setRoleChecked(true);
            }
        });

        return () => {
            ignore = true;
        };
    }, [roleChecked]);

    if (!isAuthenticated()) {
        return <Navigate to="/login" replace state={{ from: location }} />;
    }

    if (!roleChecked) {
        return <LoadingState message="Yetki kontrol ediliyor..." />;
    }

    if (getStoredUser()?.systemRole !== "ADMIN") {
        return <Navigate to="/forbidden" replace />;
    }

    return <Outlet />;
}

export default AdminRoute;
