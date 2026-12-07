package net.augustus.modules.combat;

import java.awt.Color;
import de.florianmichael.dietrichevents2.Priorities;
import net.augustus.ClientManagers;
import net.augustus.events.*;
import net.augustus.events.listeners.*;
import net.augustus.modules.Categorys;
import net.augustus.modules.Module;
import net.augustus.settings.*;
import net.augustus.settings.options.MoreKbModeOption;
import net.augustus.utils.combat.CombatOptimizationUtil;
import net.augustus.utils.math.DefaultRandomGenerator;
import net.augustus.utils.rotation.RotationUtil;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.util.MovementInput;
import net.minecraft.world.World;

public class MoreKB extends Module implements LoadWorldListener, MoveInputListener, TickListener, OrientCameraListener, PacketListener, PacketDelayListener, AttackEntityListener {
   private final MultiOptionSetting modes;
   private final DoubleValue modeSettings;
   private BooleanValue hideSneakAnimation;
   private final StringValue fov;
   private final BooleanValue ignoreEatingTargets;
   private final BooleanValue onlyAtSprinting;
   private final BooleanValue dontSprintResetIfYouAlreadyDidLegit;
   private final BooleanValue waitForDamage;
   private final DoubleValue timing;
   private final RandomizedRangeSettings sprintResetTime;
   private final RandomizedRangeSettings minimalSprintResetDelay;
   private final DoubleValue duration;
   private final RandomizedRangeSettings sprintResetTicks;
   private final DoubleValue doubleReset;
   private final BooleanValue doubleSprintReset;
   private final RandomizedRangeSettings doubleResetTiming;
   private final RandomizedRangeSettings doubleResetDelay;
   private final BooleanValue noDoubleSprintresetWhenReducingNeeded;
   private final DoubleValue fail;
   private final BooleanValue failSprintReset;
   private final RandomizedRangeSettings failDelay;
   private final RandomizedRangeSettings failDuration;
   private final BooleanValue onlyWhileKBItem;
   private final BooleanValue onlyWhenNotClicking;
   // Settings remain in their original tick/hit units; only deadlines use monotonic time.
   private static final long TICK_NANOS = 50000000L;
   private static final long DAMAGE_WINDOW_NANOS = 10L * TICK_NANOS;
   // Reopen an unacknowledged attack outside the target's damage window.
   private static final long ATTACK_WINDOW_TIMEOUT_NANOS = 12L * TICK_NANOS;
   private static final int MAX_TIMING_TICKS = 200;
   private static final long MAX_UPDATE_GAP_NANOS = 4L * TICK_NANOS;
   private enum Phase { IDLE, WAITING, ACTIVE, DOUBLE_WAITING, COOLDOWN }
   private Phase phase;
   private EntityLivingBase target, attackWindowTarget;
   private int observedTargetHurtTime;
   private boolean attackWindowSpent;
   private long attackWindowSpentAt;
   private EntityPlayerSP owner, observedPlayer;
   private World ownerWorld, observedWorld;
   private MoreKbModeOption activeMode;
   private long primaryAt, secondAt, cooldownUntil, resetDuration, cooldownDuration;
   private long lastLocalDamageAt, hideSneakUntil;
   private long lastContextAt, lastAppliedAt, activeEligibleAt, lastAppliedInputGeneration;
   private boolean contextObserved, activeStarted;
   private int remainingDurationInputs;
   private long inputGeneration, lastResetInputGeneration, lastPrimaryInputGeneration, lastNormalInputGeneration, lastSneakSprintInputGeneration;
   private boolean primaryApplied;
   private boolean localDamageSeen, doublePlanned, secondReset, secondResetApplied, hasSneakOverride;
   private int previousLocalHurtTime, hitsSinceDoubleReset, hitsSinceLastFail, remainingFailHits;
   private boolean ownedWTap, ownedSTap, ownedSilent, ownedForceStop;
   private MovementInput overriddenInput;
   private float savedForward, savedStrafe, expectedForward, expectedStrafe;
   private boolean savedSneak, ownedSneak, ownedForward, ownedStrafe;

