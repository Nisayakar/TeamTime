package com.teamtime.ajan.kaynak;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.Trees;

import javax.tools.*;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.function.Predicate;

/** JDK'nin derleyici agaci ile Java kaynagini ayristirir (derleme yapmaz, bagimlilik istemez). */
public final class JavaKaynakCozumleyici {

    public record TestMetodu(String sinif, String ad, boolean devreDisi, String gorunenAd) {
        public String kimlik() {
            return sinif + "#" + ad;
        }
    }

    private record Birim(CompilationUnitTree agac, SourcePositions konumlar, String icerik) {
        int satir(long konum) {
            return (int) agac.getLineMap().getLineNumber(konum);
        }
    }

    private static final Map<String, String> ESLEMELER = Map.of("GetMapping", "GET", "PostMapping", "POST",
            "PutMapping", "PUT", "DeleteMapping", "DELETE", "PatchMapping", "PATCH", "RequestMapping", "");

    public List<KaynakMetot> metotlar(String dosya, String icerik) {
        Birim birim = ayristir(icerik);
        String paket = birim.agac().getPackageName() == null ? "" : birim.agac().getPackageName().toString();
        List<KaynakMetot> sonuc = new ArrayList<>();
        for (Tree tip : birim.agac().getTypeDecls()) {
            if (tip instanceof ClassTree sinif) {
                sinifiGez(birim, paket, sinif.getSimpleName().toString(), sinif, dosya, sonuc);
            }
        }
        return sonuc;
    }

    public List<TestMetodu> testler(String icerik) {
        Birim birim = ayristir(icerik);
        List<TestMetodu> sonuc = new ArrayList<>();
        for (Tree tip : birim.agac().getTypeDecls()) {
            if (tip instanceof ClassTree sinif) {
                testleriGez(sinif.getSimpleName().toString(), sinif, false, sonuc);
            }
        }
        return sonuc;
    }

    private void testleriGez(String sinifAdi, ClassTree sinif, boolean ustDevreDisi, List<TestMetodu> sonuc) {
        boolean devreDisi = ustDevreDisi || anotasyonVar(sinif.getModifiers(), "Disabled");
        for (Tree uye : sinif.getMembers()) {
            if (uye instanceof ClassTree ic) {
                testleriGez(sinifAdi + "$" + ic.getSimpleName(), ic, devreDisi, sonuc);
            } else if (uye instanceof MethodTree m && (anotasyonVar(m.getModifiers(), "Test")
                    || anotasyonVar(m.getModifiers(), "ParameterizedTest")
                    || anotasyonVar(m.getModifiers(), "RepeatedTest"))) {
                sonuc.add(new TestMetodu(sinifAdi, m.getName().toString(),
                        devreDisi || anotasyonVar(m.getModifiers(), "Disabled"), gorunenAd(m.getModifiers())));
            }
        }
    }

    private static String gorunenAd(ModifiersTree degistiriciler) {
        return degistiriciler.getAnnotations().stream().filter(a -> anotasyonAdi(a).equals("DisplayName"))
                .flatMap(a -> argumanlar(a, "value").stream()).findFirst().orElse("");
    }

    /**
     * @param sinif dosya icindeki sinif adi; ic siniflar '$' ile ayrilir
     * @param bas   metodun (anotasyonlariyla) ilk karakteri
     */
    public record Aralik(String sinif, String ad, boolean test, int bas, int son) {
        public String kimlik() {
            return sinif + "#" + ad;
        }
    }

    /** Kaynaktaki butun metotlarin yerleri (ic siniflar dahil), kaynak sirasiyla. */
    public List<Aralik> metotAraliklari(String icerik) {
        Birim birim = ayristir(icerik);
        List<Aralik> sonuc = new ArrayList<>();
        for (Tree tip : birim.agac().getTypeDecls()) {
            if (tip instanceof ClassTree sinif) {
                araliklar(birim, sinif.getSimpleName().toString(), sinif, sonuc);
            }
        }
        return sonuc;
    }

    private static void araliklar(Birim birim, String sinifAdi, ClassTree sinif, List<Aralik> sonuc) {
        for (Tree uye : sinif.getMembers()) {
            if (uye instanceof ClassTree ic) {
                araliklar(birim, sinifAdi + "$" + ic.getSimpleName(), ic, sonuc);
            } else if (uye instanceof MethodTree m) {
                long bas = birim.konumlar().getStartPosition(birim.agac(), m);
                long son = birim.konumlar().getEndPosition(birim.agac(), m);
                if (bas >= 0 && son >= 0) {
                    sonuc.add(new Aralik(sinifAdi, m.getName().toString(), testMi(m), (int) bas, (int) son));
                }
            }
        }
    }

