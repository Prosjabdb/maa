package net.augustus.modules.legit;

import net.minecraft.util.MovingObjectPosition;
import java.awt.Color;
import java.util.Optional;
import java.util.function.ToDoubleFunction;
import net.augustus.modules.Categorys;
import net.augustus.modules.Module;
import net.augustus.settings.WeaponFilterSettings;
import net.augustus.settings.RandomizedRangeSettings;
import net.augustus.settings.LookDownDisableSettings;
import net.augustus.events.listeners.MouseMoveListener;
import net.augustus.ClientManagers;
import net.augustus.utils.math.DefaultRandomGenerator;
import net.augustus.events.listeners.LoadWorldListener;
import net.augustus.utils.combat.EntityTargetFilter;
import net.augustus.events.EventLoadWorld;
import net.augustus.utils.combat.EntityTypeUtil;
import net.augustus.utils.combat.TargetFilterPresets;
import net.augustus.utils.combat.EntityTargetSelector;
import net.augustus.events.EventMouseMove;
import net.augustus.utils.TickCounter;
import net.augustus.Augustus;
import net.augustus.events.listeners.TickListener;
import net.augustus.settings.TargetSelectionSettings;
import net.augustus.settings.SettingVisibilityCondition;
import net.augustus.utils.rotation.Rotation;
import net.augustus.settings.BooleanValue;
import net.augustus.settings.BooleansSetting;
import net.augustus.settings.DoubleValue;
import net.augustus.settings.StringValue;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;

public class AimAssist extends Module implements LoadWorldListener, TickListener, MouseMoveListener {
   private final RandomizedRangeSettings preAimRange;
   private BooleansSetting mode;
   private SettingVisibilityCondition stableModeCondition;
   private SettingVisibilityCondition experimentalModeCondition;
   private StringValue strength;
   private StringValue fasterMouseMovement;
   private final DoubleValue improveYourAimInput;
   private final StringValue ownHorizontalRotationMultiplier;
   private final StringValue ownVerticalRotationMultiplier;
   private final StringValue horizontalAssistMultiplier;
   private final StringValue verticalAssistMultiplier;
   private final DoubleValue autoAim;
   private final RandomizedRangeSettings horizontalSpeed;
   private final RandomizedRangeSettings verticalSpeed;
   private final StringValue horizontalSmoothness;
   private final StringValue verticalSmoothness;
   private final StringValue switchEase;
   private final BooleanValue smoothEarly;
   private final BooleansSetting noRotationFovMode;
   private final StringValue noRotationHorizontalFov;
   private final StringValue noRotationVerticalFov;
   private final StringValue noRotationHorizontal;
   private final StringValue noRotationVertical;
   private final StringValue horizontalBoxSize;
   private final StringValue randomizationStrength;
   private final BooleanValue randomizeInNoRotationFovs;
   private final StringValue horizontalFov;
   private final StringValue verticalFov;
   private final BooleanValue click;
   private final BooleanValue diggingCheck;
   private final StringValue aimTickDelayAfterDigging;
   private final TargetSelectionSettings targetSelectionSettings;
   private final BooleanValue selectTargetThroughWalls;
   private final WeaponFilterSettings weaponFilterSettings;
   private final LookDownDisableSettings lookDownDisableSettings;
   private final TickCounter tickCounter;
   public EntityLivingBase target;
   private final double[] assistDeltaRemainder;
   private final double[] ownDeltaRemainder;
   private final double[] autoDeltaRemainder;
   private final double[] autoDirection;
   private final double[] noiseDeltaRemainder;
   private long lastFrameNanos;
   private String activeMode;
   private double tickHorizontalSpeed;
   private double tickVerticalSpeed;
   private int tickYawNoise;
   private int tickPitchNoise;
   // Remembers the last accepted point to stabilize near-equal fallback samples.
   private Vec3 lastAimPoint;
   // Starts the acquisition ramp whenever a new target is selected.
   private long targetAcquiredNanos;

