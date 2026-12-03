package com.grandeur5w.activesound;
/** Consume the newest observation after a VM pause; never replay a queue of overdue control ticks. */
final class ControlPacer {
 long previous=-1,maxGapNs,coalesced;double elapsed=.02;
 boolean due(long now){if(previous>=0&&now>=previous&&now-previous<10000000L){coalesced++;return false;}long gap=previous<0||now<previous?20000000L:now-previous;maxGapNs=Math.max(maxGapNs,gap);elapsed=Math.max(.001,Math.min(.25,gap/1e9));previous=now;return true;}
}