    private static boolean testMi(MethodTree m) {
        return anotasyonVar(m.getModifiers(), "Test") || anotasyonVar(m.getModifiers(), "ParameterizedTest")
                || anotasyonVar(m.getModifiers(), "RepeatedTest");
    }

    /** Verilen metotlari (kimlik: "Sinif#ad") kaynaktan siler. */
    public String metotlariCikar(String icerik, Set<String> kimlikler) {
        StringBuilder s = new StringBuilder(icerik);
        List<Aralik> silinecek = metotAraliklari(icerik).stream().filter(a -> kimlikler.contains(a.kimlik())).toList();
        for (int i = silinecek.size() - 1; i >= 0; i--) {
            int bas = silinecek.get(i).bas();
            while (bas > 0 && (s.charAt(bas - 1) == ' ' || s.charAt(bas - 1) == '\t')) {
                bas--;
            }
            int son = silinecek.get(i).son();
            while (son < s.length() && (s.charAt(son) == '\r' || s.charAt(son) == '\n')) {
                son++;
            }
            s.delete(bas, son);
        }
        return s.toString();
    }

    /**
     * Bir tipin kisa gorunumu: paket, bildirim, alanlar ve metot imzalari. Anotasyonlar, yorumlar, importlar ve
     * govdeler yoktur; basit get/set metotlari tek satirda toplanir.
     *
     * @param metotAlinsin hangi metotlarin imzasi yazilsin (kurucular her zaman yazilir)
     */
    public String tipOzeti(String icerik, Predicate<String> metotAlinsin) {
        Birim birim = ayristir(icerik);
        StringBuilder s = new StringBuilder();
        if (birim.agac().getPackageName() != null) {
            s.append("package ").append(birim.agac().getPackageName()).append(";\n");
        }
        for (Tree tip : birim.agac().getTypeDecls()) {
            if (tip instanceof ClassTree sinif) {
                ozetle(s, sinif, metotAlinsin, "");
            }
        }
        return s.toString();
    }

    private static void ozetle(StringBuilder s, ClassTree sinif, Predicate<String> metotAlinsin, String girinti) {
        String ad = sinif.getSimpleName().toString();
        String tur = switch (sinif.getKind()) {
            case INTERFACE -> "interface";
            case ENUM -> "enum";
            case RECORD -> "record";
            default -> "class";
        };
        s.append(girinti).append(degistirici(sinif.getModifiers())).append(tur).append(' ').append(ad);
        if (sinif.getExtendsClause() != null) {
            s.append(" extends ").append(sinif.getExtendsClause());
        }
        if (!sinif.getImplementsClause().isEmpty()) {
            s.append(tur.equals("interface") ? " extends " : " implements ").append(birlestir(sinif.getImplementsClause()));
        }
        s.append(" {\n");
        String ic = girinti + "  ";
        List<String> sabitler = new ArrayList<>();
        List<String> alanlar = new ArrayList<>();
        List<String> erisimciler = new ArrayList<>();
        StringBuilder uyeler = new StringBuilder();
        for (Tree uye : sinif.getMembers()) {
            if (uye instanceof VariableTree v) {
                if (tur.equals("enum") && String.valueOf(v.getType()).equals(ad)) {
                    sabitler.add(v.getName().toString());
                } else {
                    alanlar.add(v.getType() + " " + v.getName());
                }
            } else if (uye instanceof MethodTree m) {
                boolean kurucu = m.getName().contentEquals("<init>");
                String parametreler = m.getParameters().stream().map(p -> p.getType() + " " + p.getName())
                        .collect(java.util.stream.Collectors.joining(", "));
                if (basitErisimciMi(m)) {
                    erisimciler.add(m.getName().toString());
                } else if (kurucu || metotAlinsin.test(m.getName().toString())) {
                    uyeler.append(ic).append(degistirici(m.getModifiers()))
                            .append(kurucu ? ad : m.getReturnType() + " " + m.getName())
                            .append('(').append(parametreler).append(");\n");
                }
            } else if (uye instanceof ClassTree icSinif) {
                ozetle(uyeler, icSinif, metotAlinsin, ic);
            }
        }
        if (!sabitler.isEmpty()) {
            s.append(ic).append(String.join(", ", sabitler)).append(";\n");
        }
        if (!alanlar.isEmpty()) {
            s.append(ic).append(String.join("; ", alanlar)).append(";\n");
        }
        s.append(uyeler);
        if (!erisimciler.isEmpty()) {
            s.append(ic).append("// get/set: ").append(String.join(", ", erisimciler)).append('\n');
        }
        s.append(girinti).append("}\n");
    }

