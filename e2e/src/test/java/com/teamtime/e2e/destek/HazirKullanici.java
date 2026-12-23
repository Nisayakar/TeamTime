package com.teamtime.e2e.destek;

/** API ile hazırlanmış, giriş yapılabilir kullanıcı: bilgileri, kimliği ve API oturum anahtarı. */
public record HazirKullanici(TestKullanicisi bilgi, long id, String jeton) {

    public String eposta() {
        return bilgi.eposta();
    }

    public String sifre() {
        return bilgi.sifre();
    }

    public String kullaniciAdi() {
        return bilgi.kullaniciAdi();
    }

    public String adSoyad() {
        return bilgi.ad() + " " + bilgi.soyad();
    }
}
