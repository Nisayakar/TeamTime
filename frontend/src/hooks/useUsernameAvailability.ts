import { useEffect, useState } from "react";
import { apiFetch } from "../api";

const USERNAME_PATTERN = /^[a-z0-9_.]{3,30}$/;

/**
 * Yazılan kullanıcı adının uygunluğunu 400 ms bekledikten sonra sorar.
 * Ad değişince önceki istek iptal edilir; sonuç yalnızca sorulduğu ad hâlâ ekrandaysa döner.
 * skippedUsername verilen ad (ör. kullanıcının kendi adı) sorulmaz; enabled false iken hiç sorulmaz.
 */
export function useUsernameAvailability(username: string, { enabled = true, skippedUsername = "" } = {}) {
    const trimmed = username.trim().toLowerCase();
    const name = enabled
        && USERNAME_PATTERN.test(trimmed)
        && trimmed !== skippedUsername.trim().toLowerCase()
        ? trimmed
        : null;

    // available null: yanıt alınamadı
    const [result, setResult] = useState<{ name: string; available: boolean | null } | null>(null);

    useEffect(() => {
        setResult(null);

        if (name === null) {
            return;
        }

        const controller = new AbortController();

        const timerId = window.setTimeout(async () => {
            let available: boolean | null = null;

            try {
                const response = await apiFetch(
                    `/users/username-availability?username=${encodeURIComponent(name)}`,
                    { signal: controller.signal }
                );

                if (response.ok) {
                    available = (await response.json()).available;
                }
            } catch {
                // İptal ya da ağ hatası: kullanıcıya bir şey gösterilmez
            }

            if (!controller.signal.aborted) {
                setResult({ name, available });
            }
        }, 400);

        return () => {
            window.clearTimeout(timerId);
            controller.abort();
        };
    }, [name]);

    const isCurrent = name !== null && result?.name === name;

    return {
        isCheckingUsername: name !== null && !isCurrent,
        usernameAvailable: isCurrent ? result.available : null
    };
}
