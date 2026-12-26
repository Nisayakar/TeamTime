package com.teamtime.ajan.kapsam;

public enum Durum {
    TAM("tam"),
    KISMEN("kismen"),
    HIC("hic kapsanmiyor"),
    /** Kaynakta var ama raporda yok: rapor eski ya da sinif derlenmemis. Test edilmemis sayilir. */
    RAPORDA_YOK("raporda yok"),
    /** Paket rapora hic alinmamis ya da rapor yok: karar verilemez. */
    BILINMIYOR("bilinmiyor");

    private final String ad;

    Durum(String ad) {
        this.ad = ad;
    }

    public String ad() {
        return ad;
    }

    public boolean testEdilmemis() {
        return this == HIC || this == RAPORDA_YOK;
    }
}