   public AimAssist() {
       super("AimAssist", "Ziehlhilfe", new Color(66, 135, 245), Categorys.LEGIT);
      this.preAimRange = (new RandomizedRangeSettings(this, "Pre aim range", 5.0, 5.0, 0.0, 10.0, 1)).withoutNotInARow();
      this.mode = new BooleansSetting(this, "Mode", "Stable", new String[]{"Stable", "Experimental"});
      this.stableModeCondition = () -> this.isStableMode();
      this.experimentalModeCondition = () -> {
         return this.mode.getSelectedValue().equals("Experimental");
      };
      StringValue stringValue = new StringValue(this, "Strength", 2.0, 1.0, 5.0, 2);
      SettingVisibilityCondition condition = this.experimentalModeCondition;
      this.strength = stringValue.visibleWhen(condition);
      StringValue stringValue2 = new StringValue(this, "Faster mouse movement", 1.0, 1.0, 5.0, 2);
      SettingVisibilityCondition condition2 = this.experimentalModeCondition;
      this.fasterMouseMovement = stringValue2.visibleWhen(condition2);
      DoubleValue doubleValue = new DoubleValue(this, "Improve your aim input");
      SettingVisibilityCondition stableModeCondition2 = this.stableModeCondition;
      this.improveYourAimInput = doubleValue.visibleWhen(stableModeCondition2);
      this.ownHorizontalRotationMultiplier = new StringValue(this, "Own horizontal rotation multiplier", 1.0, 0.0, 1.0, 2, this.improveYourAimInput);
      this.ownVerticalRotationMultiplier = new StringValue(this, "Own vertical rotation multiplier", 1.0, 0.0, 1.0, 2, this.improveYourAimInput);
      this.horizontalAssistMultiplier = new StringValue(this, "Horizontal assist multiplier", 1.0, 0.0, 1.0, 2, this.improveYourAimInput);
      this.verticalAssistMultiplier = new StringValue(this, "Vertical assist multiplier", 1.0, 0.0, 1.0, 2, this.improveYourAimInput);
      DoubleValue doubleValue2 = new DoubleValue(this, "Auto aim");
      SettingVisibilityCondition stableModeCondition3 = this.stableModeCondition;
      this.autoAim = doubleValue2.visibleWhen(stableModeCondition3);
      this.horizontalSpeed = (new RandomizedRangeSettings(this, " horizontal speed", 4.0, 6.0, 0.0, 15.0, 1, this.autoAim)).withoutNotInARow();
      this.verticalSpeed = (new RandomizedRangeSettings(this, " vertical speed", 4.0, 6.0, 0.0, 15.0, 1, this.autoAim)).withoutNotInARow();
      this.horizontalSmoothness = new StringValue(this, "Horizontal smoothness", 5.0, 1.0, 10.0, 0, this.autoAim);
      this.verticalSmoothness = new StringValue(this, "Vertical smoothness", 5.0, 1.0, 10.0, 0, this.autoAim);
      // Seconds to ramp auto-aim speed from zero to full; zero preserves instant onset.
      this.switchEase = new StringValue(this, "Switch ease", 0.15, 0.0, 1.0, 2, this.autoAim);
      this.smoothEarly = new BooleanValue(this, "Smooth early", true, this.autoAim);
      this.noRotationFovMode = new BooleansSetting(this, "NoRotationFovMode", "2D", new String[]{"2D", "3D"}, this.autoAim);
      StringValue stringValue3 = new StringValue(this, "No rotation horizontal fov", 5.0, 0.0, 15.0, 0, this.autoAim);
      SettingVisibilityCondition condition3 = () -> this.is2DNoRotationMode();
      this.noRotationHorizontalFov = stringValue3.visibleWhen(condition3);
      StringValue stringValue4 = new StringValue(this, "No rotation vertical fov", 5.0, 0.0, 15.0, 0, this.autoAim);
      SettingVisibilityCondition condition4 = () -> {
         return this.noRotationFovMode.getSelectedValue().equals("2D");
      };
      this.noRotationVerticalFov = stringValue4.visibleWhen(condition4);
      StringValue stringValue5 = new StringValue(this, "No rotation horizontal", 1.75, 0.0, 3.0, 2, this.autoAim);
      SettingVisibilityCondition condition5 = () -> {
         return this.noRotationFovMode.getSelectedValue().equals("3D");
      };
      this.noRotationHorizontal = stringValue5.visibleWhen(condition5);
      StringValue stringValue6 = new StringValue(this, "No rotation vertical", 1.0, 0.0, 3.0, 2, this.autoAim);
      SettingVisibilityCondition condition6 = () -> {
         return this.noRotationFovMode.getSelectedValue().equals("3D");
      };
      this.noRotationVertical = stringValue6.visibleWhen(condition6);
      this.horizontalBoxSize = new StringValue(this, "Horizontal box size", 20.0, 0.0, 100.0, 0, this.autoAim);
      this.randomizationStrength = new StringValue(this, "Randomization strength", 0.0, 0.0, 5.0, 0, this.autoAim);
      BooleanValue booleanValue = new BooleanValue(this, "Randomize in no rotation fovs", true, this.autoAim);
      SettingVisibilityCondition condition7 = () -> this.isRandomizationEnabled();
      this.randomizeInNoRotationFovs = (BooleanValue)booleanValue.withVisibility(condition7);
      this.horizontalFov = (StringValue)(new StringValue(this, "Horizontal fov", 90.0, 0.0, 180.0, 0)).markVisualOnly();
      this.verticalFov = (StringValue)(new StringValue(this, "Vertical fov", 90.0, 0.0, 180.0, 0)).markVisualOnly();
      this.click = (BooleanValue)(new BooleanValue(this, "Click", true)).markVisualOnly();
      this.diggingCheck = (BooleanValue)(new BooleanValue(this, "Digging check", true)).markVisualOnly();
      StringValue stringValue7 = new StringValue(this, "Aim tick delay after digging", 0.0, 0.0, 20.0, 0);
      BooleanValue diggingCheck2 = this.diggingCheck;
      this.diggingCheck.getClass();
      BooleanValue booleanValue2 = diggingCheck2;
      SettingVisibilityCondition condition8 = () -> booleanValue2.getValue();
      this.aimTickDelayAfterDigging = (StringValue)stringValue7.visibleWhen(condition8).markVisualOnly();
      this.targetSelectionSettings = (new TargetSelectionSettings(this, TargetFilterPresets.createCombatFilter())).withSorting();
      this.selectTargetThroughWalls = new BooleanValue(this, "SelectTargetThroughWalls", true);
      this.weaponFilterSettings = new WeaponFilterSettings(this);
      this.lookDownDisableSettings = new LookDownDisableSettings(this);
      this.tickCounter = new TickCounter();
      this.target = null;
      this.assistDeltaRemainder = new double[2];
      this.ownDeltaRemainder = new double[2];
      this.autoDeltaRemainder = new double[2];
      this.autoDirection = new double[2];
      this.noiseDeltaRemainder = new double[2];
   }

