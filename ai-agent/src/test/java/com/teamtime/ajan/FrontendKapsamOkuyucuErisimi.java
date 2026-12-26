package com.teamtime.ajan;

import com.teamtime.ajan.kapsam.FrontendKapsamOkuyucu;
import com.teamtime.ajan.kapsam.FrontendKapsami;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Testlerde coverage icerigini gecici klasore yazip genel oku() yolundan okutur. */
class FrontendKapsamOkuyucuErisimi {

    FrontendKapsami json(String icerik) throws IOException {
        return oku("coverage-final.json", icerik);
    }

    FrontendKapsami lcov(List<String> satirlar) throws IOException {
        return oku("lcov.info", String.join("\n", satirlar));
    }

    private FrontendKapsami oku(String ad, String icerik) throws IOException {
        Path klasor = Files.createTempDirectory("kapsam");
        Path dosya = klasor.resolve(ad);
        Files.writeString(dosya, icerik);
        try {
            return new FrontendKapsamOkuyucu().oku(klasor).orElseThrow();
        } finally {
            Files.delete(dosya);
            Files.delete(klasor);
        }
    }
}