   public MoreKB() {
       super("MoreKB", "MehrRückstoß", new Color(252, 73, 3), Categorys.COMBAT);
      this.modes = new MultiOptionSetting(this, "Modes", MoreKbModeOption.values());
      this.modeSettings = new DoubleValue(this, "ModeSettings", true);
      this.fov = new StringValue(this, "FOV", 180.0, 20.0, 180.0, 0);
      this.ignoreEatingTargets = new BooleanValue(this, "IgnoreEatingTargets", false);
      this.onlyAtSprinting = new BooleanValue(this, "OnlyAtSprinting", true);
      this.dontSprintResetIfYouAlreadyDidLegit = new BooleanValue(this, "DontSprintResetIfYouAlreadyDidLegit", false);
      this.waitForDamage = new BooleanValue(this, "WaitForDamage", false);
      this.timing = new DoubleValue(this, "Timing", true);
      RandomizedRangeSettings randomizedRangeSettings = (new RandomizedRangeSettings(this, "SprintResetTime", 3.0, 5.0, 0.0, 10.0, 0, this.timing)).withMaxInARow();
      double d = 30.0;
      double d2 = 15.0;
      double d3 = 10.0;
      double d4 = 0.0;
      double d5 = 7.0;
      double d6 = 1.0;
      randomizedRangeSettings = randomizedRangeSettings.withOutliers(d6, d5, d4, d3, d2, d);
      boolean flag = false;
      double d7 = 5.0;
      double d8 = 0.5;
      double d9 = 1.0;
      this.sprintResetTime = randomizedRangeSettings.withNormalDistribution(d9, d8, d7, flag);
      this.minimalSprintResetDelay = new RandomizedRangeSettings(this, "MinimalSprintResetDelay", 0.0, 0.0, 0.0, 20.0, 0, this.timing);
      this.duration = new DoubleValue(this, "Duration", true);
      randomizedRangeSettings = (new RandomizedRangeSettings(this, "SprintResetTicks", 1.0, 1.0, 1.0, 5.0, 0, this.duration)).withMaxInARow();
      double d10 = 3.0;
      double d11 = 0.0;
      double d12 = 5.0;
      double d13 = 1.0;
      double d14 = 2.0;
      double d15 = 2.0;
      randomizedRangeSettings = randomizedRangeSettings.withOutliers(d15, d14, d13, d12, d11, d10);
      String str = "SprintResetDuration";
      randomizedRangeSettings = (RandomizedRangeSettings)randomizedRangeSettings.withDisplayNamePrefix(str);
      boolean flag2 = false;
      double d16 = 4.0;
      double d17 = 0.5;
      double d18 = 1.0;
      this.sprintResetTicks = randomizedRangeSettings.withNormalDistribution(d18, d17, d16, flag2);
      this.doubleReset = new DoubleValue(this, "DoubleReset", true);
      this.doubleSprintReset = new BooleanValue(this, "DoubleSprintReset", true, this.doubleReset);
      randomizedRangeSettings = new RandomizedRangeSettings(this, "DoubleResetTiming", 10.0, 14.0, 0.0, 20.0, 0, this.doubleReset);
      boolean flag3 = false;
      double d19 = 5.0;
      double d20 = 0.5;
      double d21 = 1.0;
      randomizedRangeSettings = randomizedRangeSettings.withNormalDistribution(d21, d20, d19, flag3);
      BooleanValue doubleSprintReset2 = this.doubleSprintReset;
      this.doubleSprintReset.getClass();
      BooleanValue booleanValue = doubleSprintReset2;
      SettingVisibilityCondition condition = () -> booleanValue.getValue();
      this.doubleResetTiming = (RandomizedRangeSettings)randomizedRangeSettings.withVisibility(condition);
      randomizedRangeSettings = (new RandomizedRangeSettings(this, "DoubleResetDelay", 10.0, 15.0, 0.0, 30.0, 0, this.doubleReset)).withoutNotInARow();
      double d22 = 15.0;
      double d23 = 10.0;
      double d24 = 30.0;
      double d25 = 0.0;
      double d26 = 20.0;
      double d27 = 5.0;
      randomizedRangeSettings = randomizedRangeSettings.withOutliers(d27, d26, d25, d24, d23, d22);
      doubleSprintReset2 = this.doubleSprintReset;
      this.doubleSprintReset.getClass();
      BooleanValue booleanValue2 = doubleSprintReset2;
      SettingVisibilityCondition condition2 = () -> booleanValue2.getValue();
      this.doubleResetDelay = (RandomizedRangeSettings)randomizedRangeSettings.withVisibility(condition2);
      this.noDoubleSprintresetWhenReducingNeeded = new BooleanValue(this, "No double sprintreset when reducing needed", false, this.doubleReset);
      this.fail = new DoubleValue(this, "Fail", true);
      this.failSprintReset = new BooleanValue(this, "FailSprintReset", true, this.fail);
      RandomizedRangeSettings randomizedRangeSettings2 = new RandomizedRangeSettings(this, "FailDelay", 15.0, 18.0, 0.0, 150.0, 0, this.fail);
      String str2 = "FailInterval";
      RandomizedRangeSettings randomizedRangeSettings3 = ((RandomizedRangeSettings)randomizedRangeSettings2.withDisplayNamePrefix(str2)).withoutNotInARow();
      BooleanValue failSprintReset2 = this.failSprintReset;
      this.failSprintReset.getClass();
      BooleanValue booleanValue3 = failSprintReset2;
      SettingVisibilityCondition condition3 = () -> booleanValue3.getValue();
      this.failDelay = (RandomizedRangeSettings)randomizedRangeSettings3.withVisibility(condition3);
      RandomizedRangeSettings randomizedRangeSettings4 = new RandomizedRangeSettings(this, "FailDuration", 1.0, 2.0, 1.0, 10.0, 0, this.fail);
      boolean flag4 = false;
      double d28 = 5.0;
      double d29 = 0.5;
      double d30 = 1.0;
      RandomizedRangeSettings randomizedRangeSettings5 = randomizedRangeSettings4.withNormalDistribution(d30, d29, d28, flag4);
      BooleanValue failSprintReset3 = this.failSprintReset;
      this.failSprintReset.getClass();
      BooleanValue booleanValue4 = failSprintReset3;
      SettingVisibilityCondition condition4 = () -> booleanValue4.getValue();
      this.failDuration = (RandomizedRangeSettings)randomizedRangeSettings5.withVisibility(condition4);
      this.onlyWhileKBItem = new BooleanValue(this, "OnlyWhileKBItem", false);
      BooleanValue booleanValue5 = new BooleanValue(this, "OnlyWhenNotClicking", true);
      BooleanValue onlyAtSprinting2 = this.onlyAtSprinting;
      this.onlyAtSprinting.getClass();
      BooleanValue booleanValue6 = onlyAtSprinting2;
      SettingVisibilityCondition condition5 = () -> booleanValue6.getValue();
      this.onlyWhenNotClicking = (BooleanValue)booleanValue5.withVisibility(condition5);
      this.phase = Phase.IDLE;

      for (MoreKbModeOption moreKbModeOption : MoreKbModeOption.values()) {
         DoubleValue modeSettings2 = this.modeSettings;
         MoreKbModeOption.initOptionSettings(moreKbModeOption, this, modeSettings2);
         if (moreKbModeOption == MoreKbModeOption.LEGIT_SNEAK) {
            this.hideSneakAnimation = new BooleanValue(this, "HideSneakAnimation", true, MoreKbModeOption.getSettingsGroup(moreKbModeOption));
         }
      }

      String str3 = "Only sprintresets if the player is holding an item with knockback enchantment";
      this.onlyWhileKBItem.setDescription(str3);
   }

