namespace R1.Core;
public static class LiveMeasurementPolicy {
    public const double DefaultIntervalSeconds=2;
    public static double ValidateInterval(double seconds)=>double.IsFinite(seconds) && seconds is >=0.5 and <=60 ? seconds : throw new ArgumentOutOfRangeException(nameof(seconds),"Mittausvälin on oltava 0,5–60 sekuntia.");
    public static bool CanCapture(bool paused,bool diagnostics,bool hasFreshData)=>!paused && !diagnostics && hasFreshData;
    // An existing durable queue can drain even while waiting for fresh source data.
    public static bool CanUpload(bool paused,bool diagnostics,bool paired)=>!paused && !diagnostics && paired;
}

// Monotonic scheduling prevents clock corrections and timer jitter from accumulating sample drift.
// Missed ticks are not backfilled with invented historical values: recorded_at remains the real capture time.
public sealed class SampleCadence {
    private TimeSpan? next;
    public bool IsDue(TimeSpan elapsed)=>next==null || elapsed>=next;
    public void Reset()=>next=null;
    public void MarkCaptured(TimeSpan elapsed,double intervalSeconds) {
        var interval=TimeSpan.FromSeconds(LiveMeasurementPolicy.ValidateInterval(intervalSeconds));
        next=(next ?? elapsed)+interval;
        if(next<=elapsed)next=elapsed+interval;
    }
}