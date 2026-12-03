package com.grandeur5w.activesound;

import android.media.AudioManager;

/** Output lifecycle for one playback route. The priority observer uses a separate instance. */
interface VehicleAudioRoute {
    int NONE = 0;
    int GUIDANCE = 1;
    int CRITICAL = 2;

    int priorityKind() throws Exception;
    boolean recover();
    int open(AudioManager manager) throws Exception;
    boolean close();
}