   public static void initialize() {
   }

   /** Kept overridable so the real handlers can be checked without sleeps or a game window. */
   protected long nowNanos() {
      return System.nanoTime();
   }

   @Override
   public void onEnable() {
      this.clearState();
      this.hitsSinceDoubleReset = 0;
      this.hitsSinceLastFail = 0;
      this.remainingFailHits = 0;
      this.doubleResetDelay.nextSecureValue();
      this.failDelay.nextSecureValue();
      this.activeMode = this.selectWeightedMode();
   }

   @Override
   public void onDisable() {
      this.clearState();
   }

   @Override
   public void updateEventSubscriptions() {
      this.toggleEventSubscription(EventLoadWorld.ID);
      this.toggleEventSubscription(EventMoveInput.ID, Priorities.MONITOR);
      this.toggleEventSubscription(EventTick.ID);
      this.toggleEventSubscription(EventOrientCamera.ID);
      // SEND_NETTY runs synchronously before normal attack slowdown. Its monitor
      // observes both SEND and downstream SEND_NETTY cancellation decisions.
      this.toggleEventSubscription(EventPacket.ID, Priorities.MONITOR);
      this.toggleEventSubscription(EventPacketDelay.ID, Priorities.MONITOR);
      this.toggleEventSubscription(EventAttackEntity.ID);
   }

