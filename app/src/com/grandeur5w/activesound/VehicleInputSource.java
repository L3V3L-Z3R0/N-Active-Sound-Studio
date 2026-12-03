package com.grandeur5w.activesound;

import org.json.JSONObject;

/** An input source belongs to one reader session. Its factory and constructor perform no I/O. */
abstract class VehicleInputSource {
    abstract static class Factory {
        final String id, rpmSource, gearSource;
        final VehiclePlatforms.Powertrain powertrain;

        Factory(String id, VehiclePlatforms.Powertrain powertrain, String rpmSource, String gearSource) {
            if (id == null || id.trim().isEmpty() || powertrain == null
                    || !("measured".equals(rpmSource) || "modeled".equals(rpmSource)
                    || "mixed".equals(rpmSource))
                    || !("measured".equals(gearSource) || "modeled".equals(gearSource)
                    || "unavailable".equals(gearSource))) {
                throw new IllegalArgumentException("Invalid vehicle input contract");
            }
            this.id = id;
            this.powertrain = powertrain;
            this.rpmSource = rpmSource;
            this.gearSource = gearSource;
        }

        abstract VehicleInputSource create(VehicleReader reader, VehiclePlatforms.Platform platform);
    }

    /** Runs off the audio/UI threads, after exact platform and framework verification. */
    abstract void read() throws Exception;

    /** Idempotent, nonblocking cancellation. read() releases resources even on failure. */
    abstract void close();

    /** Optional adapter-specific details for the low-rate diagnostics sampler. */
    JSONObject diagnostics(SignalState.Snapshot values) { return new JSONObject(); }
}
