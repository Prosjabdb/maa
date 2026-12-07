package net.augustus.modules.modes.clicking;

import net.augustus.ClientManagers;
import net.augustus.events.EventClick;
import net.augustus.events.EventMouseMove;
import net.augustus.events.listeners.MouseMoveListener;
import net.augustus.events.listeners.TickListener;
import net.augustus.modules.combat.helper.ClickModuleContext;
import net.augustus.modules.legit.AutoClicker;
import net.augustus.settings.SettingChangeListener;
import net.augustus.settings.SettingVisibilityCondition;
import net.augustus.utils.TuplePair;
import net.augustus.utils.math.DefaultRandomGenerator;
import net.augustus.utils.rotation.RotationUtil;
import java.util.function.Consumer;
import net.augustus.modules.Module;
import net.augustus.modules.combat.KillAura;
import net.augustus.settings.BooleanValue;
import net.augustus.settings.BooleansSetting;
import net.augustus.settings.DoubleValue;
import net.augustus.settings.StringValue;

public class RecordedClickPatternMode extends AbstractClickPatternMode implements MouseMoveListener, TickListener {
   private final BooleansSetting recordedClickPattern;
   private final BooleansSetting recordedMode;
   private final StringValue multiplier;
   private final StringValue recordedAirMultiplier;
   private final BooleanValue playRecordedMouseMovements;
   private final ClickPatternManager clickPatternManager;
   private long nextClickTimeMs;
   private long releaseTimeMs;
   private long virtualTickTimeMs;
   private volatile ClickPattern activePattern;
   private long lastMouseMoveTimeMs;
   private int[] targetMouseDelta;
   private float[] lastPatternRotation;
   private double[] accumulatedMouseDelta;
   private int[] appliedMouseDelta;
   private int tickDurationMs;
   private final AutoClickerSchedule autoClickerSchedule = new AutoClickerSchedule();
   private long boundedVirtualTimeMs;
   private boolean boundedTimingInitialized;
   private boolean boundedUsesTicks;
   private ClickPattern boundedPattern;
   private final int[] boundedMouseBudget = new int[2];
   private final int[] boundedMouseApplied = new int[2];
   private final float[] boundedLastPatternRotation = new float[2];
   private long boundedReplayUpdateMs;
   private long boundedReplayLastMoveMs;
   private static final int MAX_BOUNDED_MOUSE_DELTA = 1024;

   public RecordedClickPatternMode(Module module, DoubleValue doubleValue) {
       super(module, doubleValue, "Recorded");
      this.nextClickTimeMs = 0L;
      this.releaseTimeMs = 0L;
      this.virtualTickTimeMs = 0L;
      this.activePattern = null;
      this.lastMouseMoveTimeMs = 0L;
      this.targetMouseDelta = new int[2];
      this.lastPatternRotation = new float[2];
      this.accumulatedMouseDelta = new double[2];
      this.appliedMouseDelta = new int[2];
      this.tickDurationMs = 0;
      BooleansSetting booleansSetting = new BooleansSetting(module, "RecordedClickPattern", "", new String[0], doubleValue);
      String str = "ClickPattern";
      BooleansSetting booleansSetting2 = (BooleansSetting)booleansSetting.withDisplayName(str);
      SettingVisibilityCondition condition = () -> this.isSelected();
      this.recordedClickPattern = (BooleansSetting)booleansSetting2.withVisibility(condition);
      BooleansSetting booleansSetting3 = new BooleansSetting(module, "RecordedMode", "TimeMillis", new String[]{"TimeMillis", "Ticks"}, doubleValue);
      SettingVisibilityCondition condition2 = () -> this.isSelected();
      this.recordedMode = (BooleansSetting)booleansSetting3.withVisibility(condition2);
      StringValue stringValue = new StringValue(module, "Multiplier", 1.0, 0.0, 5.0, 2, doubleValue);
      SettingVisibilityCondition condition3 = () -> this.isSelected();
      this.multiplier = stringValue.visibleWhen(condition3);
      StringValue stringValue2 = new StringValue(module, "RecordedAirMultiplier", 0.4, 0.0, 1.0, 2, doubleValue);
      String str2 = "AirMultiplier";
      StringValue stringValue3 = stringValue2.named(str2);
      SettingVisibilityCondition condition4 = () -> this.isSelected();
      this.recordedAirMultiplier = stringValue3.visibleWhen(condition4);
      BooleanValue booleanValue = new BooleanValue(module, "PlayRecordedMouseMovements", false, doubleValue);
      SettingVisibilityCondition condition5 = () -> {
         return this.isSelected() && !(this.getParentModule() instanceof KillAura);
      };
      this.playRecordedMouseMovements = (BooleanValue)booleanValue.withVisibility(condition5);
      ClickPatternManagerBuilder builder = ClickPatternManager.builder();
      BooleansSetting recordedClickPattern2 = this.recordedClickPattern;
      Consumer consumer = obj -> this.activePattern = (ClickPattern)obj;
      BooleansSetting booleansSetting4 = recordedClickPattern2;
      this.clickPatternManager = builder.withSelectorAndCallback(booleansSetting4, consumer).build();
      BooleansSetting recordedClickPattern3 = this.recordedClickPattern;
      SettingChangeListener listener = () -> this.updateActivePattern();
      SettingChangeListener listener2 = listener;
      recordedClickPattern3.withChangeListener(listener2);
      this.clickPatternManager.startWatchingAndLoad();
   }

