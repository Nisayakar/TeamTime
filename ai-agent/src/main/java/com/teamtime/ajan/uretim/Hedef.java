package com.teamtime.ajan.uretim;

import com.teamtime.ajan.kapsam.MetotKapsami;

import java.util.List;

/**
 * @param eksikSatirlar     hic calismayan satirlar
 * @param eksikDalSatirlari en az bir dali calismayan satirlar
 */
public record Hedef(MetotKapsami kapsam, List<Integer> eksikSatirlar, List<Integer> eksikDalSatirlari) {

    public String kimlik() {
        return kapsam.metot().kimlik();
    }
}
