package com.teamtime.ajan.rapor;

import java.util.List;

/** Bicimden bagimsiz rapor parcasi; Markdown ve HTML ayni listeden uretilir. */
record Bolum(String baslik, String metin, List<String> sutunlar, List<List<String>> satirlar) {

    static Bolum yazi(String baslik, String metin) {
        return new Bolum(baslik, metin, List.of(), List.of());
    }
}