   @Override
   public void updateEventSubscriptions() {
      byte b = 19;
      this.toggleEventSubscription(b);
      byte b2 = 40;
      this.toggleEventSubscription(b2);
   }

   @Override
   public void onEnable() {
      this.nextClickTimeMs = System.currentTimeMillis();
      this.lastMouseMoveTimeMs = System.currentTimeMillis();
      this.resetTiming();
   }

   @Override
   public void onDisable() {
      ClickModuleContext parentModule2 = (ClickModuleContext)this.parentModule;
      boolean flag = false;
      parentModule2.setHoldingAttack(flag);
   }

   @Override
   public int computeClicks(EventClick event) {
      if (this.activePattern == null) {
         return 0;
      } else {
         int n = 0;
         if (!this.recordedMode.getSelectedValue().equals("Ticks")) {
            long l = System.currentTimeMillis();

            while (l >= this.nextClickTimeMs) {
               n++;
               TuplePair tuplePair = this.nextTotalAndPressedDelay();
               int first = (Integer)tuplePair.getFirst();
               this.releaseTimeMs = this.nextClickTimeMs;
               this.releaseTimeMs = this.releaseTimeMs + (long)((Integer)tuplePair.getSecond()).intValue();
               this.nextClickTimeMs += (long)first;
            }

            ClickModuleContext parentModule2 = (ClickModuleContext)this.parentModule;
            boolean flag = this.releaseTimeMs > l;
            parentModule2.setHoldingAttack(flag);
         } else {
            while (this.virtualTickTimeMs >= this.nextClickTimeMs) {
               n++;
               TuplePair tuplePair2 = this.nextTotalAndPressedDelay();
               int first2 = (Integer)tuplePair2.getFirst();
               this.releaseTimeMs = this.nextClickTimeMs;
               this.releaseTimeMs = this.releaseTimeMs + (long)((Integer)tuplePair2.getSecond()).intValue();
               this.nextClickTimeMs += (long)first2;
            }

            ClickModuleContext parentModule3 = (ClickModuleContext)this.parentModule;
            boolean flag2 = this.releaseTimeMs > this.virtualTickTimeMs;
            parentModule3.setHoldingAttack(flag2);
            this.virtualTickTimeMs += 50L;
         }

         this.activePattern.advanceRotationIndex();
         float[] currentRotation = this.activePattern.getCurrentRotation();
         this.targetMouseDelta = RotationUtil.computeMouseDeltas(currentRotation[0], currentRotation[1], this.lastPatternRotation[0], this.lastPatternRotation[1]);
         this.lastPatternRotation[0] = currentRotation[0];
         this.lastPatternRotation[1] = currentRotation[1];
         n = ((ClickModuleContext)this.parentModule).applyHitReduction(n);
         if (ClientManagers.moduleManager.smartClicking.isSuppressingClicks() || n != n) {
            n = 0;
            ClickModuleContext parentModule4 = (ClickModuleContext)this.parentModule;
            boolean flag3 = false;
            parentModule4.setHoldingAttack(flag3);
         }

         return n;
      }
   }

   @Override
   public void onTick2() {
   }

