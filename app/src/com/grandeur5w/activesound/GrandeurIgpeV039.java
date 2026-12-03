package com.grandeur5w.activesound;

import com.grandeur5w.systemcompat.FrameworkStateVerifier;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Installation profile for the Korean IGPE Gen5W V039 head unit with the 3.0 LPI powertrain. */
public final class GrandeurIgpeV039 {
    static final int FORWARD_GEARS = 6;

    private GrandeurIgpeV039() { }

    public static final FrameworkStateVerifier.Manifest FRAMEWORK = new FrameworkStateVerifier.Manifest(
        new FrameworkStateVerifier.Entry[]{
            new FrameworkStateVerifier.Entry("/system/framework/automotive.odex","b656aa5e553c41939d2db78f67aa7af2d166c7b1ae9923286a22160b0bc19415",5337672L),
            new FrameworkStateVerifier.Entry("/system/framework/com.hkmc.ext.hcan.odex","0395f9fa2f8105a60ced9bbae43fb70bec3fc647f41581a22cb8f301f600da51",219312L),
            new FrameworkStateVerifier.Entry("/system/framework/com.infobank.odex","54ac2cf71172315ead55480cc7d93dee62bdbb2d1cc56326407208811ab6ae5b",3407272L),
            new FrameworkStateVerifier.Entry("/system/framework/framework2.odex","2a0d079b9a8c5b4477b0c1bc7c3c25b9f3eabe5d45ab101ee34f24163c799350",1920672L),
            new FrameworkStateVerifier.Entry("/system/bin/hscand","04ad3867bfc4a7382c5c5fb5430916bcaa1646ab5cb78eacfdef6a3c72116f0f",13584L)
        },
        new FrameworkStateVerifier.Entry("/system/framework/automotive-service.jar","6464b7825e16df8a752a82780ea7c701749cd1bb81b8d82e0848df044982c8c8",313L),
        new FrameworkStateVerifier.Entry("/system/framework/automotive-service.odex","5e4319ec72975b2592f7a2302b3ab9c3c948372905f468971da31476f935620d",4931848L),
        new FrameworkStateVerifier.Entry("/system/framework/automotive-service.jar","e25a9f73c46d29218e344baf5245e8a115f5be48d9d21453c6841ca419375235",1626968L)
    );

    static VehiclePlatforms.Platform create() {
        Map<String, String> identity = new LinkedHashMap<String, String>();
        identity.put("ro.build.fingerprint", "hyundai/wp_daudioplus_hyundai_kr/wp_daudioplus_hyundai_kr:4.4.2/KVT49L/eng.vmadmin.20260902.183132:user/dev-keys");
        identity.put("ro.product.name", "wp_daudioplus_igpe21_kr");
        identity.put("ro.build.version.incremental", "eng.vmadmin.20260902.183132");
        identity.put("ro.build.version.release", "4.4.2");
        identity.put("ro.hardware", "tcc897x");
        identity.put("ro.build.product", "IGPE21.KOR.0000.V039.001.260902");
        identity.put("sys.product.partnumber", "96560G8JA0");

        return new VehiclePlatforms.Platform("igpe21-kor-v039-260902", "Grandeur IGPE 3.0 LPI",
                VehiclePlatforms.Powertrain.ICE, 19, identity, FRAMEWORK, GrandeurV039Input.FACTORY,
                FORWARD_GEARS, 0, VehicleAudioOutput.OEM_MIX_V039, VehiclePerformance.KITKAT_CPU_V1,
                Collections.singleton("1.17.1"));
    }
}