    private static String degistirici(ModifiersTree m) {
        String s = m.getFlags().stream().map(Object::toString).collect(java.util.stream.Collectors.joining(" "));
        return s.isEmpty() ? "" : s + " ";
    }

    private static String birlestir(List<? extends Tree> agaclar) {
        return agaclar.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "));
    }

    /** Controller kaynagindaki uc noktalar ve istek parametreleri. */
    public List<UcTanimi> uclar(String icerik) {
        Birim birim = ayristir(icerik);
        List<UcTanimi> sonuc = new ArrayList<>();
        for (Tree tip : birim.agac().getTypeDecls()) {
            if (!(tip instanceof ClassTree sinif)) {
                continue;
            }
            String kokYol = sinif.getModifiers().getAnnotations().stream()
                    .filter(a -> anotasyonAdi(a).equals("RequestMapping"))
                    .flatMap(a -> yollar(a).stream()).findFirst().orElse("");
            for (Tree uye : sinif.getMembers()) {
                if (uye instanceof MethodTree m) {
                    for (KaynakMetot.Endpoint e : endpointler(m, kokYol)) {
                        sonuc.add(new UcTanimi(e.httpMetodu(), e.yol(), parametreler(m)));
                    }
                }
            }
        }
        return sonuc;
    }

    private static List<UcTanimi.Parametre> parametreler(MethodTree m) {
        List<UcTanimi.Parametre> sonuc = new ArrayList<>();
        for (VariableTree p : m.getParameters()) {
            String tip = String.valueOf(p.getType());
            tip = tip.substring(tip.lastIndexOf('.', tip.indexOf('<') < 0 ? tip.length() : tip.indexOf('<')) + 1);
            for (AnnotationTree a : p.getModifiers().getAnnotations()) {
                UcTanimi.Tur tur = switch (anotasyonAdi(a)) {
                    case "PathVariable" -> UcTanimi.Tur.YOL;
                    case "RequestBody" -> UcTanimi.Tur.GOVDE;
                    case "RequestParam" -> tip.equals("MultipartFile") ? UcTanimi.Tur.PARCA : UcTanimi.Tur.SORGU;
                    default -> null;
                };
                if (tur == null) {
                    continue;
                }
                String ad = argumanlar(a, "value").stream().findFirst()
                        .or(() -> argumanlar(a, "name").stream().findFirst()).orElse(p.getName().toString());
                boolean zorunlu = argumanlar(a, "defaultValue").isEmpty() && !argumanlar(a, "required").contains("false");
                sonuc.add(new UcTanimi.Parametre(tur, ad, tip, zorunlu));
            }
        }
        return sonuc;
    }

    /** DTO kaynagindaki alanlar: ad -> tip (static alanlar haric). */
    public Map<String, String> alanlar(String icerik) {
        Birim birim = ayristir(icerik);
        Map<String, String> sonuc = new LinkedHashMap<>();
        for (Tree tip : birim.agac().getTypeDecls()) {
            if (tip instanceof ClassTree sinif) {
                for (Tree uye : sinif.getMembers()) {
                    if (uye instanceof VariableTree v
                            && !v.getModifiers().getFlags().contains(javax.lang.model.element.Modifier.STATIC)) {
                        sonuc.put(v.getName().toString(), String.valueOf(v.getType()));
                    }
                }
            }
        }
        return sonuc;
    }

    private static Birim ayristir(String icerik) {
        JavaCompiler derleyici = ToolProvider.getSystemJavaCompiler();
        if (derleyici == null) {
            throw new IllegalStateException("JDK gerekli (JRE ile kaynak ayristirilamaz).");
        }
        JavaFileObject kaynak = new SimpleJavaFileObject(URI.create("string:///Kaynak.java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean yoksay) {
                return icerik;
            }
        };
        JavacTask gorev = (JavacTask) derleyici.getTask(null, null, t -> { }, List.of("-proc:none"), null, List.of(kaynak));
        try {
            CompilationUnitTree agac = gorev.parse().iterator().next();
            return new Birim(agac, Trees.instance(gorev).getSourcePositions(), icerik);
        } catch (IOException e) {
            throw new IllegalStateException("Kaynak ayristirilamadi", e);
        }
    }

