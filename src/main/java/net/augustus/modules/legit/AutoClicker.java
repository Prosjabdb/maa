package net.augustus.modules.legit;

import java.awt.Color;
import java.util.function.BiFunction;
import net.augustus.modules.Categorys;
import net.augustus.modules.Module;
import net.augustus.events.EventPacket;
import net.augustus.events.listeners.ClickListener;
import net.augustus.settings.WeaponFilterSettings;
import net.augustus.settings.RandomizedRangeSettings;
import net.augustus.events.listeners.MouseMoveListener;
import net.augustus.utils.simulation.EntityMovementPredictor;
import net.augustus.utils.rotation.RotationUtil;
import net.augustus.ClientManagers;
import net.augustus.events.EventClick;
import net.augustus.settings.ModeSetting;
import net.augustus.modules.combat.helper.ClickModuleContext;
import net.augustus.settings.options.MoveHelperModeOption;
import net.augustus.events.listeners.LoadWorldListener;
import net.augustus.events.EventLoadWorld;
import net.augustus.modules.modes.clicking.SimpleClickPatternMode;
import net.augustus.modules.modes.clicking.DistributionClickPatternMode;
import net.augustus.modules.modes.clicking.SimpleV2ClickPatternMode;
import net.augustus.modules.modes.clicking.SmartClickPatternMode;
import net.augustus.modules.modes.clicking.DeviationClickPatternMode;
import net.augustus.modules.modes.clicking.RecordedClickPatternMode;
import net.augustus.modules.modes.clicking.AbstractClickPatternMode;
import net.augustus.modules.modes.clicking.AutoClickerSchedule;
import net.augustus.modules.modes.clicking.AdvancedClickPatternMode;
import net.augustus.modules.modes.clicking.DragClickPatternMode;
import net.augustus.utils.rotation.RayTraceUtil;
import net.augustus.events.EventMouseMove;
import net.augustus.modules.combat.helper.ClickSpeedMonitor;
import net.augustus.utils.player.PlayerUtil;
import net.augustus.events.listeners.TickListener;
import net.augustus.events.listeners.PacketListener;
import net.augustus.settings.SettingVisibilityCondition;
import net.augustus.settings.BooleanValue;
import net.augustus.settings.BooleansSetting;
import net.augustus.settings.DoubleValue;
import net.augustus.settings.StringValue;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class AutoClicker extends Module implements ClickModuleContext, LoadWorldListener, ClickListener, MouseMoveListener, TickListener, PacketListener {
   private static final long DEFERRED_PRESS_MAX_AGE_MS = 300L;
   public final ModeSetting mode;
   private final StringValue cpsLimiter;
   private final BooleanValue cpsLimiterIntave;
   private final BooleansSetting timing;
   private final DoubleValue timingValues;
   private final RandomizedRangeSettings prediction;
   private final RandomizedRangeSettings loseDelay;
   private final RandomizedRangeSettings endurance;
   private final RandomizedRangeSettings enduranceReduction;
   private final RandomizedRangeSettings delayClicksAfterClosingGuiScreen;
   private final BooleanValue reduceCPSIfYouCanNotHitATargett;
   public final BooleanValue critFix;
   public final BooleanValue critFixPacketCheck;
   private final BooleanValue onlyOnTarget;
   public final BooleanValue perfectHit;
   private final BooleanValue noLoopHit;
   private final BooleanValue attackFriends;
   private final BooleanValue longClick;
   private final BooleanValue breakBlocks;
   private final StringValue breakTickDelay;
   public final BooleanValue onlyOnClick;
   private final WeaponFilterSettings weaponFilterSettings;
   public boolean ignoreClickDelay;
   public EntityLivingBase currentTarget;
   private EntityLivingBase lastTarget;
   public final ClickSpeedMonitor clickSpeedMonitor;
   private int ticksSinceEntityHover;
   public boolean critConfirmed;
   private boolean firstClickPending;
   private boolean wasAttackKeyDown;
   private long lastTickTimeMs;
   private int enduranceTicks;
   private boolean enduranceExhausted;
   private long lastTargetSeenTimeMs;
   private boolean clickCycleActive;
   private AbstractClickPatternMode activeClickMode;
   private int deferredAttackPresses;
   private long deferredAttackPressesAt;
   private WorldClient clickContextWorld;
   private EntityPlayerSP clickContextPlayer;

   public AutoClicker() {
       super("AutoClicker", "SelbstständigerClicker", new Color(82, 186, 74), Categorys.LEGIT);
      BiFunction[] biFunctions = new BiFunction[]{
         (obj, obj2) -> new DeviationClickPatternMode((Module)obj, (DoubleValue)obj2),
         (obj3, obj4) -> new DragClickPatternMode((Module)obj3, (DoubleValue)obj4),
         (obj5, obj6) -> new SimpleClickPatternMode((Module)obj5, (DoubleValue)obj6),
         (obj7, obj8) -> new SimpleV2ClickPatternMode((Module)obj7, (DoubleValue)obj8),
         (obj9, obj10) -> new AdvancedClickPatternMode((Module)obj9, (DoubleValue)obj10),
         (obj11, obj12) -> new RecordedClickPatternMode((Module)obj11, (DoubleValue)obj12),
         (obj13, obj14) -> new SmartClickPatternMode((Module)obj13, (DoubleValue)obj14),
         (obj15, obj16) -> new DistributionClickPatternMode((Module)obj15, (DoubleValue)obj16)
      };
      this.mode = new ModeSetting(this, "Mode", "Smart", biFunctions);
      this.cpsLimiter = new StringValue(this, "CPSLimiter", 20.0, 5.0, 40.0, 0);
      this.cpsLimiterIntave = new BooleanValue(this, "CPSLimiterIntave", false);
      this.timing = new BooleansSetting(this, "Timing", "Always", new String[]{"Always", "Other"});
      DoubleValue doubleValue = new DoubleValue(this, "TimingValues", true);
      SettingVisibilityCondition condition = () -> this.isTimingValuesVisible();
      this.timingValues = doubleValue.visibleWhen(condition);
      RandomizedRangeSettings randomizedRangeSettings = (new RandomizedRangeSettings(this, "Prediction", 3.0, 5.0, 1.0, 10.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition2 = () -> this.isPredictionVisible();
      this.prediction = (RandomizedRangeSettings)randomizedRangeSettings.withVisibility(condition2);
      RandomizedRangeSettings randomizedRangeSettings2 = (new RandomizedRangeSettings(this, "LoseDelay", 3.0, 5.0, 1.0, 10.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition3 = () -> this.isLoseDelayVisible();
      this.loseDelay = (RandomizedRangeSettings)randomizedRangeSettings2.withVisibility(condition3);
      RandomizedRangeSettings randomizedRangeSettings3 = (new RandomizedRangeSettings(this, "Endurance", 90.0, 110.0, 1.0, 400.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition4 = () -> {
         return this.timing.getSelectedValue().equals("Other");
      };
      this.endurance = (RandomizedRangeSettings)randomizedRangeSettings3.withVisibility(condition4);
      RandomizedRangeSettings randomizedRangeSettings4 = (new RandomizedRangeSettings(this, "EnduranceReduction", 5.0, 10.0, 1.0, 20.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition5 = () -> this.isEnduranceReductionVisible();
      this.enduranceReduction = (RandomizedRangeSettings)randomizedRangeSettings4.withVisibility(condition5);
      this.delayClicksAfterClosingGuiScreen = (new RandomizedRangeSettings(this, "DelayClicksAfterClosingGuiScreen", 3.0, 5.0, 1.0, 20.0, 0)).withoutNotInARow();
      BooleanValue booleanValue = new BooleanValue(this, "ReduceCPSIfYouCanNotHitATargett", false);
      String str = "ReduceCPSIfYouCanNotHitATarget";
      this.reduceCPSIfYouCanNotHitATargett = (BooleanValue)booleanValue.withDisplayName(str);
      this.critFix = new BooleanValue(this, "CritFix", true);
      BooleanValue booleanValue2 = new BooleanValue(this, "CritFixPacketCheck", true);
      BooleanValue critFix2 = this.critFix;
      this.critFix.getClass();
      BooleanValue booleanValue3 = critFix2;
      SettingVisibilityCondition condition6 = () -> booleanValue3.getValue();
      this.critFixPacketCheck = (BooleanValue)booleanValue2.withVisibility(condition6);
      this.onlyOnTarget = new BooleanValue(this, "OnlyOnTarget", false);
      this.perfectHit = new BooleanValue(this, "PerfectHit", false);
      this.noLoopHit = new BooleanValue(this, "NoLoopHit", false);
      this.attackFriends = new BooleanValue(this, "AttackFriends", false);
      BooleanValue booleanValue4 = new BooleanValue(this, "LongClick", false);
      SettingVisibilityCondition condition7 = () -> this.isLongClickVisible();
      this.longClick = (BooleanValue)booleanValue4.withVisibility(condition7);
      this.breakBlocks = (BooleanValue)(new BooleanValue(this, "BreakBlocks", false)).markVisualOnly();
      StringValue stringValue = new StringValue(this, "BreakTickDelay", 5.0, 0.0, 20.0, 0);
      critFix2 = this.breakBlocks;
      this.breakBlocks.getClass();
      BooleanValue booleanValue5 = critFix2;
      SettingVisibilityCondition condition8 = () -> booleanValue5.getValue();
      this.breakTickDelay = (StringValue)stringValue.visibleWhen(condition8).markVisualOnly();
      this.onlyOnClick = (BooleanValue)(new BooleanValue(this, "OnlyOnClick", true)).markVisualOnly();
      this.weaponFilterSettings = new WeaponFilterSettings(this);
      this.ignoreClickDelay = false;
      this.currentTarget = null;
      this.lastTarget = null;
      this.clickSpeedMonitor = new ClickSpeedMonitor(60);
      this.ticksSinceEntityHover = 0;
      this.critConfirmed = false;
      this.firstClickPending = false;
      this.wasAttackKeyDown = false;
      this.lastTickTimeMs = 0L;
      this.enduranceTicks = 0;
      this.enduranceExhausted = false;
      this.deferredAttackPresses = 0;
      this.deferredAttackPressesAt = 0L;
   }

   public AutoClicker(boolean flag) {
       super("AutoClicker");
      BiFunction[] biFunctions = new BiFunction[]{
         (obj, obj2) -> new DeviationClickPatternMode((Module)obj, (DoubleValue)obj2),
         (obj3, obj4) -> new DragClickPatternMode((Module)obj3, (DoubleValue)obj4),
         (obj5, obj6) -> new SimpleClickPatternMode((Module)obj5, (DoubleValue)obj6),
         (obj7, obj8) -> new SimpleV2ClickPatternMode((Module)obj7, (DoubleValue)obj8),
         (obj9, obj10) -> new AdvancedClickPatternMode((Module)obj9, (DoubleValue)obj10),
         (obj11, obj12) -> new RecordedClickPatternMode((Module)obj11, (DoubleValue)obj12),
         (obj13, obj14) -> new SmartClickPatternMode((Module)obj13, (DoubleValue)obj14),
         (obj15, obj16) -> new DistributionClickPatternMode((Module)obj15, (DoubleValue)obj16)
      };
      this.mode = new ModeSetting(this, "Mode", "Smart", biFunctions);
      this.cpsLimiter = new StringValue(this, "CPSLimiter", 20.0, 5.0, 40.0, 0);
      this.cpsLimiterIntave = new BooleanValue(this, "CPSLimiterIntave", false);
      this.timing = new BooleansSetting(this, "Timing", "Always", new String[]{"Always", "Other"});
      DoubleValue doubleValue = new DoubleValue(this, "TimingValues", true);
      SettingVisibilityCondition condition = () -> this.isTimingValuesVisible();
      this.timingValues = doubleValue.visibleWhen(condition);
      RandomizedRangeSettings randomizedRangeSettings = (new RandomizedRangeSettings(this, "Prediction", 3.0, 5.0, 1.0, 10.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition2 = () -> this.isPredictionVisible();
      this.prediction = (RandomizedRangeSettings)randomizedRangeSettings.withVisibility(condition2);
      RandomizedRangeSettings randomizedRangeSettings2 = (new RandomizedRangeSettings(this, "LoseDelay", 3.0, 5.0, 1.0, 10.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition3 = () -> this.isLoseDelayVisible();
      this.loseDelay = (RandomizedRangeSettings)randomizedRangeSettings2.withVisibility(condition3);
      RandomizedRangeSettings randomizedRangeSettings3 = (new RandomizedRangeSettings(this, "Endurance", 90.0, 110.0, 1.0, 400.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition4 = () -> {
         return this.timing.getSelectedValue().equals("Other");
      };
      this.endurance = (RandomizedRangeSettings)randomizedRangeSettings3.withVisibility(condition4);
      RandomizedRangeSettings randomizedRangeSettings4 = (new RandomizedRangeSettings(this, "EnduranceReduction", 5.0, 10.0, 1.0, 20.0, 0, this.timingValues)).withoutNotInARow();
      SettingVisibilityCondition condition5 = () -> this.isEnduranceReductionVisible();
      this.enduranceReduction = (RandomizedRangeSettings)randomizedRangeSettings4.withVisibility(condition5);
      this.delayClicksAfterClosingGuiScreen = (new RandomizedRangeSettings(this, "DelayClicksAfterClosingGuiScreen", 3.0, 5.0, 1.0, 20.0, 0)).withoutNotInARow();
      BooleanValue booleanValue = new BooleanValue(this, "ReduceCPSIfYouCanNotHitATargett", false);
      String str = "ReduceCPSIfYouCanNotHitATarget";
      this.reduceCPSIfYouCanNotHitATargett = (BooleanValue)booleanValue.withDisplayName(str);
      this.critFix = new BooleanValue(this, "CritFix", true);
      BooleanValue booleanValue2 = new BooleanValue(this, "CritFixPacketCheck", true);
      BooleanValue critFix2 = this.critFix;
      this.critFix.getClass();
      BooleanValue booleanValue3 = critFix2;
      SettingVisibilityCondition condition6 = () -> booleanValue3.getValue();
      this.critFixPacketCheck = (BooleanValue)booleanValue2.withVisibility(condition6);
      this.onlyOnTarget = new BooleanValue(this, "OnlyOnTarget", false);
      this.perfectHit = new BooleanValue(this, "PerfectHit", false);
      this.noLoopHit = new BooleanValue(this, "NoLoopHit", false);
      this.attackFriends = new BooleanValue(this, "AttackFriends", false);
      BooleanValue booleanValue4 = new BooleanValue(this, "LongClick", false);
      SettingVisibilityCondition condition7 = () -> this.isLongClickVisible();
      this.longClick = (BooleanValue)booleanValue4.withVisibility(condition7);
      this.breakBlocks = (BooleanValue)(new BooleanValue(this, "BreakBlocks", false)).markVisualOnly();
      StringValue stringValue = new StringValue(this, "BreakTickDelay", 5.0, 0.0, 20.0, 0);
      critFix2 = this.breakBlocks;
      this.breakBlocks.getClass();
      BooleanValue booleanValue5 = critFix2;
      SettingVisibilityCondition condition8 = () -> booleanValue5.getValue();
      this.breakTickDelay = (StringValue)stringValue.visibleWhen(condition8).markVisualOnly();
      this.onlyOnClick = (BooleanValue)(new BooleanValue(this, "OnlyOnClick", true)).markVisualOnly();
      this.weaponFilterSettings = new WeaponFilterSettings(this);
      this.ignoreClickDelay = false;
      this.currentTarget = null;
      this.lastTarget = null;
      this.clickSpeedMonitor = new ClickSpeedMonitor(60);
      this.ticksSinceEntityHover = 0;
      this.critConfirmed = false;
      this.firstClickPending = false;
      this.wasAttackKeyDown = false;
      this.lastTickTimeMs = 0L;
      this.enduranceTicks = 0;
      this.enduranceExhausted = false;
      this.deferredAttackPresses = 0;
      this.deferredAttackPressesAt = 0L;
   }

   @Override
   public void onEnable() {
      this.resetChangedContext();
      this.resetClickCycle();
      this.currentTarget = null;
      this.lastTarget = null;
      this.enduranceTicks = 0;
      this.enduranceExhausted = false;
      this.ticksSinceEntityHover = 0;
      this.critConfirmed = false;
      this.firstClickPending = true;
      this.wasAttackKeyDown = false;
      this.lastTickTimeMs = this.clickTimeMillis();
      this.delayClicksAfterClosingGuiScreen.nextValue();
   }

   @Override
   public void onDisable() {
      // Retire old-context ownership before returning current-context physical taps.
      this.resetChangedContext();
      this.returnDeferredAttackPresses(null, false);
      this.resetClickCycle();
      this.currentTarget = null;
      this.lastTarget = null;
      this.wasAttackKeyDown = false;
      this.critConfirmed = false;
      this.enduranceTicks = 0;
      this.enduranceExhausted = false;
      this.clickContextWorld = null;
      this.clickContextPlayer = null;
   }

   @Override
   public void updateEventSubscriptions() {
      byte b = 7;
      this.toggleEventSubscription(b);
      byte b2 = 17;
      this.toggleEventSubscription(b2);
      byte b3 = 19;
      this.toggleEventSubscription(b3);
      byte b4 = 40;
      this.toggleEventSubscription(b4);
      byte b5 = 26;
      this.toggleEventSubscription(b5);
   }

   @Override
   public void onPacket(EventPacket event) {
      // Packet callbacks only inspect ownership; main-thread hooks retire changed contexts.
      if (mc != null && mc.theWorld == this.clickContextWorld && mc.thePlayer == this.clickContextPlayer
         && this.critFix.getValue() && this.critFixPacketCheck.getValue()) {
         Packet packet = event.getPacket();
         if (packet instanceof S0BPacketAnimation && mc.theWorld != null) {
            S0BPacketAnimation packet2 = (S0BPacketAnimation)packet;
            if (packet2.getAnimationType() != 4) {
               return;
            }

            Entity entityByID = mc.theWorld.getEntityByID(packet2.getEntityID());
            if (this.lastTarget != null && entityByID != null && entityByID.getEntityId() == this.lastTarget.getEntityId()) {
               this.critConfirmed = true;
            }
         }
      }
   }

   @Override
   public void onTick3() {
      this.resetChangedContext();
      long now = this.clickTimeMillis();
      int duration = (int)Math.max(1L, Math.min(200L, now - this.lastTickTimeMs));
      this.lastTickTimeMs = now;
      if (!this.hasPlayableContext()) {
         this.resetClickCycle();
         this.currentTarget = null;
         this.lastTarget = null;
         this.critConfirmed = false;
         this.wasAttackKeyDown = false;
      }
      AbstractClickPatternMode clickMode = this.getClickMode();
      if (clickMode instanceof RecordedClickPatternMode) {
         ((RecordedClickPatternMode)clickMode).setTickDurationMs(duration);
      }
   }

   @Override
   public void onMouseMove(EventMouseMove event) {
      this.resetChangedContext();
      if (!this.hasPlayableContext()) {
         this.resetClickCycle();
         this.currentTarget = null;
         this.lastTarget = null;
         this.critConfirmed = false;
         this.wasAttackKeyDown = false;
         return;
      }
      AbstractClickPatternMode clickMode = this.getClickMode();
      if (clickMode != this.activeClickMode) {
         this.ignoreClickDelay = false;
         if (this.activeClickMode instanceof RecordedClickPatternMode) {
            ((RecordedClickPatternMode)this.activeClickMode).discardBoundedReplay();
         }
         return;
      }
      if (this.clickCycleActive && clickMode instanceof RecordedClickPatternMode) {
         if (!this.canClick() || mc.thePlayer.isUsingItem() || this.shouldBreakBlock()
            || this.noLoopHit.getValue() && mc.remainingTicksInFrame != 0 || this.isExplicitAttackVetoed(0)) {
            this.ignoreClickDelay = false;
            ((RecordedClickPatternMode)clickMode).discardBoundedReplay();
            return;
         }
         ((RecordedClickPatternMode)clickMode).onMouseMoveBounded(event, this.clickTimeMillis());
      }
   }

   @Override
   public void onClick(EventClick event) {
      this.resetChangedContext();
      if (event.isCancelled() || event.isBlockAllClicks()) {
         this.resetClickCycle();
         return;
      }
      if (!this.hasPlayableContext()) {
         this.recoverEndurance();
         this.resetClickCycle();
         this.currentTarget = null;
         this.lastTarget = null;
         this.wasAttackKeyDown = false;
         this.critConfirmed = false;
         if (mc != null && mc.currentScreen != null && mc.previousScreen != null) {
            this.delayClicksAfterClosingGuiScreen.nextValue();
         }
         return;
      }

      this.expireStaleDeferredPresses();
      long now = this.clickTimeMillis();
      this.currentTarget = this.resolveCurrentTarget();
      if (this.currentTarget != null) {
         this.lastTarget = this.currentTarget;
         this.lastTargetSeenTimeMs = now;
      } else if (now - this.lastTargetSeenTimeMs >= 2000L) {
         this.lastTarget = null;
      }

      boolean attackDown = this.isAttackActivationDown();
      if (this.onlyOnClick.getValue() && attackDown && !this.wasAttackKeyDown) {
         this.firstClickPending = true;
      }
      this.wasAttackKeyDown = attackDown;
      AbstractClickPatternMode clickMode = this.getClickMode();
      if (clickMode != this.activeClickMode) {
         // Mode state may reset without invalidating physical taps already owned here.
         this.resetClickCycle(true);
         this.activeClickMode = clickMode;
      }

      if (!this.canClick() || !this.checkTimingAndEndurance(3.0, this.prediction.getLastIntValue())) {
         this.returnDeferredAttackPresses(event, true);
         this.recoverEndurance();
         this.resetClickCycle(this.deferredAttackPresses > 0);
      } else if (this.shouldBreakBlock()) {
         // The EventClick hold belongs to this input pass only; never mutate the real binding.
         this.returnDeferredAttackPresses(event, true);
         this.resetClickCycle(this.deferredAttackPresses > 0);
         event.setLeftMouseDown(true);
      } else if (mc.thePlayer.isUsingItem()) {
         this.returnDeferredAttackPresses(event, true);
         this.resetClickCycle(this.deferredAttackPresses > 0);
      } else {
         if (this.noLoopHit.getValue() && mc.remainingTicksInFrame != 0) {
            // Minecraft consumes its native queue after every input tick. Keep real taps
            // until the allowed final tick, without advancing a mode's click deadline.
            this.collectQueuedAttackPresses();
            if (this.isHardAttackVetoed()) this.clearDeferredAttackPresses();
            this.ignoreClickDelay = false;
            this.discardCurrentReplay();
            event.setLeftMouseDown(false);
            event.setDelayBlockBreak(false);
            event.setOverrideBlockBreak(true);
            event.setBreakingBlock(false);
         } else {
            this.enduranceTicks = Math.min(this.enduranceTicks + 1, 10000);
            if (!this.clickCycleActive) {
               this.firstClickPending = true;
               this.clickCycleActive = true;
            }
            this.collectQueuedAttackPresses();
            int physicalPresses = this.deferredAttackPresses;
            int clicks = this.computeClickCount(event, physicalPresses);
            this.consumeDeferredAttackPresses(Math.min(physicalPresses, Math.max(0, clicks)));
            this.applyClicks(event, clicks);
            event.setDelayBlockBreak(this.longClick.getValue());
            if (!this.longClick.getValue()) {
               event.setLeftMouseDown(false);
            }
            if (this.isInstantClickMode()) {
               event.setOverrideBlockBreak(true);
               event.setBreakingBlock(this.ignoreClickDelay);
            }
         }
      }

      this.ticksSinceEntityHover = Math.min(this.ticksSinceEntityHover + 1, 10000);
      if (clickMode != null) {
         clickMode.onTick2();
      }
   }

   @Override
   public void onLoadWorld(EventLoadWorld event) {
      this.resetClickCycle();
      this.currentTarget = null;
      this.lastTarget = null;
      this.wasAttackKeyDown = false;
      this.critConfirmed = false;
      this.ticksSinceEntityHover = 0;
      this.enduranceTicks = 0;
      this.enduranceExhausted = false;
      this.clickContextWorld = null;
      this.clickContextPlayer = null;
   }

   private void resetChangedContext() {
      WorldClient world = mc == null ? null : mc.theWorld;
      EntityPlayerSP player = mc == null ? null : mc.thePlayer;
      if (this.clickContextWorld == null && this.clickContextPlayer == null) {
         this.clickContextWorld = world;
         this.clickContextPlayer = player;
         return;
      }
      if (world != this.clickContextWorld || player != this.clickContextPlayer) {
         // Same-dimension respawns replace the player without firing EventLoadWorld.
         // Retire only automation ownership; fresh native presses belong to the new context.
         this.resetClickCycle();
         this.currentTarget = null;
         this.lastTarget = null;
         this.critConfirmed = false;
         this.wasAttackKeyDown = false;
         this.enduranceTicks = 0;
         this.enduranceExhausted = false;
         this.ticksSinceEntityHover = 0;
         this.lastTargetSeenTimeMs = 0L;
         this.lastTickTimeMs = this.clickTimeMillis();
         this.clickContextWorld = world;
         this.clickContextPlayer = player;
      }
   }

   /** A monotonic clock shared with AutoClicker's time-based pattern modes. */
   protected long clickTimeMillis() {
      return System.nanoTime() / 1000000L;
   }

   private AbstractClickPatternMode getClickMode() {
      return this.mode != null && this.mode.getAbstractSubMode() instanceof AbstractClickPatternMode
         ? (AbstractClickPatternMode)this.mode.getAbstractSubMode() : null;
   }

   private boolean hasPlayableContext() {
      return mc != null && mc.theWorld != null && mc.thePlayer != null && mc.gameSettings != null
         && mc.gameSettings.keyBindAttack != null && mc.inGameHasFocus && !mc.isGamePaused()
         && mc.isNotInGui();
   }

   private boolean isAttackActivationDown() {
      KeyBinding attack = mc.gameSettings.keyBindAttack;
      // Both mouse and keyboard bindings are already normalized by Minecraft's input loop.
      // Reading the queue must not consume a quick press before the normal click consumer.
      return attack.getKeyCode() != 0 && (attack.isKeyDown() || attack.getPressTime() > 0 || this.deferredAttackPresses > 0);
   }

   private void collectQueuedAttackPresses() {
      KeyBinding attack = mc.gameSettings.keyBindAttack;
      int queued = Math.max(0, attack.getPressTime());
      if (queued > 0) {
         this.takeOwnershipOfPresses(queued);
         attack.setPressTime(0);
      }
   }

   private void takeOwnershipOfPresses(int presses) {
      if (presses <= 0) return;
      this.expireStaleDeferredPresses();
      if (this.deferredAttackPresses <= 0) this.deferredAttackPressesAt = this.clickTimeMillis();
      this.deferredAttackPresses = (int)Math.min(AutoClickerSchedule.MAX_CLICKS_PER_BURST,
         (long)this.deferredAttackPresses + (long)presses);
   }

   private void consumeDeferredAttackPresses(int consumed) {
      if (consumed <= 0) return;
      this.deferredAttackPresses = Math.max(0, this.deferredAttackPresses - consumed);
      if (this.deferredAttackPresses == 0) this.deferredAttackPressesAt = 0L;
   }

   private void clearDeferredAttackPresses() {
      this.deferredAttackPresses = 0;
      this.deferredAttackPressesAt = 0L;
   }

   private boolean isDeferredPressExpired() {
      if (this.deferredAttackPresses <= 0) return false;
      long age = this.clickTimeMillis() - this.deferredAttackPressesAt;
      return age < 0L || age > DEFERRED_PRESS_MAX_AGE_MS;
   }

   private void expireStaleDeferredPresses() {
      if (this.isDeferredPressExpired()) this.clearDeferredAttackPresses();
   }

   /** Retain taps only through limiter pressure; disable immediately retires ownership. */
   private void returnDeferredAttackPresses(EventClick event, boolean allowRetain) {
      int owned = this.deferredAttackPresses;
      if (owned <= 0 || !this.hasPlayableContext() || this.isDeferredPressExpired() || this.isHardAttackVetoed()) {
         this.clearDeferredAttackPresses();
         return;
      }
      KeyBinding attack = mc.gameSettings.keyBindAttack;
      long combined = (long)Math.max(0, attack.getPressTime()) + (long)owned;
      int returned = (int)Math.min(Integer.MAX_VALUE, combined);
      // These are native presses being handed back, not a new automation request.
      // Explicit attack vetoes still win; a pass-through gate cannot bypass them.
      boolean limited = this.cpsLimiterIntave.getValue() ? this.clickSpeedMonitor.isExceedsCpsLimit()
         : this.remainingCpsBudget(event, returned) < returned;
      if (limited) {
         if (!allowRetain) this.clearDeferredAttackPresses();
         return;
      }
      attack.setPressTime(returned);
      this.clearDeferredAttackPresses();
   }

   private void resetClickCycle() {
      this.resetClickCycle(false);
   }

   private void resetClickCycle(boolean keepOwnedPresses) {
      this.ignoreClickDelay = false;
      this.clickCycleActive = false;
      this.firstClickPending = false;
      if (!keepOwnedPresses) this.clearDeferredAttackPresses();
      if (this.activeClickMode instanceof DeviationClickPatternMode) {
         ((DeviationClickPatternMode)this.activeClickMode).resetBoundedTiming();
      } else if (this.activeClickMode instanceof RecordedClickPatternMode) {
         ((RecordedClickPatternMode)this.activeClickMode).resetBoundedTiming();
      } else if (this.activeClickMode instanceof DistributionClickPatternMode) {
         ((DistributionClickPatternMode)this.activeClickMode).resetBoundedTiming();
      }
   }

   private void recoverEndurance() {
      boolean flag = true;
      this.enduranceTicks = Math.max(this.enduranceTicks - this.enduranceReduction.nextInt(flag), 0);
      if (this.enduranceTicks == 0) {
         this.enduranceExhausted = false;
      }
   }

   private int computeClickCount(EventClick event, int physicalPresses) {
      if (this.currentTarget != null && this.currentTarget.hurtTime == 10) {
         this.critConfirmed = false;
      }

      int modeClickCount = this.getModeClickCount();
      if (this.firstClickPending) {
         if (modeClickCount <= 0 && !this.onlyOnClick.getValue()) {
            modeClickCount = 1;
         }

         this.firstClickPending = false;
      }

      if (this.perfectHit.getValue()
         && mc.objectMouseOver != null
         && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
         && mc.objectMouseOver.entityHit instanceof EntityLivingBase
         && !this.shouldReduceCpsForTarget()) {
         EntityLivingBase entityHit = (EntityLivingBase)mc.objectMouseOver.entityHit;
         if (entityHit.hurtTime == 0 || entityHit.hurtTime == 1) {
            modeClickCount = 1;
         }
      }

      // A newly queued tap is a distinct input, even when the preceding tick also
      // contained a released quick tap. Do not add it a second time to a due mode click.
      modeClickCount = Math.max(modeClickCount, physicalPresses);

      if (ClientManagers.moduleManager.moveHelper.isToggled() && MoveHelperModeOption.HIT_SELECTION.isSelected() && ClientManagers.moduleManager.moveHelper.shouldHitSelect()) {
         modeClickCount = 0;
         this.ignoreClickDelay = false;
         this.discardCurrentReplay();
      } else if (modeClickCount == 0
         && ClientManagers.moduleManager.moveHelper.isToggled()
         && MoveHelperModeOption.HIT_SELECTION.isSelected()
         && !ClientManagers.moduleManager.moveHelper.shouldHitSelect()
         && ClientManagers.moduleManager.moveHelper.isPreviousShouldHitSelect()) {
         modeClickCount = 1;
      } else if (modeClickCount == 0 && this.critFix.getValue() && !this.critConfirmed && this.canCriticalHit()) {
         modeClickCount = 1;
      }

      // These are final safety gates: perfect-hit/critical assistance cannot bypass them.
      modeClickCount = Math.max(0, Math.min(modeClickCount, AutoClickerSchedule.MAX_CLICKS_PER_BURST));
      boolean intaveLimiter = this.cpsLimiterIntave.getValue();
      if (this.isHardAttackVetoed()) {
         this.clearDeferredAttackPresses();
         this.ignoreClickDelay = false;
         this.discardCurrentReplay();
         return 0;
      }
      if (intaveLimiter && this.clickSpeedMonitor.isExceedsCpsLimit()) {
         this.ignoreClickDelay = false;
         this.discardCurrentReplay();
         return 0;
      }

      // The Intave monitor replaces the numeric limiter, as in the existing path.
      if (intaveLimiter) return modeClickCount;
      // Starting a held press can invoke Minecraft's click action even with no due clicks.
      int allowedByLimiter = this.remainingCpsBudget(event, Math.max(1, modeClickCount));
      if (allowedByLimiter <= 0) {
         this.ignoreClickDelay = false;
         this.discardCurrentReplay();
         return 0;
      }
      return Math.min(modeClickCount, allowedByLimiter);
   }

   private boolean isExplicitAttackVetoed(int requestedClicks) {
      if (this.isHardAttackVetoed()) {
         return true;
      }
      if (this.cpsLimiterIntave.getValue()) {
         return this.clickSpeedMonitor.isExceedsCpsLimit();
      }
      return this.wouldExceedCpsLimiter(requestedClicks);
   }

   private boolean isHardAttackVetoed() {
      return (this.onlyOnTarget.getValue() && (mc.objectMouseOver == null || mc.objectMouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY))
         || this.isTargetingFriend()
         || ClientManagers.moduleManager.smartClicking.isSuppressingClicks()
         || ClientManagers.moduleManager.moveHelper.isToggled() && MoveHelperModeOption.HIT_SELECTION.isSelected()
            && ClientManagers.moduleManager.moveHelper.shouldHitSelect();
   }

   private boolean wouldExceedCpsLimiter(int requestedClicks) {
      double limit = this.cpsLimiter.getValue();
      if (!Double.isFinite(limit)) {
         return true;
      }
      double used = EventClick.recentClicksBuffer.sum();
      return used + (double)Math.max(0, requestedClicks) > limit + 1.0E-9;
   }

   private int remainingCpsBudget(EventClick event, int requestedClicks) {
      double limit = this.cpsLimiter.getValue();
      if (!Double.isFinite(limit)) {
         return 0;
      }
      double used = EventClick.recentClicksBuffer.sum();
      if (event != null) {
         used += (double)Math.max(0, event.getLeftClicks());
      }
      int remaining = (int)Math.floor(limit - used + 1.0E-9);
      return Math.max(0, Math.min(Math.max(0, requestedClicks), remaining));
   }

   private void discardCurrentReplay() {
      AbstractClickPatternMode clickMode = this.getClickMode();
      if (clickMode instanceof RecordedClickPatternMode) {
         ((RecordedClickPatternMode)clickMode).discardBoundedReplay();
      }
   }

   private int getModeClickCount() {
      AbstractClickPatternMode clickMode = this.getClickMode();
      long now = this.clickTimeMillis();
      if (clickMode instanceof DeviationClickPatternMode) {
         return ((DeviationClickPatternMode)clickMode).computeClicksBounded(null, now);
      } else if (clickMode instanceof RecordedClickPatternMode) {
         return ((RecordedClickPatternMode)clickMode).computeClicksBounded(null, now);
      } else if (clickMode instanceof DistributionClickPatternMode) {
         return ((DistributionClickPatternMode)clickMode).computeClicksBounded(null, now);
      }
      return clickMode == null ? 0 : clickMode.computeClicks(null);
   }

   private boolean isTargetingFriend() {
      if (mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
         Entity entityHit = mc.objectMouseOver.entityHit;
         if (ClientManagers.moduleManager.midClick.isFriend(entityHit) && !ClientManagers.moduleManager.midClick.autoUnfriendTriggered && !this.attackFriends.getValue()) {
            return true;
         }
      }

      return false;
   }

   private boolean canCriticalHit() {
      if (mc.objectMouseOver == null
         || mc.objectMouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY
         || !(mc.objectMouseOver.entityHit instanceof EntityLivingBase)) {
         return false;
      }
      return ClientManagers.moduleManager.criticals.isToggled()
         || mc.thePlayer.fallDistance > 0.0F
            && !mc.thePlayer.onGround
            && !mc.thePlayer.isOnLadder()
            && !mc.thePlayer.isInWater()
            && !mc.thePlayer.isPotionActive(Potion.blindness)
            && mc.thePlayer.ridingEntity == null;
   }

   private boolean shouldBreakBlock() {
      return this.breakBlocks.getValue() && mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK && (double)this.ticksSinceEntityHover > this.breakTickDelay.getValue();
   }

   private boolean shouldReduceCpsForTarget() {
      return this.reduceCPSIfYouCanNotHitATargett.getValue()
         && this.currentTarget != null
         && this.currentTarget.hurtTime == 0
         && this.isRecentTargetDamageWindow();
   }

   private boolean isRecentTargetDamageWindow() {
      // lastDamageAttackTime is stamped by Minecraft using wall time, not the click clock.
      long elapsed = System.currentTimeMillis() - this.currentTarget.lastDamageAttackTime;
      return elapsed > 75L && elapsed < 225L;
   }

   private void applyClicks(EventClick event, int n) {
      if (mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
         this.ticksSinceEntityHover = 0;
      }

      if (this.canCriticalHit() && n > 0) {
         this.critConfirmed = true;
         boolean flag = true;
         event.setCriticalHit(flag);
      }

      this.collectQueuedAttackPresses();
      if (this.isHardAttackVetoed()) this.clearDeferredAttackPresses();
      event.addLeftClicks(n);
   }

   private boolean canClick() {
      AbstractClickPatternMode clickMode = this.getClickMode();
      return this.hasPlayableContext() && clickMode != null && this.weaponFilterSettings.isHeldItemAllowed()
         && (!(clickMode instanceof RecordedClickPatternMode) || ((RecordedClickPatternMode)clickMode).isBoundedClickingAvailable())
         && (!(clickMode instanceof DeviationClickPatternMode) || ((DeviationClickPatternMode)clickMode).isBoundedClickingAvailable())
         && (!this.onlyOnClick.getValue() || this.isAttackActivationDown())
         && mc.isNotInGui()
         && mc.getTicksWithoutScreen() >= this.delayClicksAfterClosingGuiScreen.getLastIntValue();
   }

   private boolean checkTimingAndEndurance(double d, int n) {
      if (!this.timing.getSelectedValue().equals("Other")) {
         return true;
      } else if (this.enduranceTicks <= this.endurance.getLastIntValue() && !this.enduranceExhausted) {
         if (mc.ticksLookingAtEntity == 1) {
            this.loseDelay.nextValue();
            this.prediction.nextValue();
         }

         if ((mc.objectMouseOver == null || mc.objectMouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY) && mc.ticksNotLookingAtEntity > this.loseDelay.getLastIntValue()) {
            if (this.enduranceTicks > this.endurance.getLastIntValue() / 2) {
               return false;
            } else {
               MovingObjectPosition hit = RayTraceUtil.rayTrace(
                  1.0F, mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, 10.0, 6.0, 1.0
               );
               if (hit != null && hit.entityHit instanceof EntityLivingBase) {
                  EntityLivingBase entityHit = (EntityLivingBase)hit.entityHit;
                  int horizon = Math.max(2, n);

                  for (int i = 1; i < horizon; i++) {
                     Vec3 vec = EntityMovementPredictor.extrapolateLinearHorizontal((EntityLivingBase)hit.entityHit, i);
                     AxisAlignedBB box = RotationUtil.createEntityBoxAt(entityHit, vec);
                     double[] doubles = PlayerUtil.predictPlayerPosition(i - 1, mc.thePlayer);
                     Vec3 vec2 = new Vec3(doubles[0], doubles[1] + (double)mc.thePlayer.getEyeHeight(), doubles[2]);
                     Vec3 vec3 = RotationUtil.clampPointToBox(vec2, box);
                     if (vec2.distanceTo(vec3) < d) {
                        return true;
                     }
                  }

                  return false;
               } else {
                  return false;
               }
            }
         } else {
            return true;
         }
      } else {
         if (!this.enduranceExhausted) {
            this.endurance.nextValue();
         }

         this.enduranceExhausted = true;
         return false;
      }
   }

   private EntityLivingBase resolveCurrentTarget() {
      if (ClientManagers.moduleManager.aimBot.isToggled() && ClientManagers.moduleManager.aimBot.target != null) {
         return ClientManagers.moduleManager.aimBot.target;
      } else {
         return mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && mc.objectMouseOver.entityHit instanceof EntityLivingBase
            ? (EntityLivingBase)mc.objectMouseOver.entityHit
            : null;
      }
   }

   private boolean isInstantClickMode() {
      AbstractClickPatternMode clickMode = this.getClickMode();
      return clickMode != null && clickMode.simulatesMousePress();
   }

   @Override
   public EntityLivingBase getTarget() {
      return this.currentTarget;
   }

   @Override
   public int applyHitReduction(int n) {
      if (!this.shouldReduceCpsForTarget()) {
         return n;
      } else {
         this.ignoreClickDelay = false;
         if (ClientManagers.moduleManager.debug.devToggleF != null && ClientManagers.moduleManager.debug.devToggleF.getValue() && ClientManagers.moduleManager.debug.isToggled()) {
            String str = "Reduce hits";
            ClientManagers.moduleManager.debug.sendChatMessage2(str);
         }

         return 0;
      }
   }

   @Override
   public void setHoldingAttack(boolean flag) {
      this.ignoreClickDelay = flag;
   }

   @Override
   public boolean hasLandedCrit() {
      return this.critConfirmed;
   }

   @Override
   public boolean isCritFixEnabled() {
      return this.critFix.getValue();
   }

   private boolean isLongClickVisible() {
      return !this.isInstantClickMode();
   }

   private boolean isEnduranceReductionVisible() {
      return this.timing.getSelectedValue().equals("Other");
   }

   private boolean isLoseDelayVisible() {
      return this.timing.getSelectedValue().equals("Other");
   }

   private boolean isPredictionVisible() {
      return this.timing.getSelectedValue().equals("Other");
   }

   private boolean isTimingValuesVisible() {
      return !this.timing.getSelectedValue().equals("Always");
   }

}
