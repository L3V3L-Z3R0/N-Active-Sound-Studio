package com.grandeur5w.activesound;

/** Optional scheduling policy selected by the installed-vehicle profile. */
enum VehiclePerformance {
    STANDARD("standard"),
    KITKAT_CPU_V1("kitkat-cpu-v1");

    final String id;

    VehiclePerformance(String id) {
        this.id = id;
    }
}
