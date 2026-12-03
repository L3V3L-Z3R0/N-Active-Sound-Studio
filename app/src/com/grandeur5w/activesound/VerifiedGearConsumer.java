package com.grandeur5w.activesound;
/** Restrict routing to the actual V039 outer framing and the observed 5E/5F table. */
public final class VerifiedGearConsumer implements HscanFrameDecoder.Sink {
    private final LiveModel model;
    public long matchingFrames,selectorRecords,currentRecords,brakeRecords;
    public VerifiedGearConsumer(LiveModel value){model=value;}
    public void batch(int sender,int receiver,int type,int function,boolean fd,boolean complete,int count,byte[] bytes,int offset,long at){
        if(sender!=0x0b||receiver!=0x8e||type!=1||function!=0x8bc7||fd||!complete)return;
        model.stream(at);matchingFrames++;int p=offset+3;for(int n=0;n<count;n++){int fn=bytes[p++]&255,length=bytes[p++]&255;
            if(length==8){if(fn==Esp12Candidate.FUNCTION){Esp12Candidate b=Esp12Candidate.decode(fn,bytes,p,length);if(b!=null){model.chassis(b,at);brakeRecords++;}}
                if(fn==0x5e){model.selector(bytes[p+1]&15,at);selectorRecords++;}else if(fn==0x5f){model.current(bytes[p+1]&15,at);currentRecords++;}}
            p+=length;}
    }
    public void onFrame(HscanFrameDecoder.Frame f){
        if(f.sender!=0x0b||f.receiver!=0x8e||f.type!=1||f.function!=0x8bc7||f.canFdHypothesis||!f.completeBatch)return;
        model.stream(f.completedArrivalNs);matchingFrames++;
        for(HscanFrameDecoder.Record r:f.records){
            if(r.length!=8)continue;
            if(r.micomFunction==Esp12Candidate.FUNCTION){Esp12Candidate brake=Esp12Candidate.decode(r.micomFunction,r.payloadBytes());if(brake!=null){model.chassis(brake,f.completedArrivalNs);brakeRecords++;}}
            if(r.micomFunction==0x5e){model.selector(r.payloadBytes()[1]&15,f.completedArrivalNs);selectorRecords++;}
            else if(r.micomFunction==0x5f){model.current(r.payloadBytes()[1]&15,f.completedArrivalNs);currentRecords++;}
        }
    }
}
