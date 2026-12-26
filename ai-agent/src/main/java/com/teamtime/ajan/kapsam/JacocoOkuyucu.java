package com.teamtime.ajan.kapsam;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class JacocoOkuyucu {

    public JacocoRaporu oku(Path dosya) throws IOException {
        try (InputStream akis = Files.newInputStream(dosya)) {
            return oku(akis);
        }
    }

    public JacocoRaporu oku(InputStream akis) throws IOException {
        Element kok;
        try {
            DocumentBuilderFactory fabrika = DocumentBuilderFactory.newInstance();
            // report.dtd dosyasi aranmaz, dis varliklar cozulmez
            fabrika.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            fabrika.setFeature("http://xml.org/sax/features/external-general-entities", false);
            fabrika.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            kok = fabrika.newDocumentBuilder().parse(akis).getDocumentElement();
        } catch (Exception e) {
            throw new IOException("JaCoCo XML okunamadi: " + e.getMessage(), e);
        }
        Map<String, List<JacocoRaporu.Metot>> siniflar = new LinkedHashMap<>();
        Map<String, Map<Integer, JacocoRaporu.Satir>> satirlar = new HashMap<>();
        var paketler = kok.getElementsByTagName("package");
        for (int i = 0; i < paketler.getLength(); i++) {
            Element paket = (Element) paketler.item(i);
            for (Element sinif : cocuklar(paket, "class")) {
                List<JacocoRaporu.Metot> metotlar = new ArrayList<>();
                for (Element m : cocuklar(sinif, "method")) {
                    Map<String, Sayac> s = sayaclar(m);
                    metotlar.add(new JacocoRaporu.Metot(m.getAttribute("name"), m.getAttribute("desc"),
                            sayi(m, "line"), s.getOrDefault("INSTRUCTION", Sayac.BOS),
                            s.getOrDefault("BRANCH", Sayac.BOS), s.getOrDefault("LINE", Sayac.BOS)));
                }
                siniflar.put(sinif.getAttribute("name"), metotlar);
            }
            for (Element kaynak : cocuklar(paket, "sourcefile")) {
                Map<Integer, JacocoRaporu.Satir> harita = new HashMap<>();
                for (Element l : cocuklar(kaynak, "line")) {
                    harita.put(sayi(l, "nr"), new JacocoRaporu.Satir(sayi(l, "mi"), sayi(l, "ci"), sayi(l, "mb")));
                }
                satirlar.put(paket.getAttribute("name") + "/" + kaynak.getAttribute("name"), harita);
            }
        }
        return new JacocoRaporu(siniflar, satirlar, sayaclar(kok));
    }

    private static List<Element> cocuklar(Element ust, String etiket) {
        List<Element> sonuc = new ArrayList<>();
        for (Node n = ust.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals(etiket)) {
                sonuc.add(e);
            }
        }
        return sonuc;
    }

    private static Map<String, Sayac> sayaclar(Element ust) {
        Map<String, Sayac> sonuc = new LinkedHashMap<>();
        for (Element c : cocuklar(ust, "counter")) {
            sonuc.put(c.getAttribute("type"), new Sayac(sayi(c, "missed"), sayi(c, "covered")));
        }
        return sonuc;
    }

    private static int sayi(Element e, String ozellik) {
        String deger = e.getAttribute(ozellik);
        return deger.isEmpty() ? 0 : Integer.parseInt(deger);
    }
}
