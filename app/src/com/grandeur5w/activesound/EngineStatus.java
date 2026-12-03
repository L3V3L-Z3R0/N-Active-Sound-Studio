package com.grandeur5w.activesound;

/** Immutable UI-facing observation; no Activity or persisted ON state. */
public final class EngineStatus {
    public final boolean running, preparing;
    public final String message;
    public final SignalState.Snapshot signals;
    EngineStatus(boolean on, boolean pending, String text, SignalState.Snapshot input) {
        running=on; preparing=pending; message=text; signals=input;
    }
    static EngineStatus idle() { return new EngineStatus(false,false,"꺼짐 · 켜기 버튼으로 시작하세요",null); }
}
