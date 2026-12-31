package com.teamtime.ajan.uretim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Uretilen testte bir unit testin ihtiyac duymayacagi seyleri arar; bulursa dosya calistirilmaz.
 * Bu bir kara listedir, guvenlik siniri degildir: asil sinir {@link UretilenTestCalistirici} konteyneridir.
 */
public final class StatikDenetim {

    private static final Map<String, Pattern> YASAKLAR = new LinkedHashMap<>();

    static {
        yasak("surec calistirma", "\\bProcessBuilder\\b|\\bProcessHandle\\b|\\bRuntime\\s*\\.|\\.\\s*exec\\s*\\(");
        yasak("JVM/ortam erisimi", "\\bSystem\\s*\\.\\s*(exit|load|loadLibrary|getenv|getProperty|getProperties"
                + "|setProperty|setOut|setErr|setSecurityManager)\\b|\\bhalt\\s*\\("
                + "|\\bimport\\s+static\\s+java\\s*\\.\\s*lang\\s*\\.\\s*(System|Runtime)\\b|\\bnative\\b");
        yasak("ag", "\\bjava\\s*\\.\\s*net\\b(?!\\s*\\.\\s*(URI|URLEncoder|URLDecoder)\\b)|\\bjavax\\s*\\.\\s*net\\b"
                + "|\\b(Socket|ServerSocket|DatagramSocket|SocketChannel|ServerSocketChannel|HttpClient"
                + "|HttpURLConnection|URLConnection|InetAddress|RestTemplate|RestClient|WebClient)\\b"
                + "|\\.\\s*(openStream|openConnection)\\s*\\(");
        yasak("dosya yazma", "\\b(FileOutputStream|FileWriter|RandomAccessFile|FileChannel|TempDir)\\b"
                + "|\\bnew\\s+(java\\s*\\.\\s*io\\s*\\.\\s*)?(File|PrintWriter|PrintStream)\\s*\\("
                + "|\\bFiles\\s*\\.\\s*(write\\w*|create\\w*|delete\\w*|move|copy|new\\w*Writer|newOutputStream"
                + "|newByteChannel|set\\w+)\\b|\\bimport\\s+static\\s+java\\s*\\.\\s*nio\\s*\\.\\s*file\\b"
                + "|\\.\\s*(createNewFile|createTempFile|createTempDirectory|mkdirs?|deleteOnExit|renameTo)\\s*\\(");
        yasak("reflection", "\\bjava\\s*\\.\\s*lang\\s*\\.\\s*(reflect|invoke)\\b|\\bClass\\s*\\.\\s*forName\\b"
                + "|\\bsetAccessible\\b|\\bgetDeclared\\w+\\b|\\.\\s*get(Method|Field)\\s*\\(\\s*\""
                + "|\\b(ReflectionTestUtils|ReflectionUtils|Unsafe|MethodHandles|ClassLoader|URLClassLoader"
                + "|ScriptEngine\\w*|ToolProvider)\\b|\\bsun\\s*\\.|\\bjdk\\s*\\.\\s*internal\\b");
        yasak("veritabani/uygulama baglami", "\\b(DriverManager|SpringBootTest|DataJpaTest|WebMvcTest|Testcontainers)\\b");
    }

    private static void yasak(String ad, String desen) {
        YASAKLAR.put(ad, Pattern.compile(desen));
    }

    /** @return bos liste: dosya calistirilabilir */
    public List<String> denetle(String kaynak) {
        List<String> bulgular = new ArrayList<>();
        // Java unicode kacislarini sozcuklere ayirmadan once cozer; denetimi atlatmanin yoludur
        if (kaynak.contains("\\u")) {
            bulgular.add("unicode kacisi (\\u)");
        }
        String kod = yorumVeDizgesiz(kaynak);
        YASAKLAR.forEach((ad, desen) -> {
            Matcher m = desen.matcher(kod);
            if (m.find()) {
                bulgular.add(ad + ": " + m.group().trim());
            }
        });
        return bulgular;
    }

    /** Yorumlar silinir, dizge iceriklari bosaltilir: aciklamadaki "socket" kelimesi ihlal sayilmasin. */
    static String yorumVeDizgesiz(String s) {
        StringBuilder sonuc = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (s.startsWith("//", i)) {
                int son = s.indexOf('\n', i);
                i = son < 0 ? s.length() : son;
            } else if (s.startsWith("/*", i)) {
                int son = s.indexOf("*/", i + 2);
                i = son < 0 ? s.length() : son + 2;
                sonuc.append(' ');
            } else if (c == '"' || c == '\'') {
                String bitis = s.startsWith("\"\"\"", i) ? "\"\"\"" : String.valueOf(c);
                int j = i + bitis.length();
                while (j < s.length() && !s.startsWith(bitis, j)) {
                    j += s.charAt(j) == '\\' ? 2 : 1;
                }
                sonuc.append(c).append(c);
                i = j + bitis.length();
            } else {
                sonuc.append(c);
                i++;
            }
        }
        return sonuc.toString();
    }
}