    private void sinifiGez(Birim birim, String paket, String sinifAdi, ClassTree sinif, String dosya,
                           List<KaynakMetot> sonuc) {
        String kokYol = sinif.getModifiers().getAnnotations().stream()
                .filter(a -> anotasyonAdi(a).equals("RequestMapping"))
                .flatMap(a -> yollar(a).stream()).findFirst().orElse("");
        for (Tree uye : sinif.getMembers()) {
            if (uye instanceof ClassTree ic) {
                sinifiGez(birim, paket, sinifAdi + "$" + ic.getSimpleName(), ic, dosya, sonuc);
            } else if (uye instanceof MethodTree m && m.getBody() != null) {
                long bas = birim.konumlar().getStartPosition(birim.agac(), m);
                long son = birim.konumlar().getEndPosition(birim.agac(), m);
                // Derleyicinin ekledigi (kaynakta olmayan) uyeler atlanir
                if (bas < 0 || son < 0) {
                    continue;
                }
                boolean kurucu = m.getName().contentEquals("<init>");
                sonuc.add(new KaynakMetot(paket, sinifAdi, m.getName().toString(),
                        m.getParameters().stream().map(p -> String.valueOf(p.getType())).toList(), dosya,
                        birim.satir(bas), birim.satir(son - 1), birim.icerik().substring((int) bas, (int) son),
                        basitErisimciMi(m), kurucu, endpointler(m, kokYol)));
            }
        }
    }

    /** Yalnizca "return alan;" ya da "this.alan = deger;" iceren get/set/is metotlari. */
    private static boolean basitErisimciMi(MethodTree m) {
        if (!m.getName().toString().matches("(get|set|is)[A-Z].*") || m.getBody().getStatements().size() != 1) {
            return false;
        }
        StatementTree ifade = m.getBody().getStatements().get(0);
        if (ifade instanceof ReturnTree r) {
            return m.getParameters().isEmpty()
                    && (r.getExpression() instanceof IdentifierTree || r.getExpression() instanceof MemberSelectTree);
        }
        return ifade instanceof ExpressionStatementTree e && e.getExpression() instanceof AssignmentTree a
                && a.getExpression() instanceof IdentifierTree && m.getParameters().size() == 1;
    }

    private static List<KaynakMetot.Endpoint> endpointler(MethodTree m, String kokYol) {
        List<KaynakMetot.Endpoint> sonuc = new ArrayList<>();
        for (AnnotationTree a : m.getModifiers().getAnnotations()) {
            String http = ESLEMELER.get(anotasyonAdi(a));
            if (http == null) {
                continue;
            }
            if (http.isEmpty()) {
                http = argumanlar(a, "method").stream()
                        .map(s -> s.substring(s.lastIndexOf('.') + 1)).findFirst().orElse("ANY");
            }
            List<String> altYollar = yollar(a);
            for (String alt : altYollar.isEmpty() ? List.of("") : altYollar) {
                String yol = (kokYol + (alt.isEmpty() || alt.startsWith("/") ? alt : "/" + alt)).replaceAll("//+", "/");
                sonuc.add(new KaynakMetot.Endpoint(http, yol.isEmpty() ? "/" : yol));
            }
        }
        return sonuc;
    }

    private static List<String> yollar(AnnotationTree a) {
        List<String> sonuc = argumanlar(a, "value");
        return sonuc.isEmpty() ? argumanlar(a, "path") : sonuc;
    }

    private static List<String> argumanlar(AnnotationTree a, String ad) {
        List<String> sonuc = new ArrayList<>();
        for (ExpressionTree arguman : a.getArguments()) {
            // Yalnizca sozdizimi ayristirildiginda @X("y") adsiz gelir; bu "value" demektir
            boolean adli = arguman instanceof AssignmentTree atama && atama.getVariable().toString().equals(ad);
            if (adli || ad.equals("value") && !(arguman instanceof AssignmentTree)) {
                ExpressionTree deger = adli ? ((AssignmentTree) arguman).getExpression() : arguman;
                List<? extends ExpressionTree> degerler = deger instanceof NewArrayTree dizi
                        ? dizi.getInitializers() : List.of(deger);
                for (ExpressionTree d : degerler) {
                    sonuc.add(d instanceof LiteralTree l ? String.valueOf(l.getValue()) : d.toString());
                }
            }
        }
        return sonuc;
    }

    private static String anotasyonAdi(AnnotationTree a) {
        String ad = a.getAnnotationType().toString();
        return ad.substring(ad.lastIndexOf('.') + 1);
    }

    private static boolean anotasyonVar(ModifiersTree degistiriciler, String ad) {
        return degistiriciler.getAnnotations().stream().anyMatch(a -> anotasyonAdi(a).equals(ad));
    }
}
