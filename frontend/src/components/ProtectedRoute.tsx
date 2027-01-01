import { Navigate, Outlet, useLocation } from "react-router-dom";

import { useSession } from "../hooks/useSession";
import { LoadingState } from "./ui";

function ProtectedRoute() {
    const location = useLocation();
    const { status } = useSession();

    if (status === "checking") {
        return <LoadingState message="Oturum kontrol ediliyor..." />;
    }

    if (status === "anonymous") {
        return <Navigate to="/login" replace state={{ from: location }} />;
    }

    return <Outlet />;
}

export default ProtectedRoute;
