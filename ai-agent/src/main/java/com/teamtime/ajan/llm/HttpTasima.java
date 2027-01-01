package com.teamtime.ajan.llm;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/** HTTP cagrisi; testlerde sahtesi verilir. */
@FunctionalInterface
public interface HttpTasima {

    /** @param cerezler yanitin Set-Cookie basliklari */
    record Yanit(int durum, String govde, List<String> cerezler) {

        public Yanit(int durum, String govde) {
            this(durum, govde, List.of());
        }
    }

    Yanit gonder(HttpRequest istek) throws IOException, InterruptedException;

    static HttpTasima gercek() {
        HttpClient istemci = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        return istek -> {
            HttpResponse<String> y = istemci.send(istek, HttpResponse.BodyHandlers.ofString());
            return new Yanit(y.statusCode(), y.body(), y.headers().allValues("Set-Cookie"));
        };
    }
}