   /** Bounded AutoClicker playback, preserving the separate RecordedMode tick clock. */
   public int computeClicksBounded(EventClick event, long nowMs) {
      ClickPattern pattern = this.activePattern;
      double speed = this.multiplier.getValue();
      double airSpeed = this.isNotLookingAtEntity() ? this.recordedAirMultiplier.getValue() : 1.0;
      if (!this.isBoundedPatternValid(pattern, speed, airSpeed)) {
         this.resetBoundedTiming();
         return 0;
      }
      if (pattern != this.boundedPattern) {
         this.resetBoundedTiming();
         this.boundedPattern = pattern;
         float[] rotation = pattern.getCurrentRotation();
         this.boundedLastPatternRotation[0] = this.rotationComponent(rotation, 0);
         this.boundedLastPatternRotation[1] = this.rotationComponent(rotation, 1);
      }
      boolean usesTicks = "Ticks".equals(this.recordedMode.getSelectedValue());
      if (!this.boundedTimingInitialized || usesTicks != this.boundedUsesTicks) {
         this.autoClickerSchedule.reset();
         this.boundedVirtualTimeMs = nowMs;
         this.boundedTimingInitialized = true;
         this.boundedUsesTicks = usesTicks;
      }
      long clock = usesTicks ? this.boundedVirtualTimeMs : nowMs;
      this.autoClickerSchedule.beginUpdate(clock);
      int count = 0;
      while (count < AutoClickerSchedule.MAX_CLICKS_PER_UPDATE && this.autoClickerSchedule.isDue(clock)) {
         int pressed = this.boundedDelay(pattern.nextDelay(), speed, airSpeed);
         int released = this.boundedDelay(pattern.nextDelay(), speed, airSpeed);
         this.autoClickerSchedule.advance((long)pressed + (long)released, pressed);
         count++;
      }
      this.autoClickerSchedule.finishUpdate(clock);
      ((ClickModuleContext)this.parentModule).setHoldingAttack(this.autoClickerSchedule.isHolding(clock));
      if (usesTicks) {
         this.boundedVirtualTimeMs += 50L;
      }

      pattern.advanceRotationIndex();
      float[] currentRotation = pattern.getCurrentRotation();
      float yaw = this.rotationComponent(currentRotation, 0);
      float pitch = this.rotationComponent(currentRotation, 1);
      int[] movement = RotationUtil.computeMouseDeltas(yaw, pitch, this.boundedLastPatternRotation[0], this.boundedLastPatternRotation[1]);
      this.boundedMouseBudget[0] = Math.max(-MAX_BOUNDED_MOUSE_DELTA, Math.min(MAX_BOUNDED_MOUSE_DELTA, movement[0]));
      this.boundedMouseBudget[1] = Math.max(-MAX_BOUNDED_MOUSE_DELTA, Math.min(MAX_BOUNDED_MOUSE_DELTA, movement[1]));
      this.boundedMouseApplied[0] = this.boundedMouseApplied[1] = 0;
      this.boundedReplayUpdateMs = nowMs;
      this.boundedReplayLastMoveMs = nowMs;
      this.boundedLastPatternRotation[0] = yaw;
      this.boundedLastPatternRotation[1] = pitch;
      count = ((ClickModuleContext)this.parentModule).applyHitReduction(count);
      if (ClientManagers.moduleManager.smartClicking.isSuppressingClicks()) {
         count = 0;
         ((ClickModuleContext)this.parentModule).setHoldingAttack(false);
         this.clearBoundedReplay();
      }
      if (this.activePattern != pattern) {
         this.resetBoundedTiming();
         return 0;
      }
      return count;
   }

   public boolean isBoundedClickingAvailable() {
      return this.isBoundedPatternValid(this.activePattern, this.multiplier.getValue(),
         this.isNotLookingAtEntity() ? this.recordedAirMultiplier.getValue() : 1.0);
   }

   private boolean isBoundedPatternValid(ClickPattern pattern, double speed, double airSpeed) {
      return pattern != null && pattern.allDelays != null && pattern.allDelays.length > 0
         && Double.isFinite(speed) && speed > 0.0 && Double.isFinite(airSpeed) && airSpeed > 0.0;
   }

   private int boundedDelay(int delay, double speed, double airSpeed) {
      return (int)Math.max(1.0, Math.min((double)delay / airSpeed / speed, 1000.0));
   }

   private float rotationComponent(float[] rotation, int index) {
      return rotation != null && rotation.length > index && Float.isFinite(rotation[index]) ? rotation[index] : 0.0F;
   }

   /** The parent owns AutoClicker replay; each update's finite budget is consumed at most once. */
   public void onMouseMoveBounded(EventMouseMove event, long nowMs) {
      if (this.boundedPattern == null || this.activePattern != this.boundedPattern || !this.isBoundedClickingAvailable()) {
         this.resetBoundedTiming();
         return;
      }
      if (!this.playRecordedMouseMovements.getValue()) {
         this.clearBoundedReplay();
         return;
      }
      long elapsed = nowMs - this.boundedReplayUpdateMs;
      if (elapsed < 0L || elapsed > 200L || nowMs - this.boundedReplayLastMoveMs < 0L) {
         this.resetBoundedTiming();
         return;
      }
      this.boundedReplayLastMoveMs = nowMs;
      int duration = Math.max(1, Math.min(this.tickDurationMs, 200));
      double progress = Math.min(1.0, (double)elapsed / (double)duration);
      int desiredX = (int)Math.round((double)this.boundedMouseBudget[0] * progress);
      int desiredY = (int)Math.round((double)this.boundedMouseBudget[1] * progress);
      event.setDeltaX(this.addBoundedDelta(event.getDeltaX(), desiredX - this.boundedMouseApplied[0]));
      event.setDeltaY(this.addBoundedDelta(event.getDeltaY(), desiredY - this.boundedMouseApplied[1]));
      this.boundedMouseApplied[0] = desiredX;
      this.boundedMouseApplied[1] = desiredY;
   }

