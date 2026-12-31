package com.teamtime.ajan.uretim;

import java.nio.file.Path;
import java.util.List;

/** Paket ici konteyner komutunu ajan testlerine acar. */
public final class UretilenTestCalistiriciErisimi {

    private UretilenTestCalistiriciErisimi() {
    }

    public static List<String> komut(Path kok) {
        return new UretilenTestCalistirici(kok, kok.resolve("cp.txt"), "imaj", "test")
                .olusturKomutu("ad", "hacim");
    }
}