   @Override
   public void onMoveInput3(EventMoveInput event) {
      // A new player's input event must still release the previous player's override.
      if (this.owner != null && (this.owner != mc.thePlayer || this.ownerWorld != mc.theWorld)) {
         this.clearState();
         return;
      }
      // MovementInputFromOptions has refreshed physical input before this PRE callback.
      // Forget last update's snapshot instead of restoring over newly sampled user input.
      this.forgetMovementSnapshot();
      this.releaseResetFlags();
      long now = this.nowNanos();
      if (!this.checkContext(now)) return;
      this.inputGeneration++;
      boolean movementMode = this.activeMode == MoreKbModeOption.LEGIT || this.activeMode == MoreKbModeOption.S_TAP
         || this.activeMode == MoreKbModeOption.LEGIT_SNEAK || this.activeMode == MoreKbModeOption.LEGIT_FAST;
      if (this.isBusy() && (event.getMoveForward() == 0.0F && event.getMoveStrafe() == 0.0F
         || movementMode && event.getMoveForward() <= 0.0F
         || this.dontSprintResetIfYouAlreadyDidLegit.getValue()
            && (event.isSneak() || event.getMoveForward() < 0.8F || mc.thePlayer.isBlocking()))) {
         this.finishSequence(now);
      }
      this.advance(now);
      if (this.phase == Phase.ACTIVE && this.activeMode == MoreKbModeOption.LEGIT_SNEAK && !this.secondReset
         && this.takeActiveInput(now)) {
         this.saveMovement(event.getMoveForward(), event.getMoveStrafe(), event.isSneak());
         this.ownedSneak = !event.isSneak();
         this.expectedForward = (float)(event.getMoveForward() * event.getSneakForwardMultiplier());
         this.expectedStrafe = (float)(event.getMoveStrafe() * event.getSneakStrafeMultiplier());
         this.ownedForward = this.ownedSneak;
         this.ownedStrafe = this.ownedSneak;
         event.setSneak(true);
         this.markResetApplied();
         this.hideSneakUntil = now + 3L * TICK_NANOS;
         this.hasSneakOverride = true;
      }
   }

   @Override
   public void onMoveInput(EventMoveInput event) {
      long now = this.nowNanos();
      if (!this.checkContext(now)) return;
      this.advance(now);
      if (this.phase != Phase.ACTIVE) return;
      if (this.activeMode == MoreKbModeOption.LEGIT_SNEAK && !this.secondReset) {
         if (this.lastAppliedInputGeneration == this.inputGeneration && this.lastSneakSprintInputGeneration != this.inputGeneration) {
            // Sneak's PRE input already spent this duration unit. Stop sprint evaluation
            // silently so native AllDirection force-sprint cannot undo the reset, while
            // retaining the real sneak-scaled forward input for this update's movement.
            this.lastSneakSprintInputGeneration = this.inputGeneration;
            this.ownedSilent = !this.owner.sprintResetSilent;
            this.owner.sprintResetSilent = true;
         }
         return;
      }
      if (!this.takeActiveInput(now)) return;
      // POST input is immediately before EntityPlayerSP's sprint eligibility checks.
      // The player consumes these existing one-update flags before motion packets.
      this.saveMovement(event.getMoveForward(), event.getMoveStrafe(), event.isSneak());
      if (this.activeMode == MoreKbModeOption.LEGIT || this.activeMode == MoreKbModeOption.LEGIT_SNEAK) {
         this.ownedWTap = !this.owner.sprintResetWTap;
         this.expectedForward = 0.0F;
         this.ownedForward = this.ownedWTap;
      } else if (this.activeMode == MoreKbModeOption.S_TAP) {
         this.ownedSTap = !this.owner.sprintResetSTap;
         this.expectedForward = -1.0F;
         this.ownedForward = this.ownedSTap;
      } else if (this.activeMode == MoreKbModeOption.LEGIT_FAST) {
         this.ownedSilent = !this.owner.sprintResetSilent;
      } else if (this.activeMode == MoreKbModeOption.FAST) {
         this.ownedForceStop = !this.owner.isForceStopSprint();
      }
      this.markResetApplied();
      if (this.secondReset && !this.secondResetApplied) {
         this.hitsSinceDoubleReset = 0;
         this.doubleResetDelay.nextSecureValue();
         this.secondResetApplied = true;
      }
      boolean instantaneous = (Boolean)MoreKbModeOption.getSprintResetAction(this.activeMode).apply(Boolean.valueOf(this.secondReset));
      if (instantaneous) this.finishActive(now);
   }

   @Override
   public void onMoveInput2(EventMoveInput event) {
      // POST_JUMP runs after native sprint eligibility. A real normal input update, not
      // merely 50 ms of wall time, must separate primary and secondary reset pulses.
      if (this.isToggled() && mc.thePlayer != null && mc.thePlayer == this.observedPlayer
         && mc.theWorld == this.observedWorld && mc.currentScreen == null
         && this.lastResetInputGeneration != this.inputGeneration) {
         this.lastNormalInputGeneration = this.inputGeneration;
      }
   }