   private int addBoundedDelta(int original, int added) {
      return (int)Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, (long)original + (long)added));
   }

   private void clearBoundedReplay() {
      this.boundedMouseBudget[0] = this.boundedMouseBudget[1] = 0;
      this.boundedMouseApplied[0] = this.boundedMouseApplied[1] = 0;
   }

   /** Veto this update's replay without restarting otherwise valid click deadlines. */
   public void discardBoundedReplay() {
      this.clearBoundedReplay();
   }

   public void resetBoundedTiming() {
      this.autoClickerSchedule.reset();
      this.boundedTimingInitialized = false;
      this.boundedPattern = null;
      this.clearBoundedReplay();
      ((ClickModuleContext)this.parentModule).setHoldingAttack(false);
   }

   @Override
   public void onTick3() {
      this.targetMouseDelta[0] = this.targetMouseDelta[1] = 0;
      this.appliedMouseDelta[0] = this.appliedMouseDelta[1] = 0;
      this.accumulatedMouseDelta[0] = this.accumulatedMouseDelta[1] = 0.0;
   }

   @Override
   public void onMouseMove(EventMouseMove event) {
      // AutoClicker's parent listener uses the bounded hook; avoid duplicate event-19 playback.
      if (this.parentModule instanceof AutoClicker) {
         return;
      }
      if (this.isEnabled() && this.playRecordedMouseMovements.getValue()) {
         int n = (int)(System.currentTimeMillis() - this.lastMouseMoveTimeMs);
         double d = (double)this.targetMouseDelta[0] / (double)this.tickDurationMs * (double)n;
         double d2 = (double)this.targetMouseDelta[1] / (double)this.tickDurationMs * (double)n;
         this.accumulatedMouseDelta[0] = this.accumulatedMouseDelta[0] + d;
         this.accumulatedMouseDelta[1] = this.accumulatedMouseDelta[1] + d2;
         int n2 = (int)Math.round(this.accumulatedMouseDelta[0] - (double)this.appliedMouseDelta[0]);
         int n3 = (int)Math.round(this.accumulatedMouseDelta[1] - (double)this.appliedMouseDelta[1]);
         this.appliedMouseDelta[0] = this.appliedMouseDelta[0] + n2;
         this.appliedMouseDelta[1] = this.appliedMouseDelta[1] + n3;
         int n4 = event.getDeltaX() + n2;
         event.setDeltaX(n4);
         int n5 = event.getDeltaY() + n3;
         event.setDeltaY(n5);
         this.lastMouseMoveTimeMs = System.currentTimeMillis();
      }
   }

   private TuplePair nextTotalAndPressedDelay() {
      int n = this.activePattern.nextDelay();
      int n2 = this.activePattern.nextDelay();
      if (this.isNotLookingAtEntity()) {
         n = (int)((double)n / this.recordedAirMultiplier.getValue());
         n2 = (int)((double)n2 / this.recordedAirMultiplier.getValue());
      }

      n = (int)Math.min((double)n * (1.0 / this.multiplier.getValue()), 1000.0);
      n2 = (int)Math.min((double)n2 * (1.0 / this.multiplier.getValue()), 1000.0);
      return new TuplePair(n + n2, n);
   }

   public void resetTiming() {
      long l = System.currentTimeMillis();
      byte b = 45;
      byte b2 = 0;
      this.nextClickTimeMs = l - (long)DefaultRandomGenerator.instance.nextInt2(b2, b);
      this.virtualTickTimeMs = l;
   }

   @Override
   public boolean simulatesMousePress() {
      return true;
   }

   public void setTickDurationMs(int n) {
      this.tickDurationMs = n;
   }

   public ClickPattern getActivePattern() {
      return this.activePattern;
   }

   private void updateActivePattern() {
      ClickPatternManager clickPatternManager2 = this.clickPatternManager;
      String selectedValue = this.recordedClickPattern.getSelectedValue();
      this.activePattern = clickPatternManager2.getPattern(selectedValue);
   }

}
