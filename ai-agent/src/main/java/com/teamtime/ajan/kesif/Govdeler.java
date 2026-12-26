package com.teamtime.ajan.kesif;

import java.util.*;

/** DTO alanlarindan gecerli bir ornek govde ve bozuk turevlerini uretir. */
final class Govdeler {

    record Bozuk(String ad, Istemci.Govde govde) {
    }

    private Govdeler() {
    }

    /** @param kimlikler userId gibi alanlara konacak degerler */
    static Map<String, Object> gecerli(Map<String, String> alanlar, String ek, Map<String, Object> kimlikler) {
        Map<String, Object> g = new LinkedHashMap<>();
        alanlar.forEach((ad, tip) -> g.put(ad, kimlikler.containsKey(ad) ? kimlikler.get(ad) : deger(ad, tip, ek)));
        return g;
    }

    private static Object deger(String ad, String tip, String ek) {
        String a = ad.toLowerCase(Locale.ROOT);
        if (a.equals("email")) {
            return "bozuk-" + ek + "@ornek.test";
        }
        if (a.contains("password")) {
            return "Ajan!parola1";
        }
        if (a.equals("username")) {
            return "bozuk_" + ek;
        }
        if (a.equals("code")) {
            return "123456";
        }
        if (a.equals("status")) {
            return "BEKLIYOR";
        }
        if (a.equals("priority")) {
            return "MEDIUM";
        }
        if (a.equals("role")) {
            return tip.equals("SystemRole") ? "USER" : "MEMBER";
        }
        if (a.endsWith("date")) {
            return a.startsWith("end") ? "2030-12-31" : "2030-01-01";
        }
        if (tip.startsWith("List")) {
            return List.of();
        }
        if (tip.equals("Long") || tip.equals("long") || tip.equals("Integer")) {
            return null;
        }
        return "Ajan " + ek;
    }

    /** Govde bekleyen uc noktalar icin: bos, bozuk JSON, yanlis tip ve tek alani bozulmus govdeler. */
    static List<Bozuk> bozuklar(Map<String, Object> gecerli, Map<String, String> alanlar) {
        List<Bozuk> s = new ArrayList<>();
        s.add(new Bozuk("govdesiz", null));
        s.add(new Bozuk("bos govde", Istemci.Govde.ham("application/json", "")));
        s.add(new Bozuk("yarim JSON", Istemci.Govde.ham("application/json", "{")));
        s.add(new Bozuk("bos nesne", Istemci.Govde.ham("application/json", "{}")));
        s.add(new Bozuk("dizi", Istemci.Govde.ham("application/json", "[]")));
        s.add(new Bozuk("null", Istemci.Govde.ham("application/json", "null")));
        s.add(new Bozuk("yanlis icerik tipi", Istemci.Govde.ham("text/plain", "metin")));
        alanlar.forEach((ad, tip) -> {
            s.add(new Bozuk(ad + "=null", degistir(gecerli, ad, null)));
            s.add(new Bozuk(ad + "=nesne", degistir(gecerli, ad, Map.of("x", 1))));
            if (tip.equals("String")) {
                s.add(new Bozuk(ad + "=5000 karakter", degistir(gecerli, ad,
                        ad.equalsIgnoreCase("email") ? "a".repeat(5000) + "@ornek.test" : "a".repeat(5000))));
                s.add(new Bozuk(ad + "=bos metin", degistir(gecerli, ad, "")));
                s.add(new Bozuk(ad + "=NUL karakteri", degistir(gecerli, ad, "a\u0000b")));
            } else if (tip.equals("Long")) {
                s.add(new Bozuk(ad + "=olmayan id", degistir(gecerli, ad, 999999999L)));
                s.add(new Bozuk(ad + "=metin", degistir(gecerli, ad, "abc")));
            } else if (tip.startsWith("List")) {
                s.add(new Bozuk(ad + "=[olmayan id]", degistir(gecerli, ad, List.of(999999999L))));
                s.add(new Bozuk(ad + "=[null]", degistir(gecerli, ad, Collections.singletonList(null))));
            } else {
                s.add(new Bozuk(ad + "=gecersiz deger", degistir(gecerli, ad, "gecersiz-deger")));
            }
        });
        return s;
    }

    private static Istemci.Govde degistir(Map<String, Object> g, String ad, Object yeni) {
        Map<String, Object> kopya = new LinkedHashMap<>(g);
        kopya.put(ad, yeni);
        return Istemci.Govde.json(kopya);
    }
}
