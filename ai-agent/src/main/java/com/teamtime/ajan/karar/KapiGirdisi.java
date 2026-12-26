package com.teamtime.ajan.karar;

import java.util.List;

/**
 * Kurallarin gordugu veri. null olan liste "olculemedi" demektir.
 *
 * @param gerileyenler onceki kosuya gore kapsami dusen metot/oranlar (null: onceki kosu yok)
 */
public record KapiGirdisi(List<String> hicKapsanmayanOnemli, List<String> testEdilmemisDegisiklik,
                          List<String> gerileyenler, List<String> silinenTestler, List<String> unitTestiOlmayan,
                          List<String> kesifIhlalleri) {
}