   private boolean takeActiveInput(long now) {
      if (this.remainingDurationInputs <= 0 || this.lastAppliedInputGeneration == this.inputGeneration) return false;
      // At most 200 input applications, with <= 200 ms between applications. A fixed
      // nominal 50 ms deadline must not truncate valid low-FPS input generations.
      this.activeStarted = true;
      this.lastAppliedInputGeneration = this.inputGeneration;
      this.lastAppliedAt = now;
      this.remainingDurationInputs--;
      return true;
   }

   private void markResetApplied() {
      this.lastResetInputGeneration = this.inputGeneration;
      if (!this.secondReset) {
         this.primaryApplied = true;
         this.lastPrimaryInputGeneration = this.inputGeneration;
      }
   }

   @Override
   public void onTick2() {
      long now = this.nowNanos();
      if (!this.checkContext(now)) return;
      this.setSuffix(this.activeMode == null ? "None" : this.activeMode.getName());
      this.advance(now);
   }

   private boolean checkContext(long now) {
      if (!this.isToggled() || mc.thePlayer == null || mc.theWorld == null || mc.currentScreen != null
         || !mc.thePlayer.isEntityAlive() || mc.thePlayer.deathTime > 0 || mc.thePlayer.entityWorld != mc.theWorld) {
         this.clearState();
         return false;
      }
      if (this.observedPlayer != mc.thePlayer || this.observedWorld != mc.theWorld) {
         // Even while idle, a replaced player/world cannot inherit local-damage or hit history.
         this.clearState();
         this.observedPlayer = mc.thePlayer;
         this.observedWorld = mc.theWorld;
      }
      if (this.contextObserved && this.isBusy()) {
         long gap = now - this.lastContextAt;
         if (gap < 0L || gap > MAX_UPDATE_GAP_NANOS) this.finishSequence(now);
      }
      this.contextObserved = true;
      this.lastContextAt = now;
      if (this.hasSneakOverride && now - this.hideSneakUntil >= 0L) this.hasSneakOverride = false;
      this.observeLocalDamage(now);
      this.observeAttackWindow(now);
      if (this.isBusy()) {
         if (!this.isLiveTarget(this.target)
            || this.ignoreEatingTargets.getValue() && this.target.isEating()
            || this.dontSprintResetIfYouAlreadyDidLegit.getValue() && mc.thePlayer.isBlocking()) {
            this.finishSequence(now);
         }
      }
      return true;
   }

   private void observeLocalDamage(long now) {
      int hurt = mc.thePlayer.hurtTime;
      if (hurt > this.previousLocalHurtTime) {
         this.lastLocalDamageAt = now;
         this.localDamageSeen = true;
      }
      this.previousLocalHurtTime = hurt;
   }

   private void observeAttackWindow(long now) {
      if (this.attackWindowTarget == null) return;
      if (!this.isLiveTarget(this.attackWindowTarget)) {
         this.attackWindowTarget = null;
         this.attackWindowSpent = false;
         return;
      }
      int hurt = this.attackWindowTarget.hurtTime;
      if (hurt > 1 && hurt > this.observedTargetHurtTime) this.attackWindowSpent = false;
      this.observedTargetHurtTime = hurt;
      // A rejected hit must not leave this target permanently ineligible.
      if (this.attackWindowSpent && hurt <= 1 && now - this.attackWindowSpentAt > ATTACK_WINDOW_TIMEOUT_NANOS) {
         this.attackWindowSpent = false;
      }
   }

   private boolean isBusy() {
      return this.phase == Phase.WAITING || this.phase == Phase.ACTIVE || this.phase == Phase.DOUBLE_WAITING;
   }

   private boolean isLiveTarget(EntityLivingBase entity) {
      return entity != null && entity != mc.thePlayer && entity.isEntityAlive() && entity.deathTime == 0
         && entity.entityWorld == mc.theWorld && mc.theWorld.getEntityByID(entity.getEntityId()) == entity;
   }

