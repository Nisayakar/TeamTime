import "@testing-library/jest-dom/vitest";
import { cleanup, configure } from "@testing-library/react";
import { afterEach, vi } from "vitest";

// findBy*/waitFor varsayılan 1 sn; yüklü makinede render + fetch bu süreyi aşabiliyor.
configure({ asyncUtilTimeout: 5000 });

afterEach(async () => {
    cleanup();
    try {
        // Oturum durumu modülde tutulur; api'yi taklit eden dosyalarda sıfırlanacak bir şey yoktur
        (await import("../api")).resetSessionForTests();
    } catch {
        // vi.mock("../api")
    }
    localStorage.clear();
    vi.clearAllMocks();
    vi.unstubAllGlobals();
    vi.useRealTimers();
});
