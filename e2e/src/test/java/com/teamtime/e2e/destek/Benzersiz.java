package com.teamtime.e2e.destek;

import java.util.UUID;

/** Testlerin oluşturduğu takım, proje ve görev adlarını benzersiz yapar. */
public final class Benzersiz {

    private Benzersiz() {
    }

    public static String ad(String onEk) {
        return onEk + " " + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
