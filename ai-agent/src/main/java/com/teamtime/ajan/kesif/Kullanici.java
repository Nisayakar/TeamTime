package com.teamtime.ajan.kesif;

/** Ajanin E2E ortaminda olusturdugu (ya da admin olarak kullandigi) hesap. */
record Kullanici(String etiket, long id, String eposta, String sifre, String kullaniciAdi, String jeton) {
    @Override
    public String toString() {
        return etiket;
    }
}
