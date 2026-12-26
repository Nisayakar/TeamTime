package com.teamtime.ajan.kapsam;

import com.teamtime.ajan.kaynak.KaynakMetot;

public record MetotKapsami(KaynakMetot metot, Durum durum, Sayac komut, Sayac dal) {
}