   @Override
   public void onEnable() {
      this.setTarget(null);
      this.resetMotionState();
   }

   @Override
   public void onDisable() {
      this.setTarget(null);
      this.resetMotionState();
   }

   @Override
   public void updateEventSubscriptions() {
      this.toggleEventSubscription((byte)40);
      this.toggleEventSubscription((byte)19);
      this.toggleEventSubscription((byte)17);
   }

   @Override
   public void onMouseMove(EventMouseMove event) {
      if (ClientManagers.moduleManager.freelook.isToggled()) {
         event.setDeltaX(0);
         event.setDeltaY(0);
         this.resetMotionState();
         return;
      }
      long now = System.nanoTime();
      double seconds = AimAssistMath.frameSeconds(this.lastFrameNanos, now);
      if (!this.canAssist() || !this.weaponFilterSettings.isHeldItemAllowed()) {
         this.resetMotionState();
         return;
      }
      String selectedMode = this.mode.getSelectedValue();
      if (!"Stable".equals(selectedMode) && !"Experimental".equals(selectedMode)) {
         this.resetMotionState();
         return;
      }
      if (!selectedMode.equals(this.activeMode)) {
         this.resetMotionState();
         this.activeMode = selectedMode;
         seconds = 0.0;
      }
      float yaw = this.getYaw(), pitch = this.getPitch();
      if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || !this.isTargetValid(this.target)) {
         this.setTarget(null);
         return;
      }
      float partialTicks = (float)AimAssistMath.finiteClamp(event.getPartialTicks(), 0.0, 1.0);
      Vec3 eye = mc.thePlayer.getPositionEyes(partialTicks);
      AxisAlignedBB box = this.targetBounds(this.target, partialTicks);
      Vec3 point = this.resolveAimPoint(box, eye, yaw, pitch, true);
      if (point == null) {
         this.setTarget(null);
         return;
      }
      // Preserve the lock and motion state across a frame outside the retained FOV.
      if (!this.isWithinAimFov(eye, point, yaw, pitch, true)) return;
      this.lastFrameNanos = now;
      // Preserve the fixed count-to-angle scale while assisting with cinematic camera.
      if (mc.gameSettings.smoothCamera) {
         event.setBypassSmoothCamera(true);
      }
      if ("Stable".equals(selectedMode)) this.applyStableAimAssist(event, point, box, eye, seconds, this.acquireEaseGain(now));
      else this.applyExperimentalAimAssist(event, point, eye);
   }

   /** Smoothstep gain from zero to full speed over the acquisition ease duration. */
   private double acquireEaseGain(long now) {
      double duration = AimAssistMath.finiteClamp(this.switchEase.getValue(), 0.0, 1.0);
      if (duration <= 0.0 || this.targetAcquiredNanos == 0L) return 1.0;
      double t = ((now - this.targetAcquiredNanos) / 1.0E9) / duration;
      if (t <= 0.0) return 0.0;
      if (t >= 1.0) return 1.0;
      return t * t * (3.0 - 2.0 * t);
   }

   /** Experimental remains input-only: it changes physical movement, never invents it. */
   private void applyExperimentalAimAssist(EventMouseMove event, Vec3 point, Vec3 eye) {
      double invert = this.invertSign(event);
      double desiredX = AimAssistMath.wrap(AimAssistMath.yawTo(eye, point, this.getYaw()) - this.getYaw()) / AimAssistMath.DEGREES_PER_COUNT;
      double desiredY = (this.getPitch() - AimAssistMath.pitchTo(eye, point, this.getPitch())) / AimAssistMath.DEGREES_PER_COUNT * invert;
      double resistance = AimAssistMath.finiteClamp(this.strength.getValue(true), 1.0, 5.0);
      double faster = AimAssistMath.finiteClamp(this.fasterMouseMovement.getValue(true), 1.0, 5.0);
      event.setDeltaX(this.experimentalAxis(event.getDeltaX(), desiredX, resistance, faster, 0));
      event.setDeltaY(this.experimentalAxis(event.getDeltaY(), desiredY, resistance, faster, 1));
   }

   private int experimentalAxis(int physical, double desired, double resistance, double faster, int axis) {
      if (physical == 0 || Math.abs(desired) < 1.0E-8) {
         this.assistDeltaRemainder[axis] = 0.0;
         return physical;
      }
      if (Math.signum(physical) != Math.signum(desired)) return this.scaleManual(physical, 1.0 / resistance, this.assistDeltaRemainder, axis);
      // Extra movement must still fit before the target, including rounding.
      long boosted = Math.round(physical * faster);
      if (Math.abs((double)boosted) <= Math.floor(Math.abs(desired))) {
         this.assistDeltaRemainder[axis] = 0.0;
         return (int)Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, boosted));
      }
      if (Math.abs(physical / resistance - desired) < Math.abs(physical - desired)) {
         return this.scaleManual(physical, 1.0 / resistance, this.assistDeltaRemainder, axis);
      }
      this.assistDeltaRemainder[axis] = 0.0;
      return physical;
   }

   private void applyStableAimAssist(EventMouseMove event, Vec3 point, AxisAlignedBB box, Vec3 eye, double seconds, double easeGain) {
      double invert = this.invertSign(event);
      double yaw = this.getYaw(), pitch = this.getPitch();
      double desiredYaw = AimAssistMath.yawTo(eye, point, yaw), desiredPitch = AimAssistMath.pitchTo(eye, point, pitch);
      double desiredX = AimAssistMath.wrap(desiredYaw - yaw) / AimAssistMath.DEGREES_PER_COUNT;
      double desiredY = (pitch - desiredPitch) / AimAssistMath.DEGREES_PER_COUNT * invert;
      int manualX = this.stableManualAxis(event.getDeltaX(), desiredX, this.horizontalAssistMultiplier.getValue(), this.ownHorizontalRotationMultiplier.getValue(), 0);
      int manualY = this.stableManualAxis(event.getDeltaY(), desiredY, this.verticalAssistMultiplier.getValue(), this.ownVerticalRotationMultiplier.getValue(), 1);
      // The physical counts will be applied after this event. Correct the remaining error, not the old camera error.
      yaw += manualX * AimAssistMath.DEGREES_PER_COUNT;
      pitch = AimAssistMath.clamp(pitch - manualY * AimAssistMath.DEGREES_PER_COUNT * invert, -90.0, 90.0);
      double yawError = AimAssistMath.wrap(desiredYaw - yaw), pitchError = desiredPitch - pitch;
      double outsideYaw, outsidePitch;
      if (this.is2DNoRotationMode()) {
         Vec3 nearest = AimAssistMath.closestAimPoint(box, eye, yaw, pitch);
         outsideYaw = Math.max(0.0, Math.abs(AimAssistMath.wrap(AimAssistMath.yawTo(eye, nearest, yaw) - yaw))
            - AimAssistMath.finiteClamp(this.noRotationHorizontalFov.getValue(), 0.0, 15.0));
         outsidePitch = Math.max(0.0, Math.abs(AimAssistMath.pitchTo(eye, nearest, pitch) - pitch)
            - AimAssistMath.finiteClamp(this.noRotationVerticalFov.getValue(), 0.0, 15.0));
      } else {
         double halfWidth = AimAssistMath.finiteClamp(this.noRotationHorizontal.getValue(), 0.0, 3.0) * 0.5;
         double halfHeight = AimAssistMath.finiteClamp(this.noRotationVertical.getValue(), 0.0, 3.0) * 0.5;
         double x = (box.minX + box.maxX) * 0.5, z = (box.minZ + box.maxZ) * 0.5;
         double y = AimAssistMath.clamp(eye.yCoord, box.minY, box.maxY);
         AxisAlignedBB freeBox = new AxisAlignedBB(x - halfWidth, y - halfHeight, z - halfWidth, x + halfWidth, y + halfHeight, z + halfWidth);
         outsideYaw = halfWidth > 0.0 ? Math.abs(AimAssistMath.errorToBox(freeBox, eye, yaw, true)) : Math.abs(yawError);
         outsidePitch = halfHeight > 0.0 ? Math.abs(AimAssistMath.errorToBox(freeBox, eye, pitch, false)) : Math.abs(pitchError);
      }
      boolean horizontalActive = outsideYaw > 1.0E-7, verticalActive = outsidePitch > 1.0E-7;
      double yawStep = this.autoStep(yawError, outsideYaw, this.tickHorizontalSpeed, this.horizontalSmoothness.getValue(), seconds, easeGain);
      double pitchStep = this.autoStep(pitchError, outsidePitch, this.tickVerticalSpeed, this.verticalSmoothness.getValue(), seconds, easeGain);
      int autoX = this.quantizeAssist(yawStep / AimAssistMath.DEGREES_PER_COUNT, yawError / AimAssistMath.DEGREES_PER_COUNT, 0);
      int autoY = this.quantizeAssist(-pitchStep / AimAssistMath.DEGREES_PER_COUNT * invert, -pitchError / AimAssistMath.DEGREES_PER_COUNT * invert, 1);
      boolean noiseInBand = this.randomizeInNoRotationFovs.getValue();
      int noiseX = this.quantizeNoise(horizontalActive || noiseInBand ? this.tickYawNoise * 20.0 * seconds * easeGain : 0.0, 0);
      int noiseY = this.quantizeNoise(verticalActive || noiseInBand ? this.tickPitchNoise * 20.0 * seconds * easeGain : 0.0, 1);
      event.setDeltaX(addCounts(manualX, autoX, noiseX));
      event.setDeltaY(addCounts(manualY, autoY, noiseY));
   }

   private double autoStep(double error, double outside, double speed, double smoothness, double seconds, double gain) {
      if (outside <= 1.0E-7 || gain <= 0.0) return 0.0;
      double distance = this.smoothEarly.getValue() ? Math.min(Math.abs(error), outside) : Math.abs(error);
      return AimAssistMath.smoothStep(Math.copySign(distance, error), speed * 20.0 * gain,
         AimAssistMath.finiteClamp(smoothness, 1.0, 10.0), seconds);
   }

   private int stableManualAxis(int physical, double desired, double assistMultiplier, double ownMultiplier, int axis) {
      int adjusted = this.scaleManual(physical, desired != 0.0 && Math.signum(physical) != Math.signum(desired)
         ? AimAssistMath.finiteClamp(assistMultiplier, 0.0, 1.0) : 1.0, this.assistDeltaRemainder, axis);
      return this.scaleManual(adjusted, AimAssistMath.finiteClamp(ownMultiplier, 0.0, 1.0), this.ownDeltaRemainder, axis);
   }

   private int scaleManual(int count, double multiplier, double[] remainder, int axis) {
      if (multiplier == 1.0) { remainder[axis] = 0.0; return count; }
      if (count == 0) return 0;
      double exact = count * multiplier + remainder[axis];
      int result = (int)Math.round(exact);
      remainder[axis] = exact - result;
      return result;
   }

   private int quantizeAssist(double step, double remaining, int axis) {
      if (!Double.isFinite(step) || !Double.isFinite(remaining) || step == 0.0 || step * remaining <= 0.0) {
         this.autoDeltaRemainder[axis] = 0.0;
         this.autoDirection[axis] = 0.0;
         return 0;
      }
      double direction = Math.signum(step);
      // A negative remainder after a positive rounded step is valid rounding debt, not a direction change.
      if (this.autoDirection[axis] != direction) this.autoDeltaRemainder[axis] = 0.0;
      this.autoDirection[axis] = direction;
      double exact = step + this.autoDeltaRemainder[axis];
      int limit = (int)Math.min(Integer.MAX_VALUE, Math.floor(Math.abs(remaining) + 1.0E-8));
      int result = (int)Math.copySign(Math.min(limit, Math.abs(Math.round(exact))), step);
      this.autoDeltaRemainder[axis] = limit == 0 ? 0.0 : AimAssistMath.clamp(exact - result, -0.5, 0.5);
      return result;
   }

   private int quantizeNoise(double step, int axis) {
      if (step == 0.0) { this.noiseDeltaRemainder[axis] = 0.0; return 0; }
      double exact = step + this.noiseDeltaRemainder[axis];
      int result = (int)Math.round(exact);
      this.noiseDeltaRemainder[axis] = exact - result;
      return result;
   }

   private static int addCounts(int physical, int correction, int noise) {
      long result = (long)physical + correction + noise;
      return (int)Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, result));
   }

   private double invertSign(EventMouseMove event) {
      return mc.gameSettings.invertMouse && !event.isIgnoreInvertMouse() ? -1.0 : 1.0;
   }

   @Override
   public void onTick3() {
      // Corrections are integrated at the render event; no tick-duration division or pending tick budget.
   }

   @Override
   public void onTick5() {
      this.tickCounter.increment();
      this.targetSelectionSettings.setCurrentTarget(this.target);
      if (mc.thePlayer == null || mc.theWorld == null || !mc.isNotInGui() || mc.thePlayer.isDead
         || this.click.getValue() && !mc.gameSettings.keyBindAttack.isKeyDown()
         || !this.weaponFilterSettings.isHeldItemAllowed() || this.lookDownDisableSettings.shouldDisable()) {
         this.setTarget(null);
         return;
      }
      this.setTarget(this.isTargetTrackable(this.target) ? this.target : this.findTarget());
      if (this.target == null) {
         this.preAimRange.nextValue();
         return;
      }
      this.tickHorizontalSpeed = AimAssistMath.finiteClamp(this.horizontalSpeed.nextValue(), 0.0, 180.0);
      this.tickVerticalSpeed = AimAssistMath.finiteClamp(this.verticalSpeed.nextValue(), 0.0, 180.0);
      double noise = AimAssistMath.finiteClamp(this.randomizationStrength.getValue(), 0.0, 5.0);
      this.tickYawNoise = noise > 0.0 ? DefaultRandomGenerator.instance.nextInt(-noise, noise) : 0;
      this.tickPitchNoise = noise > 0.0 ? DefaultRandomGenerator.instance.nextInt(-noise, noise) : 0;
   }

   @Override
   public void onLoadWorld(EventLoadWorld event) {
      this.setTarget(null);
      this.resetMotionState();
   }

   private void setTarget(EntityLivingBase next) {
      if (this.target != next) {
         this.resetMotionState();
         if (next != null) this.targetAcquiredNanos = System.nanoTime();
      }
      this.target = next;
      this.targetSelectionSettings.setCurrentTarget(next);
      if (next == null) {
         this.tickHorizontalSpeed = this.tickVerticalSpeed = 0.0;
         this.tickYawNoise = this.tickPitchNoise = 0;
         this.targetAcquiredNanos = 0L;
      }
   }

   private void resetMotionState() {
      this.lastFrameNanos = 0L;
      this.activeMode = null;
      this.lastAimPoint = null;
      clear(this.assistDeltaRemainder);
      clear(this.ownDeltaRemainder);
      clear(this.autoDeltaRemainder);
      clear(this.autoDirection);
      clear(this.noiseDeltaRemainder);
   }

   private static void clear(double[] values) {
      if (values != null) for (int i = 0; i < values.length; i++) values[i] = 0.0;
   }

   private boolean canAssist() {
      if (mc.thePlayer != null && mc.theWorld != null && !mc.thePlayer.isDead && mc.thePlayer.ticksExisted > 20 && this.target != null && mc.isNotInGui() && !this.lookDownDisableSettings.shouldDisable() && (!this.click.getValue() || mc.gameSettings.keyBindAttack.isKeyDown())) {
         AutoRod autoRod = ClientManagers.moduleManager.autoRod;
         if (!ClientManagers.rotationController.isOwnedBy(autoRod) && this.passesDiggingCheck()) return true;
      }
      return false;
   }

   private boolean passesDiggingCheck() {
      boolean digging = this.diggingCheck.getValue() && mc.gameSettings.keyBindAttack.isKeyDown() && mc.objectMouseOver != null
         && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK;
      if (digging) this.tickCounter.reset();
      return this.tickCounter.hasReached(this.aimTickDelayAfterDigging.getValue()) && !digging;
   }

   private float getYaw() {
      return Augustus.getInstance().getYawPitchHelper().realYaw;
   }

   private float getPitch() {
      return Augustus.getInstance().getYawPitchHelper().realPitch;
   }

   private boolean isTargetTrackable(EntityLivingBase candidate) {
      if (!this.isTargetValid(candidate)) return false;
      float yaw = this.getYaw(), pitch = this.getPitch();
      if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return false;
      AxisAlignedBB box = this.targetBounds(candidate, 1.0F);
      if (box == null) return false;
      Vec3 eye = mc.thePlayer.getPositionEyes(1.0F);
      Vec3 point = this.resolveAimPoint(box, eye, yaw, pitch, false);
      return point != null && this.isWithinAimFov(eye, point, yaw, pitch, true);
   }

   private boolean isTargetValid(EntityLivingBase candidate) {
      return candidate != null && candidate.isEntityAlive() && candidate.deathTime == 0
         && candidate.entityWorld == mc.theWorld && this.isLoadedTarget(candidate)
         && this.targetSelectionSettings.getTargetFilter().matches(candidate) && EntityTypeUtil.isFocusedTarget(candidate)
         && mc.thePlayer.getDistanceToEntityBox(candidate) <= this.aimRange();
   }

   private boolean isLoadedTarget(EntityLivingBase candidate) {
      // Entity.equals compares IDs; a replacement can reuse an ID before the next acquisition tick.
      for (Object entity : mc.theWorld.loadedEntityList) if (entity == candidate) return true;
      return false;
   }

   private double aimRange() {
      return AimAssistMath.finiteClamp(this.preAimRange.getLastValue(), 0.0, 10.0);
   }

   private EntityLivingBase findTarget() {
      float yaw = this.getYaw(), pitch = this.getPitch();
      if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return null;
      EntityTargetFilter filter = this.targetSelectionSettings.getTargetFilter();
      EntityTargetSelector selector = EntityTargetSelector.of(mc.theWorld.loadedEntityList).withTargetFilter(filter)
         .maxDistance(this.aimRange()).filterFocus().filter(obj -> {
            if (!(obj instanceof EntityLivingBase)) return false;
            EntityLivingBase candidate = (EntityLivingBase)obj;
            if (!candidate.isEntityAlive() || candidate.deathTime != 0 || candidate.entityWorld != mc.theWorld) return false;
            AxisAlignedBB bounds = this.targetBounds(candidate, 1.0F);
            if (!AimAssistMath.finiteBox(bounds)) return false;
            Vec3 eye = mc.thePlayer.getPositionEyes(1.0F);
            boolean retaining = candidate == this.target;
            // Reject boxes outside either angular band before tracing visibility rays.
            double hFov = AimAssistMath.finiteClamp(this.horizontalFov.getValue(), 0.0, 180.0);
            double vFov = AimAssistMath.finiteClamp(this.verticalFov.getValue(), 0.0, 180.0);
            if (retaining) { hFov += Math.min(3.0, hFov * 0.1); vFov += Math.min(3.0, vFov * 0.1); }
            if (horizontalFovError(bounds, eye, yaw) > hFov + 1.0E-6
               || Math.abs(AimAssistMath.errorToBox(bounds, eye, pitch, false)) > vFov + 1.0E-6) return false;
            Vec3 point = this.resolveAimPoint(bounds, eye, yaw, pitch, false);
            return point != null && this.isWithinAimFov(eye, point, yaw, pitch, retaining);
         });
      double combatRange = ClientManagers.moduleManager.range.isCombatRangeActive() ? ClientManagers.moduleManager.range.getCurrentRange() : 3.0;
      ToDoubleFunction comparator = this.targetSelectionSettings.createTargetComparatorKey(new Rotation(yaw, pitch), combatRange);
      Optional best = selector.sortBy(comparator).findBest();
      return best.isPresent() && best.get() instanceof EntityLivingBase ? (EntityLivingBase)best.get() : null;
   }

   private boolean isWithinAimFov(Vec3 eye, Vec3 point, double yaw, double pitch, boolean retaining) {
      double horizontal = AimAssistMath.finiteClamp(this.horizontalFov.getValue(), 0.0, 180.0);
      double vertical = AimAssistMath.finiteClamp(this.verticalFov.getValue(), 0.0, 180.0);
      // Existing settings are per-axis half-angles. Only a small, proportional edge margin is retained.
      if (retaining) { horizontal += Math.min(3.0, horizontal * 0.1); vertical += Math.min(3.0, vertical * 0.1); }
      return Math.abs(AimAssistMath.wrap(AimAssistMath.yawTo(eye, point, yaw) - yaw)) <= horizontal + 1.0E-6
         && Math.abs(AimAssistMath.pitchTo(eye, point, pitch) - pitch) <= vertical + 1.0E-6;
   }

   private AxisAlignedBB targetBounds(EntityLivingBase candidate, float partialTicks) {
      AxisAlignedBB box = candidate.getEntityBoundingBox();
      if (!AimAssistMath.finiteBox(box)) return null;
      double x = (candidate.lastTickPosX - candidate.posX) * (1.0 - partialTicks);
      double y = (candidate.lastTickPosY - candidate.posY) * (1.0 - partialTicks);
      double z = (candidate.lastTickPosZ - candidate.posZ) * (1.0 - partialTicks);
      double border = Math.max(0.0, candidate.getCollisionBorderSize());
      return box.offset(x, y, z).expand(border, border, border);
   }

   private static double horizontalFovError(AxisAlignedBB box, Vec3 eye, double yaw) {
      double error = Math.abs(AimAssistMath.errorToBox(box, eye, yaw, true));
      if (error == 0.0) return 0.0;
      // The opposite edge may be closer across the yaw wrap than the clamped edge.
      for (int corner = 0; corner < 4; corner++) {
         double x = (corner < 2 ? box.minX : box.maxX) - eye.xCoord;
         double z = (corner % 2 == 0 ? box.minZ : box.maxZ) - eye.zCoord;
         double cornerYaw = Math.toDegrees(Math.atan2(z, x)) - 90.0;
         error = Math.min(error, Math.abs(AimAssistMath.wrap(cornerYaw - yaw)));
      }
      return error;
   }

   private Vec3 resolveAimPoint(AxisAlignedBB box, Vec3 eye, double yaw, double pitch, boolean continuity) {
      if (!AimAssistMath.finiteBox(box) || !Double.isFinite(eye.xCoord) || !Double.isFinite(eye.yCoord) || !Double.isFinite(eye.zCoord)) {
         if (continuity) this.lastAimPoint = null;
         return null;
      }
      Vec3 point = AimAssistMath.rayIntersection(box, eye, yaw, pitch);
      double fraction = AimAssistMath.finiteClamp(this.horizontalBoxSize.getValue(), 0.0, 100.0) / 100.0;
      double insetX = (box.maxX - box.minX) * (1.0 - fraction) * 0.5;
      double insetZ = (box.maxZ - box.minZ) * (1.0 - fraction) * 0.5;
      AxisAlignedBB preferred = box.expand(-insetX, 0.0, -insetZ);
      if (point == null) point = AimAssistMath.closestAimPoint(preferred, eye, yaw, pitch);
      boolean walls = this.selectTargetThroughWalls.getValue();
      double rangeSquared = this.aimRange() * this.aimRange();
      if (this.isPointAllowed(eye, point, rangeSquared, walls)) {
         if (continuity) this.lastAimPoint = point;
         return point;
      }
      if (walls) {
         if (continuity) this.lastAimPoint = null;
         return null;
      }
      Vec3 best = null;
      double bestScore = Double.POSITIVE_INFINITY;
      // Fifteen deterministic body samples after the preferred ray point; no unchecked fallback.
      double centerX = (preferred.minX + preferred.maxX) * 0.5, centerZ = (preferred.minZ + preferred.maxZ) * 0.5;
      double inset = 1.0E-5;
      for (int height = 0; height < 3; height++) {
         double y = height == 0 ? AimAssistMath.clamp(eye.yCoord, preferred.minY, preferred.maxY)
            : preferred.minY + (preferred.maxY - preferred.minY) * (height == 1 ? 0.15 : 0.85);
         for (int face = 0; face < 5; face++) {
            double x = face == 1 ? Math.min(preferred.maxX, preferred.minX + inset) : face == 2 ? Math.max(preferred.minX, preferred.maxX - inset) : centerX;
            double z = face == 3 ? Math.min(preferred.maxZ, preferred.minZ + inset) : face == 4 ? Math.max(preferred.minZ, preferred.maxZ - inset) : centerZ;
            Vec3 sample = new Vec3(x, y, z);
            if (!this.isPointAllowed(eye, sample, rangeSquared, false)) continue;
            double yawError = AimAssistMath.wrap(AimAssistMath.yawTo(eye, sample, yaw) - yaw);
            double pitchError = AimAssistMath.pitchTo(eye, sample, pitch) - pitch;
            double score = yawError * yawError + pitchError * pitchError;
            // Apply the small switch penalty only to the locked target, never candidate scans.
            if (continuity && this.lastAimPoint != null && sample.squareDistanceTo(this.lastAimPoint) > 1.0E-4) {
               score += 0.25;
            }
            if (score < bestScore) { best = sample; bestScore = score; }
         }
      }
      if (continuity) this.lastAimPoint = best;
      return best;
   }

   private boolean isPointAllowed(Vec3 eye, Vec3 point, double rangeSquared, boolean throughWalls) {
      double x = point.xCoord - eye.xCoord, y = point.yCoord - eye.yCoord, z = point.zCoord - eye.zCoord;
      double distanceSquared = x * x + y * y + z * z;
      return Double.isFinite(distanceSquared) && distanceSquared <= rangeSquared + 1.0E-8
         && (throughWalls || distanceSquared < 1.0E-12 || mc.theWorld.rayTraceBlocks(eye.xCoord, eye.yCoord, eye.zCoord, point.xCoord, point.yCoord, point.zCoord) == null);
   }

   private boolean isRandomizationEnabled() {
      return this.randomizationStrength.getValue() > 0.0;
   }

   private boolean is2DNoRotationMode() {
      return this.noRotationFovMode.getSelectedValue().equals("2D");
   }

   private boolean isStableMode() {
      return this.mode.getSelectedValue().equals("Stable");
   }

}