   private void requestReset(EntityLivingBase attacked, long now) {
      if (!this.checkContext(now)) return;
      this.advance(now);
      if (!this.isLiveTarget(attacked)) return;
      if (this.isBusy() && this.target != attacked) {
         this.finishSequence(now);
         // The actual outgoing attack names the new target. Restore the old owner,
         // then let the normal eligibility and global cooldown gates decide this hit.
      }
      // One eligible outgoing attack per observed target damage cycle. Repeated CPS
      // attempts against the same unchanged hurt window must not repeatedly stop movement.
      if (attacked.hurtTime > 1 || attacked == this.attackWindowTarget && this.attackWindowSpent) return;
      // Default to the last-sent sprint state; disabling the setting selects the local flag.
      boolean sprinting = this.onlyWhenNotClicking.getValue()
         ? mc.thePlayer.isServerSprintState()
         : mc.thePlayer.isSprinting();
      if (this.onlyAtSprinting.getValue() && !sprinting
         || this.ignoreEatingTargets.getValue() && attacked.isEating()
         || this.onlyWhileKBItem.getValue() && EnchantmentHelper.getKnockbackModifier(mc.thePlayer) <= 0
         || RotationUtil.getEntityLookAngleToPlayer(attacked) > this.fov.getValue()
         || this.isBacktrackTooFar(attacked)
         || this.waitForDamage.getValue() && (!this.localDamageSeen || now - this.lastLocalDamageAt > DAMAGE_WINDOW_NANOS)
         || this.dontSprintResetIfYouAlreadyDidLegit.getValue() && (mc.thePlayer.isBlocking()
            || mc.thePlayer.movementInput != null && (mc.thePlayer.movementInput.sneak || mc.thePlayer.movementInput.moveForward < 0.8F))) return;
      if (this.phase != Phase.IDLE) return;
      MoreKbModeOption mode = this.selectWeightedMode();
      if (mode == null) return;
      // Rejected/cancelled requests never spend this window. An intentionally failed
      // eligible reset does, so the next CPS attempt cannot bypass the Fail setting.
      this.attackWindowTarget = attacked;
      this.observedTargetHurtTime = attacked.hurtTime;
      this.attackWindowSpent = true;
      this.attackWindowSpentAt = now;
      this.hitsSinceDoubleReset = Math.min(MAX_TIMING_TICKS, this.hitsSinceDoubleReset + 1);
      if (this.shouldFailSprintReset()) return;
      this.activeMode = mode;
      this.owner = mc.thePlayer;
      this.ownerWorld = mc.theWorld;
      this.target = attacked;
      long primaryDelay = ticksToNanos(this.sprintResetTime.nextSecureValue(), 0);
      this.primaryAt = now + primaryDelay;
      this.resetDuration = ticksToNanos(this.sprintResetTicks.nextSecureValue(), 1);
      this.cooldownDuration = ticksToNanos(this.minimalSprintResetDelay.nextSecureValue(), 0);
      long secondDelay = ticksToNanos(this.doubleResetTiming.nextSecureValue(), 0);
      // Compare durations rather than absolute nanoTime values, which may wrap or be negative.
      // Leave a full input update between primary and secondary resets, including long durations.
      this.secondAt = now + Math.max(secondDelay, primaryDelay + this.resetDuration + TICK_NANOS);
      this.doublePlanned = this.doubleSprintReset.getValue()
         && this.hitsSinceDoubleReset >= boundedTicks(this.doubleResetDelay.getLastIntValue(), 0);
      this.secondReset = false;
      this.secondResetApplied = false;
      this.primaryApplied = false;
      this.phase = Phase.WAITING;
   }

   private static int boundedTicks(double value, int minimum) {
      return Double.isNaN(value) || Double.isInfinite(value) ? minimum
         : (int)Math.max(minimum, Math.min(MAX_TIMING_TICKS, value));
   }

   private static long ticksToNanos(double value, int minimum) {
      return (long)boundedTicks(value, minimum) * TICK_NANOS;
   }

   private void advance(long now) {
      for (int i = 0; i < 5; i++) {
         if (this.phase == Phase.WAITING || this.phase == Phase.DOUBLE_WAITING) {
            long start = this.phase == Phase.WAITING ? this.primaryAt : this.secondAt;
            if (now - start < 0L) return;
            // Allow ordinary tick jitter, but never replay a long-expired action.
            if (now - start > MAX_UPDATE_GAP_NANOS) {
               this.finishSequence(now);
               continue;
            }
            if (this.phase == Phase.DOUBLE_WAITING) {
               if (this.lastNormalInputGeneration - this.lastPrimaryInputGeneration <= 0L) return;
               if (!this.doubleSprintReset.getValue() || this.noDoubleSprintresetWhenReducingNeeded.getValue()
                  && !CombatOptimizationUtil.shouldReduceSprintKnockback(this.target, this.owner.rotationYaw)) {
                  this.finishSequence(now);
                  continue;
               }
               this.secondReset = true;
            }
            this.phase = Phase.ACTIVE;
            this.activeEligibleAt = start;
            this.activeStarted = false;
            this.lastAppliedInputGeneration = -1L;
            this.remainingDurationInputs = (int)(this.resetDuration / TICK_NANOS);
            return;
         }
         if (this.phase == Phase.ACTIVE) {
            if (this.activeStarted && this.remainingDurationInputs <= 0
               && this.inputGeneration != this.lastAppliedInputGeneration) {
               this.finishActive(now);
               continue;
            }
            if (this.activeStarted ? now - this.lastAppliedAt > MAX_UPDATE_GAP_NANOS
               : now - this.activeEligibleAt > MAX_UPDATE_GAP_NANOS) {
               this.finishSequence(now);
            }
            return;
         }
         if (this.phase == Phase.COOLDOWN && now - this.cooldownUntil >= 0L) {
            this.phase = Phase.IDLE;
            this.owner = null;
            this.ownerWorld = null;
         }
         return;
      }
   }

