package com.teamtime.ajan;

import com.teamtime.ajan.kapsam.*;
import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;
import com.teamtime.ajan.kaynak.KaynakMetot;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class KapsamTests {

    private static final String KAYNAK = """
            package com.teamtime.service;

            public class OrnekService {
                private String ad;

                public OrnekService() {
                }

                public String getAd() {
                    return ad;
                }

                public String getRapor(int n) {
                    return ad.repeat(n);
                }

                public void testsiz() {
                    ad = "x";
                }

                public void lambdali() {
                    Runnable r = () -> ad = "y";
                }

                public void yeni() {
                    ad = "z";
                }
            }
            """;

    private static final String XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE report PUBLIC "-//JACOCO//DTD Report 1.1//EN" "report.dtd">
            <report name="x">
             <package name="com/teamtime/service">
              <class name="com/teamtime/service/OrnekService" sourcefilename="OrnekService.java">
               <method name="getRapor" desc="(I)Ljava/lang/String;" line="14">
                <counter type="INSTRUCTION" missed="0" covered="5"/></method>
               <method name="testsiz" desc="()V" line="18">
                <counter type="INSTRUCTION" missed="4" covered="0"/></method>
               <method name="lambdali" desc="()V" line="22">
                <counter type="INSTRUCTION" missed="0" covered="3"/></method>
               <method name="lambda$lambdali$0" desc="()V" line="22">
                <counter type="INSTRUCTION" missed="4" covered="0"/></method>
              </class>
              <sourcefile name="OrnekService.java"><line nr="18" mi="4" ci="0" mb="0" cb="0"/></sourcefile>
             </package>
             <counter type="INSTRUCTION" missed="8" covered="8"/>
            </report>
            """;

    private final List<KaynakMetot> metotlar =
            new JavaKaynakCozumleyici().metotlar("backend/src/main/java/com/teamtime/service/OrnekService.java", KAYNAK);

    private static JacocoRaporu rapor(String xml) throws IOException {
        return new JacocoOkuyucu().oku(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void jacocoXmlAyristirilir() throws IOException {
        JacocoRaporu r = rapor(XML);
        assertEquals(4, r.siniflar().get("com/teamtime/service/OrnekService").size());
        assertEquals(50.0, r.toplamlar().get("INSTRUCTION").yuzde());
        assertTrue(r.satirlar().get("com/teamtime/service/OrnekService.java").get(18).hicCalismadi());
        assertTrue(r.paketVar("com/teamtime/service"));
    }

    @Test
    void bozukXmlHataVerir() {
        assertThrows(IOException.class, () -> rapor("<report><package"));
    }

    @Test
    void metotlarRaporlaEslesirVeLambdaUstMetodaEklenir() throws IOException {
        Map<String, Durum> durum = new KapsamEslestirici().eslestir(metotlar, rapor(XML)).stream()
                .filter(k -> !k.metot().kurucu())
                .collect(Collectors.toMap(k -> k.metot().ad(), MetotKapsami::durum));
        assertEquals(Durum.TAM, durum.get("getRapor"));
        assertEquals(Durum.HIC, durum.get("testsiz"));
        assertEquals(Durum.KISMEN, durum.get("lambdali"));
        assertEquals(Durum.RAPORDA_YOK, durum.get("yeni"), "rapordan sonra eklenen metot test edilmemis sayilir");
        assertTrue(durum.get("yeni").testEdilmemis());
    }

    @Test
    void raporYoksaDurumBilinmiyor() {
        assertTrue(new KapsamEslestirici().eslestir(metotlar, null).stream()
                .allMatch(k -> k.durum() == Durum.BILINMIYOR));
    }

    @Test
    void filtreKurucuVeBasitErisimciyiAtarAmaGetAdliIsMantiginiTutar() {
        FiltreKurallari filtre = new FiltreKurallari();
        Map<String, FiltreKurallari.Grup> grup = metotlar.stream()
                .collect(Collectors.toMap(KaynakMetot::ad, filtre::grup));
        assertEquals(FiltreKurallari.Grup.YOK_SAY, grup.get("<init>"));
        assertEquals(FiltreKurallari.Grup.YOK_SAY, grup.get("getAd"));
        assertEquals(FiltreKurallari.Grup.ONEMLI, grup.get("getRapor"));
    }

    @Test
    void veriPaketleriYokSayilirExceptionHandlerSayilmaz() {
        FiltreKurallari filtre = new FiltreKurallari();
        JavaKaynakCozumleyici c = new JavaKaynakCozumleyici();
        var dto = c.metotlar("A.java", "package com.teamtime.dto; class A { void f() { } }").get(0);
        var isleyici = c.metotlar("G.java",
                "package com.teamtime.exception; class GlobalExceptionHandler { void f() { } }").get(0);
        var kok = c.metotlar("B.java", "package com.teamtime; class B { void f() { } }").get(0);
        assertEquals(FiltreKurallari.Grup.YOK_SAY, filtre.grup(dto));
        assertEquals(FiltreKurallari.Grup.DIGER, filtre.grup(isleyici));
        assertEquals(FiltreKurallari.Grup.DIGER, filtre.grup(kok));
    }

    @Test
    void endpointlerSinifVeMetotYolundanCikar() {
        var m = new JavaKaynakCozumleyici().metotlar("C.java", """
                package com.teamtime.controller;
                @RequestMapping("/api/tasks")
                class C {
                    @GetMapping("/{id}") void a() { }
                    @PostMapping void b() { }
                    @RequestMapping(value = "x", method = RequestMethod.PUT) void c() { }
                }
                """);
        assertEquals(new KaynakMetot.Endpoint("GET", "/api/tasks/{id}"), m.get(0).endpointler().get(0));
        assertEquals(new KaynakMetot.Endpoint("POST", "/api/tasks"), m.get(1).endpointler().get(0));
        assertEquals(new KaynakMetot.Endpoint("PUT", "/api/tasks/x"), m.get(2).endpointler().get(0));
    }

    @Test
    void frontendKapsamiJsonVeLcovdanOkunur() throws IOException {
        var okuyucu = new FrontendKapsamOkuyucuErisimi();
        FrontendKapsami json = okuyucu.json("""
                {"C:\\\\p\\\\frontend\\\\src\\\\api.ts":{
                 "statementMap":{"0":{"start":{"line":2}},"1":{"start":{"line":5}}},"s":{"0":1,"1":0},
                 "fnMap":{"0":{"name":"topla","loc":{"start":{"line":4},"end":{"line":6}}}},"f":{"0":0}}}
                """);
        assertEquals("frontend/src/api.ts", json.dosyalar().get(0).yol());
        assertEquals("topla", json.dosyalar().get(0).kapsanmayanlar().get(0).ad());
        assertEquals(List.of(5), json.dosyalar().get(0).hicCalismayanSatirlar());

        FrontendKapsami lcov = okuyucu.lcov(List.of("SF:src\\api.ts", "FN:4,topla", "FNDA:0,topla", "DA:2,1",
                "DA:5,0", "end_of_record"));
        assertEquals("frontend/src/api.ts", lcov.dosyalar().get(0).yol());
        assertEquals("topla", lcov.dosyalar().get(0).kapsanmayanlar().get(0).ad());
        assertEquals(50.0, lcov.satirToplami().yuzde());
    }
}
