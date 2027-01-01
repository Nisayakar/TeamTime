import { useEffect, useSyncExternalStore } from "react";
import { ensureSessionChecked, getSession, subscribeToSession } from "../api";

/** Sunucudan öğrenilen oturum durumu; ilk kullanımda /profile sorulur. */
export function useSession() {
    const session = useSyncExternalStore(subscribeToSession, getSession);

    useEffect(() => {
        ensureSessionChecked();
    }, [session]);

    return session;
}