   private void finishActive(long now) {
      this.releaseResetFlags();
      this.restoreMovement();
      if (!this.secondReset && this.doublePlanned && this.primaryApplied) {
         // Keep the configured earliest time, but measure freshness after the real
         // primary completes. The completed-normal-input barrier remains required.
         if (now - this.secondAt > 0L) this.secondAt = now;
         this.phase = Phase.DOUBLE_WAITING;
      } else {
         this.finishSequence(now);
      }
   }

   private void finishSequence(long now) {
      this.releaseResetFlags();
      this.restoreMovement();
      this.target = null;
      this.doublePlanned = false;
      this.secondReset = false;
      this.cooldownUntil = now + this.cooldownDuration;
      this.phase = this.cooldownDuration > 0L ? Phase.COOLDOWN : Phase.IDLE;
      if (this.phase == Phase.IDLE) {
         this.owner = null;
         this.ownerWorld = null;
      }
   }

   private boolean shouldFailSprintReset() {
      if (!this.failSprintReset.getValue()) {
         this.remainingFailHits = 0;
         this.hitsSinceLastFail = 0;
         return false;
      }
      if (this.remainingFailHits > 0) {
         this.remainingFailHits--;
         return true;
      }
      if (this.hitsSinceLastFail >= boundedTicks(this.failDelay.getLastIntValue(), 0)) {
         this.remainingFailHits = boundedTicks(this.failDuration.nextSecureValue(), 1) - 1;
         this.hitsSinceLastFail = 0;
         this.failDelay.nextSecureValue();
         return true;
      }
      this.hitsSinceLastFail++;
      return false;
   }

   private boolean isBacktrackTooFar(EntityLivingBase attacked) {
      return ClientManagers.moduleManager != null && ClientManagers.moduleManager.backTrack != null
         && ClientManagers.moduleManager.backTrack.isToggled() && ClientManagers.moduleManager.backTrack.improve.getValue()
         && ClientManagers.moduleManager.backTrack.isBacktracking()
         && mc.thePlayer.getDistance(attacked.realPosX, attacked.realPosY, attacked.realPosZ) > 3.0;
   }

   private void saveMovement(float forward, float strafe, boolean sneak) {
      if (this.overriddenInput != null || this.owner == null || this.owner.movementInput == null) return;
      this.overriddenInput = this.owner.movementInput;
      this.savedForward = forward;
      this.savedStrafe = strafe;
      this.savedSneak = sneak;
   }

   private void restoreMovement() {
      if (this.overriddenInput != null) {
         // Restore only values still matching this module's override; preserve newer input.
         if (this.ownedForward && this.overriddenInput.moveForward == this.expectedForward) this.overriddenInput.moveForward = this.savedForward;
         if (this.ownedStrafe && this.overriddenInput.moveStrafe == this.expectedStrafe) this.overriddenInput.moveStrafe = this.savedStrafe;
         if (this.ownedSneak && this.overriddenInput.sneak) this.overriddenInput.sneak = this.savedSneak;
      }
      this.forgetMovementSnapshot();
   }

   private void forgetMovementSnapshot() {
      this.overriddenInput = null;
      this.ownedForward = false;
      this.ownedStrafe = false;
      this.ownedSneak = false;
   }

   private void releaseResetFlags() {
      if (this.owner != null) {
         if (this.ownedWTap) this.owner.sprintResetWTap = false;
         if (this.ownedSTap) this.owner.sprintResetSTap = false;
         if (this.ownedSilent) this.owner.sprintResetSilent = false;
         if (this.ownedForceStop) this.owner.setForceStopSprint(false);
      }
      this.ownedWTap = this.ownedSTap = this.ownedSilent = this.ownedForceStop = false;
   }

