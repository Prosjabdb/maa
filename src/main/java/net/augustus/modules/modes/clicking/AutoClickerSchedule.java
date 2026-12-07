package net.augustus.modules.modes.clicking;

/** Game-thread click deadlines used only by AutoClicker's opt-in mode paths. */
public final class AutoClickerSchedule {
   // Forty CPS needs two clicks in a normal 50 ms update. Never replay a stalled backlog.
   public static final int MAX_CLICKS_PER_UPDATE = 2;
   // Preserve configured/manual clusters, while bounding malformed per-input batches.
   public static final int MAX_CLICKS_PER_BURST = 40;
   private static final long STALL_RESET_MS = 200L;
   private boolean initialized;
   private long lastUpdateMs;
   private long nextClickMs;
   private long releaseMs;
   private long lastIntervalMs = 1L;

   public void reset() {
      this.initialized = false;
   }

   public void beginUpdate(long nowMs) {
      long elapsed = nowMs - this.lastUpdateMs;
      if (!this.initialized || elapsed < 0L || elapsed > STALL_RESET_MS) {
         this.nextClickMs = nowMs;
         this.releaseMs = nowMs;
         this.initialized = true;
      }
      this.lastUpdateMs = nowMs;
   }

   public boolean isDue(long nowMs) {
      return this.initialized && nowMs - this.nextClickMs >= 0L;
   }

   public void advance(long intervalMs, long pressedMs) {
      // Invalid/zero pattern data must still make progress, without an unbounded loop.
      this.lastIntervalMs = Math.max(1L, Math.min(intervalMs, 2000L));
      long held = Math.max(0L, Math.min(pressedMs, this.lastIntervalMs));
      this.releaseMs = this.nextClickMs + held;
      this.nextClickMs += this.lastIntervalMs;
   }

   public void finishUpdate(long nowMs) {
      if (this.isDue(nowMs)) {
         this.nextClickMs = nowMs + this.lastIntervalMs;
         this.releaseMs = nowMs;
      }
   }

   public boolean isHolding(long nowMs) {
      return this.initialized && this.releaseMs - nowMs > 0L;
   }
}
