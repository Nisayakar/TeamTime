package com.teamtime.ajan.hata;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

/** Surefire ve vitest'in urettigi JUnit XML raporlarindaki basarisiz testler. */
public final class TestSonucuOkuyucu {

    /** @param tur failure ya da error */
    public record Basarisiz(String sinif, String test, String tur, String mesaj, String yigin) {
        public String kimlik() {
            return sinif + "#" + test;
        }
    }

    private static final DateTimeFormatter BICIM =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    public record Sonuc(int rapor, int test, List<Basarisiz> basarisiz, List<String> notlar) {
    }

    /** En yeni rapordan bu kadar eski bir rapor, onceki bir kosudan kalmis olabilir. */
    private static final Duration ESKI_SINIRI = Duration.ofMinutes(15);

    public Sonuc oku(List<Path> klasorler) throws IOException {
        List<Basarisiz> basarisiz = new ArrayList<>();
        List<String> notlar = new ArrayList<>();
        int rapor = 0;
        int test = 0;
        Instant enYeni = Instant.MIN;
        Map<Path, Instant> basarisizRaporlar = new LinkedHashMap<>();
        for (Path klasor : klasorler) {
            if (!Files.exists(klasor)) {
                notlar.add("Rapor klasoru yok: " + klasor);
                continue;
            }
            List<Path> dosyalar;
            try (Stream<Path> akis = Files.walk(klasor)) {
                dosyalar = akis.filter(p -> p.getFileName().toString().endsWith(".xml")).sorted().toList();
            }
            for (Path dosya : dosyalar) {
                Element kok;
                try (InputStream in = Files.newInputStream(dosya)) {
                    kok = fabrika().newDocumentBuilder().parse(in).getDocumentElement();
                } catch (SAXException | ParserConfigurationException e) {
                    notlar.add("XML okunamadi: " + dosya.getFileName());
                    continue;
                }
                if (!kok.getTagName().startsWith("testsuite")) {
                    continue;
                }
                rapor++;
                Instant zaman = Files.getLastModifiedTime(dosya).toInstant();
                enYeni = zaman.isAfter(enYeni) ? zaman : enYeni;
                NodeList durumlar = kok.getElementsByTagName("testcase");
                test += durumlar.getLength();
                for (int i = 0; i < durumlar.getLength(); i++) {
                    Element t = (Element) durumlar.item(i);
                    for (Node c = t.getFirstChild(); c != null; c = c.getNextSibling()) {
                        if (c instanceof Element e && (e.getTagName().equals("failure")
                                || e.getTagName().equals("error"))) {
                            basarisiz.add(new Basarisiz(t.getAttribute("classname"), t.getAttribute("name"),
                                    e.getTagName(), e.getAttribute("message"), e.getTextContent().strip()));
                            basarisizRaporlar.put(dosya, zaman);
                            break;
                        }
                    }
                }
            }
        }
        for (var r : basarisizRaporlar.entrySet()) {
            if (Duration.between(r.getValue(), enYeni).compareTo(ESKI_SINIRI) > 0) {
                notlar.add("Dikkat: " + r.getKey().getFileName() + " eski bir kosudan kalmis olabilir ("
                        + BICIM.format(r.getValue()) + ").");
            }
        }
        return new Sonuc(rapor, test, basarisiz, notlar);
    }

    private static DocumentBuilderFactory fabrika() throws ParserConfigurationException {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        // Dis varlik okunmaz
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return f;
    }
}