   private void clearState() {
      this.releaseResetFlags();
      this.restoreMovement();
      this.phase = Phase.IDLE;
      this.owner = null;
      this.ownerWorld = null;
      this.observedPlayer = null;
      this.observedWorld = null;
      this.target = null;
      this.doublePlanned = false;
      this.secondReset = false;
      this.localDamageSeen = false;
      this.previousLocalHurtTime = 0;
      this.hitsSinceDoubleReset = 0;
      this.hitsSinceLastFail = 0;
      this.remainingFailHits = 0;
      this.secondResetApplied = false;
      this.primaryApplied = false;
      this.contextObserved = false;
      this.activeStarted = false;
      this.remainingDurationInputs = 0;
      this.lastAppliedInputGeneration = -1L;
      this.attackWindowTarget = null;
      this.attackWindowSpent = false;
      this.attackWindowSpentAt = 0L;
      this.observedTargetHurtTime = 0;
      this.inputGeneration = 0L;
      this.lastResetInputGeneration = -1L;
      this.lastPrimaryInputGeneration = -1L;
      this.lastNormalInputGeneration = -1L;
      this.lastSneakSprintInputGeneration = -1L;
      this.hasSneakOverride = false;
      this.hideSneakUntil = 0L;
      this.cooldownDuration = 0L;
   }

   @Override
   public void onOrientCamera(EventOrientCamera event) {
      if (this.isToggled() && mc.thePlayer != null && mc.thePlayer == this.observedPlayer && mc.theWorld == this.observedWorld
         && mc.currentScreen == null && this.hideSneakAnimation != null
         && this.hideSneakAnimation.getValue() && this.hasSneakOverride && this.nowNanos() - this.hideSneakUntil < 0L) event.setEyeHeight(1.62F);
   }

   @Override
   public void onLoadWorld(EventLoadWorld event) {
      this.clearState();
   }

   @Override
   public void onAttackEntity(EventAttackEntity event) {
      // PRE attack callbacks are intent only and can be followed by cancelled packets.
      // The actual outgoing C02 event below is the single request source.
   }

   @Override
   public void onPacket5(EventPacket event) {
      // Worker/Netty replays must not race the game-thread movement state machine.
      // Vanilla and AutoClicker's original attack enqueue occurs on the game thread.
      if (!mc.isCallingFromMinecraftThread() || event.isCancelled()) return;
      Packet packet = event.getOriginalPacket();
      if (packet instanceof C02PacketUseEntity && ((C02PacketUseEntity)packet).getAction() == C02PacketUseEntity.Action.ATTACK
         && ClientManagers.moduleManager != null && ClientManagers.moduleManager.packetHandler != null
         && ClientManagers.moduleManager.packetHandler.shouldDelayOutgoingPacket(packet)) return;
      this.observeOutgoingAttack(packet);
   }

   @Override
   public void onPacketDelay(EventPacketDelay event) {
      // NetworkManager decides whether a selected packet is held only after SEND_NETTY.
      // A held attack must neither spend its hit window nor replay a reset on later flush.
      if (!mc.isCallingFromMinecraftThread() || event.isDelayed()
         || event.hasOutgoingDelay() && ClientManagers.moduleManager != null && ClientManagers.moduleManager.packetHandler != null
            && ClientManagers.moduleManager.packetHandler.isWorldAndPlayerReady()) return;
      this.observeOutgoingAttack(event.getOriginalPacket());
   }

   private void observeOutgoingAttack(Packet packet) {
      if (packet instanceof C02PacketUseEntity && ((C02PacketUseEntity)packet).getAction() == C02PacketUseEntity.Action.ATTACK) {
         if (mc.theWorld == null || mc.thePlayer == null) {
            this.clearState();
            return;
         }
         Entity attacked = ((C02PacketUseEntity)packet).getEntityFromWorld(mc.theWorld);
         if (attacked instanceof EntityLivingBase) this.requestReset((EntityLivingBase)attacked, this.nowNanos());
      }
   }

   private MoreKbModeOption selectWeightedMode() {
      int total = 0;
      for (MoreKbModeOption mode : MoreKbModeOption.values()) {
         if (mode.isSelected()) total += boundedWeight(MoreKbModeOption.getChanceSetting(mode));
      }
      if (total <= 0) return null;
      int roll = DefaultRandomGenerator.instance.nextInt2(0, total - 1);
      for (MoreKbModeOption mode : MoreKbModeOption.values()) {
         if (!mode.isSelected()) continue;
         roll -= boundedWeight(MoreKbModeOption.getChanceSetting(mode));
         if (roll < 0) return mode;
      }
      return null;
   }

   private static int boundedWeight(StringValue setting) {
      if (setting == null) return 0;
      double value = setting.getValue(true);
      return Double.isNaN(value) || Double.isInfinite(value) ? 0 : (int)Math.max(0.0, Math.min(100.0, value));
   }
}
