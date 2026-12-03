package com.grandeur5w.activesound;

/** Couples an Android PCM stream with the matching head-unit routing and priority protocol. */
enum VehicleAudioOutput {
    OEM_MIX_V039("oem-mix-v039", 9) {
        @Override VehicleAudioRoute newRoute(SoundLog log) {
            return new OemMixRoute(log);
        }
    };

    final String id;
    final int pcmStream;

    VehicleAudioOutput(String id, int pcmStream) {
        this.id = id;
        this.pcmStream = pcmStream;
    }

    abstract VehicleAudioRoute newRoute(SoundLog log);
}
