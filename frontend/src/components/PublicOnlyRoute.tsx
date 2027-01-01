import { Navigate, Outlet } from "react-router-dom";

import { useSession } from "../hooks/useSession";
import { LoadingState } from "./ui";

function PublicOnlyRoute() {
    const { status } = useSession();

    if (status === "checking") {
        return <LoadingState message="Oturum kontrol ediliyor..." />;
    }

    if (status === "authenticated") {
        return <Navigate to="/dashboard" replace />;
    }

    return <Outlet />;
}

export default PublicOnlyRoute;
