package com.teamtime.ajan.llm;

import java.util.*;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Tek bir istemi saglayicilara sirayla sorar (Gemini -> Ollama -> yok). Basarisiz saglayici
 * sonraki istemlerde yeniden denenmez.
 */
public final class LlmZinciri {

    private final List<LlmSaglayici> kalan;
    private final Set<String> kullanilan = new LinkedHashSet<>();
    private final List<String> notlar = new ArrayList<>();

    public LlmZinciri(List<LlmSaglayici> saglayicilar) {
        this.kalan = new ArrayList<>(saglayicilar);
    }

    /** @param ayristir yanit beklenen bicimde degilse bos doner */
    public <T> Optional<T> sor(String istem, Function<String, Optional<T>> ayristir) {
        return sor(null, istem, ayristir);
    }

    /** @param sistem sistem promptu; null ise yalnizca istem gonderilir */
    public <T> Optional<T> sor(String sistem, String istem, Function<String, Optional<T>> ayristir) {
        return sorSigdirarak(sistem, sinir -> istem, ayristir);
    }

    /** @param istemKurucu denenen saglayicinin {@link LlmSaglayici#istemSiniri} degerine gore istemi kurar */
    public <T> Optional<T> sorSigdirarak(String sistem, IntFunction<String> istemKurucu,
                                         Function<String, Optional<T>> ayristir) {
        while (!kalan.isEmpty()) {
            LlmSaglayici saglayici = kalan.get(0);
            try {
                String istem = istemKurucu.apply(saglayici.istemSiniri());
                Optional<T> sonuc = ayristir.apply(sistem == null ? saglayici.sor(istem)
                        : saglayici.sor(sistem, istem));
                if (sonuc.isPresent()) {
                    kullanilan.add(saglayici.ad());
                    return sonuc;
                }
                notlar.add(saglayici.ad() + " basarisiz: yanit beklenen JSON biciminde degil");
            } catch (LlmSaglayici.LlmHatasi e) {
                notlar.add(saglayici.ad() + " basarisiz: " + e.getMessage());
            } catch (RuntimeException e) {
                // LLM kaynakli hicbir hata ajani dusurmez; mesaj istek ayrintisi tasiyabilir, yazilmaz
                notlar.add(saglayici.ad() + " basarisiz: " + e.getClass().getSimpleName());
            }
            kalan.remove(0);
        }
        return Optional.empty();
    }

    public List<String> kullanilan() {
        return List.copyOf(kullanilan);
    }

    public List<String> notlar() {
        return List.copyOf(notlar);
    }
}
