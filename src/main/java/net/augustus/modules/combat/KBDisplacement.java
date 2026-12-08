package net.augustus.modules.combat;

import java.awt.Color;
import java.util.function.BiFunction;
import net.augustus.modules.Categorys;
import net.augustus.modules.Module;
import net.augustus.events.listeners.ClickListener;
import net.augustus.utils.input.KeyboardInputUtil;
import net.augustus.events.listeners.RenderListener;
import net.augustus.settings.RandomizedRangeSettings;
import net.augustus.events.EventKey;
import net.augustus.utils.rotation.RotationUtil;
import net.augustus.ClientManagers;
import net.augustus.events.EventClick;
import net.augustus.settings.KeybindSetting;
import net.augustus.settings.ColorSetting;
import net.augustus.settings.ModeSetting;
import net.augustus.settings.DynamicSettingList;
import net.augustus.events.listeners.KeyListener;
import net.augustus.modules.combat.helper.KnockbackTrajectoryUtil;
import net.augustus.modules.modes.kbdisplacement.ConstantKBDisplacementMode;
import net.augustus.modules.modes.kbdisplacement.DynamicKBDisplacementMode;
import net.augustus.modules.modes.kbdisplacement.KBDisplacementMode;
import net.augustus.utils.rotation.RotationController;
import net.augustus.utils.combat.CombatTargetUtil;
import net.augustus.utils.rotation.RayTraceUtil;
import net.augustus.render.RenderUtil;
import net.augustus.events.EventAttackEntity;
import net.augustus.utils.player.PlayerUtil;
import net.augustus.modules.combat.helper.DisplacementTargetBinding;
import net.augustus.events.listeners.TickListener;
import net.augustus.events.listeners.AttackEntityListener;
import net.augustus.settings.SettingVisibilityCondition;
import net.augustus.utils.rotation.Rotation;
import net.augustus.settings.BooleanValue;
import net.augustus.settings.DoubleValue;
import net.augustus.settings.StringValue;
import net.augustus.utils.TimeHelper;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class KBDisplacement extends Module implements ClickListener, AttackEntityListener, RenderListener, TickListener, KeyListener {
   public final ModeSetting mode;
   private final DynamicSettingList directionForceKeys;
   private final RandomizedRangeSettings pitchOffset;
   private final BooleanValue forceAttack;
   private final BooleanValue onlyAtKillAuraTarget;
   private final StringValue maxHurtTime;
   private final BooleanValue holdUntilAttack;
   private final StringValue maxHoldTicks;
   private final StringValue retargetDelay;
   private final StringValue maxYawDelta;
   public final DoubleValue hud;
   public final BooleanValue showCompass;
   public final StringValue posX;
   public final StringValue posY;
   public final ColorSetting hudSelectedColor;
   public final BooleanValue debug;
   public DisplacementTargetBinding displacementTargetBinding;

   private boolean displacing;
   private boolean pendingForceAttack;
   private boolean forceAttackInjected;
   private boolean attackRegistered;
   private int holdTicks;
   private EntityLivingBase displacementTarget;
   private Rotation savedRotation;
   private Rotation displacedRotation;
   private final TimeHelper timeHelper;
   private final TimeHelper releaseTimer;
   private final int hudBoxBackgroundColor;
   private final int hudBoxBorderColor;

   public KBDisplacement() {
      super("KBDisplacement", "KnockbackVerschiebung", new Color(255, 140, 0), Categorys.COMBAT);
      BiFunction[] biFunctions = new BiFunction[]{ConstantKBDisplacementMode.factory(), DynamicKBDisplacementMode.factory()};
      this.mode = new ModeSetting(this, "Mode", "Constant", biFunctions);
      this.directionForceKeys = new DynamicSettingList(this, "DirectionForceKeys", n -> {
         KBDisplacementHotkeyGroup group = new KBDisplacementHotkeyGroup(this, "Hotkey_" + n, true);
         KeybindSetting keybindSetting = new KeybindSetting(this, "Key_" + n, group);
         group.setKeybind(keybindSetting);
         RandomizedRangeSettings randomizedRangeSettings = new RandomizedRangeSettings(this, "Degree_" + n, 80.0, 100.0, -180.0, 180.0, 2, group);
         group.setDegreeRange(randomizedRangeSettings);
         return group;
      }, 0, 6);
      this.pitchOffset = new RandomizedRangeSettings(this, "PitchOffset", -5.0, 5.0, -90.0, 90.0, 2);
      this.forceAttack = new BooleanValue(this, "ForceAttack", true);
      this.onlyAtKillAuraTarget = new BooleanValue(this, "OnlyAtKillAuraTarget", false);
      this.maxHurtTime = new StringValue(this, "MaxHurtTime", 0.0, 0.0, 4.0, 0);
      this.holdUntilAttack = new BooleanValue(this, "HoldUntilAttack", true);
      StringValue maxHoldTicksSetting = new StringValue(this, "MaxHoldTicks", 4.0, 1.0, 10.0, 0);
      BooleanValue holdUntilAttackRef = this.holdUntilAttack;
      SettingVisibilityCondition holdCondition = () -> holdUntilAttackRef.getValue();
      this.maxHoldTicks = maxHoldTicksSetting.visibleWhen(holdCondition);
      this.retargetDelay = new StringValue(this, "RetargetDelay", 250.0, 0.0, 1000.0, 0);
      this.maxYawDelta = new StringValue(this, "MaxYawDelta", 180.0, 0.0, 180.0, 0);
      this.hud = new DoubleValue(this, "HUD", true);
      this.showCompass = new BooleanValue(this, "ShowCompass", true, this.hud);
      StringValue stringValue = new StringValue(this, "PosX", 50.0, 0.0, 100.0, 2, this.hud);
      BooleanValue showCompass2 = this.showCompass;
      BooleanValue booleanValue = showCompass2;
      SettingVisibilityCondition condition = () -> booleanValue.getValue();
      this.posX = stringValue.visibleWhen(condition);
      StringValue stringValue2 = new StringValue(this, "PosY", 50.0, 0.0, 100.0, 2, this.hud);
      showCompass2 = this.showCompass;
      BooleanValue booleanValue2 = showCompass2;
      SettingVisibilityCondition condition2 = () -> booleanValue2.getValue();
      this.posY = stringValue2.visibleWhen(condition2);
      Color color2 = new Color(125, 211, 252, 220);
      DoubleValue hud2 = this.hud;
      Color color3 = color2;
      String str = "HudSelectedColor";
      ColorSetting colorSetting = new ColorSetting(this, str, color3, hud2);
      showCompass2 = this.showCompass;
      BooleanValue booleanValue3 = showCompass2;
      SettingVisibilityCondition condition3 = () -> booleanValue3.getValue();
      this.hudSelectedColor = (ColorSetting)colorSetting.withVisibility(condition3);
      this.debug = new BooleanValue(this, "Debug", false);
      this.displacementTargetBinding = null;
      this.displacing = false;
      this.pendingForceAttack = false;
      this.forceAttackInjected = false;
      this.attackRegistered = false;
      this.holdTicks = 0;
      this.displacementTarget = null;
      this.savedRotation = null;
      this.displacedRotation = null;
      this.timeHelper = new TimeHelper();
      this.releaseTimer = new TimeHelper();
      this.hudBoxBackgroundColor = new Color(20, 23, 28, 235).getRGB();
      this.hudBoxBorderColor = new Color(48, 48, 48, 255).getRGB();
   }

   @Override
   public void onEnable() {
      this.resetDisplacementState();
   }

   @Override
   public void onDisable() {
      this.resetDisplacementState();
      this.displacementTargetBinding = null;
   }

   @Override
   public void updateEventSubscriptions() {
      int tickPriority = 100000;
      byte tickEvent = 40;
      this.toggleEventSubscription(tickEvent, tickPriority);
      int clickPriority = 100010;
      byte clickEvent = 7;
      this.toggleEventSubscription(clickEvent, clickPriority);
      byte attackEntityEvent = 1;
      this.toggleEventSubscription(attackEntityEvent);
      byte keyEvent = 14;
      this.toggleEventSubscription(keyEvent);
      byte renderEvent = 32;
      this.toggleEventSubscription(renderEvent);
   }

   private void resetDisplacementState() {
      this.displacing = false;
      this.pendingForceAttack = false;
      this.forceAttackInjected = false;
      this.attackRegistered = false;
      this.holdTicks = 0;
      this.displacementTarget = null;
      this.savedRotation = null;
      this.displacedRotation = null;
   }

   @Override
   public void onTick() {
      if (mc.thePlayer == null || mc.theWorld == null) {
         this.resetDisplacementState();
      } else if (this.displacing) {
         this.updateActiveDisplacement();
      } else {
         this.tryStartDisplacement();
      }
   }

   private void tryStartDisplacement() {
      if (!this.releaseTimer.reached2((long)this.retargetDelay.getValue())) {
         return;
      }

      if (!mc.thePlayer.isSprinting()) {
         return;
      }

      EntityLivingBase entity = this.findTargetEntity();
      if (entity == null || !entity.isEntityAlive()) {
         return;
      }

      if ((double)entity.hurtTime > this.maxHurtTime.getValue()) {
         return;
      }

      Vec3 predictedPosition = entity.getPredictedPosition();
      if (predictedPosition == null) {
         return;
      }

      RotationController rotationController = ClientManagers.rotationController;
      Rotation currentRotation = rotationController.getCurrentRotation();
      if (currentRotation == null) {
         return;
      }

      Float displacementYaw = this.computeDisplacementYaw(entity, predictedPosition, currentRotation);
      if (displacementYaw == null) {
         return;
      }

      float targetYaw = MathHelper.wrapAngleTo180_float(displacementYaw.floatValue());
      float yawDelta = Math.abs(MathHelper.wrapAngleTo180_float(targetYaw - currentRotation.yaw));
      if ((double)yawDelta > this.maxYawDelta.getValue()) {
         return;
      }

      EntityPlayerSP thePlayer = mc.thePlayer;
      double[] predictedSelf = PlayerUtil.predictPlayerPosition(0, thePlayer, targetYaw);
      if (predictedSelf == null || predictedSelf.length < 3) {
         return;
      }

      Vec3 predictedFeet = new Vec3(predictedSelf[0], predictedSelf[1], predictedSelf[2]);
      Vec3 predictedEyes = predictedFeet.addVector(0.0, (double)thePlayer.getEyeHeight(), 0.0);
      Vec3 nearestPointOnEntityAt = RotationUtil.getNearestPointOnEntityAt(predictedEyes, entity, predictedPosition);
      if (nearestPointOnEntityAt == null) {
         return;
      }

      if (nearestPointOnEntityAt.distanceTo(predictedEyes) > this.getEffectiveAttackRange()) {
         return;
      }

      float targetPitch = (float)((double)currentRotation.pitch + this.pitchOffset.nextValue());
      Rotation rotation = RotationUtil.applyGcdFix(targetYaw, targetPitch, rotationController.getPreviousRotation());
      byte priority = -100;
      rotationController.requestRotation(rotation, priority, this);

      this.savedRotation = currentRotation;
      this.displacedRotation = rotation;
      this.displacementTarget = entity;
      this.displacing = true;
      this.attackRegistered = false;
      this.forceAttackInjected = false;
      this.holdTicks = 0;
      this.displacementTargetBinding = null;
      if (this.debug.getValue()) {
         StringBuilder sb = new StringBuilder().append("Displaced knockback by: ");
         float debugYaw = targetYaw;
         String str = sb.append(KnockbackTrajectoryUtil.calculateKnockbackAngleDelta(predictedPosition, debugYaw)).toString();
         this.sendChatMessage2(str);
      }
   }

   private void updateActiveDisplacement() {
      this.holdTicks++;
      if (this.shouldReleaseDisplacement()) {
         this.releaseDisplacement();
      } else if (this.displacedRotation != null) {
         byte priority = -100;
         Rotation heldRotation = this.displacedRotation;
         ClientManagers.rotationController.requestRotation(heldRotation, priority, this);
      }
   }

   private boolean shouldReleaseDisplacement() {
      if (this.displacementTarget != null && (this.displacementTarget.isDead || !this.displacementTarget.isEntityAlive())) {
         return true;
      } else if (!this.holdUntilAttack.getValue()) {
         return this.holdTicks >= 1;
      } else {
         return this.attackRegistered || this.holdTicks >= (int)this.maxHoldTicks.getValue();
      }
   }

   private void releaseDisplacement() {
      int heldTicks = this.holdTicks;
      boolean landed = this.attackRegistered;
      Rotation restoreRotation = this.savedRotation;
      if (restoreRotation != null) {
         Rotation gcdReference = this.displacedRotation != null ? this.displacedRotation : ClientManagers.rotationController.getPreviousRotation();
         Rotation rotation = RotationUtil.applyGcdFix(restoreRotation.yaw, restoreRotation.pitch, gcdReference);
         byte priority = -100;
         ClientManagers.rotationController.requestRotation(rotation, priority, this);
      }

      this.displacing = false;
      // A queued forced click belongs only to the displacement that scheduled it.
      this.pendingForceAttack = false;
      this.attackRegistered = false;
      this.holdTicks = 0;
      this.displacementTarget = null;
      this.savedRotation = null;
      this.displacedRotation = null;
      this.releaseTimer.reset();
      if (this.debug.getValue()) {
         String str = "Displacement released after " + heldTicks + " tick(s), attack registered: " + landed;
         this.sendChatMessage2(str);
      }
   }

   private Float computeDisplacementYaw(EntityLivingBase entity, Vec3 predictedPosition, Rotation currentRotation) {
      if (this.displacementTargetBinding != null) {
         return Float.valueOf(MathHelper.wrapAngleTo180_float(currentRotation.yaw + this.displacementTargetBinding.degreeOffset));
      } else {
         Object abstractSubMode = this.mode.getAbstractSubMode();
         return abstractSubMode instanceof KBDisplacementMode
            ? ((KBDisplacementMode)abstractSubMode).computeDisplacementYaw(entity, predictedPosition)
            : null;
      }
   }

   @Override
   public void onClick(EventClick event) {
      if (mc.thePlayer == null || mc.theWorld == null) {
         this.pendingForceAttack = false;
      } else {
         int n = mc.gameSettings.keyBindAttack.getPressTime() + event.getLeftClicks();
         if (n > 0) {
            this.timeHelper.reset();
         }

         if (this.pendingForceAttack) {
            if (this.forceAttack.getValue() && !this.forceAttackInjected && n == 0 && mc.currentScreen == null && mc.objectMouseOver != null) {
               Entity entityHit = mc.objectMouseOver.entityHit;
               if (entityHit instanceof EntityLivingBase && entityHit.isEntityAlive()) {
                  EntityLivingBase hitTarget = (EntityLivingBase)entityHit;
                  if (this.displacementTarget == null || hitTarget == this.displacementTarget) {
                     byte b = 1;
                     event.addLeftClicks(b);
                     this.forceAttackInjected = true;
                  }
               }
            }

            this.pendingForceAttack = false;
         }

         if (this.displacing) {
            this.pendingForceAttack = true;
         }
      }
   }

   @Override
   public void onAttackEntity(EventAttackEntity event) {
      if (this.displacing) {
         Entity target = event.getTarget();
         if (target != null && (this.displacementTarget == null || target == this.displacementTarget)) {
            this.attackRegistered = true;
         }
      }
   }

   @Override
   public void onKey2(EventKey event) {
      if (mc.theWorld != null && mc.thePlayer != null && event.getKeyCode() != 0) {
         for (KBDisplacementHotkeyGroup group : (Iterable<KBDisplacementHotkeyGroup>)(this.directionForceKeys.getEntries())) {
            if (group.keybind != null && event.getKeyCode() == group.keybind.getKeyCode()) {
               if (this.displacementTargetBinding != null && this.displacementTargetBinding.kbDisplacementHotkeyGroup == group) {
                  this.displacementTargetBinding = null;
               } else {
                  RandomizedRangeSettings degreeRange = KBDisplacementHotkeyGroup.getDegreeRange(group);
                  if (degreeRange != null) {
                     this.displacementTargetBinding = new DisplacementTargetBinding(group, (float)degreeRange.nextValue());
                  }
               }
               break;
            }
         }
      }
   }

   @Override
   public void onRender(float f, ScaledResolution sr) {
      if (this.showCompass.getValue() && mc.fontRendererObj != null && sr != null) {
         int n = (int)(32.0 + (double)(sr.getScaledWidth() - 64) * this.posX.getValue() / 100.0);
         int n2 = (int)(32.0 + (double)(sr.getScaledHeight() - 64) * this.posY.getValue() / 100.0);
         GlStateManager.pushMatrix();
         GlStateManager.translate((float)n, (float)n2, 0.0F);
         GlStateManager.scale(1.0 / (double)sr.getScaleFactor(), 1.0 / (double)sr.getScaleFactor(), 1.0);
         boolean flag = false;

         for (KBDisplacementHotkeyGroup group : (Iterable<KBDisplacementHotkeyGroup>)(this.directionForceKeys.getEntries())) {
            KeybindSetting keybind = group.keybind;
            RandomizedRangeSettings degreeRange = KBDisplacementHotkeyGroup.getDegreeRange(group);
            if (keybind != null && degreeRange != null) {
               int keyCode = keybind.getKeyCode();
               if (keyCode > 0) {
                  if (!flag) {
                     GlStateManager.enableBlend();
                     GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
                     GlStateManager.disableTexture2D();
                     GlStateManager.disableAlpha();
                     RenderUtil.drawRoundedRectOutline(-64.0F, -64.0F, 64.0F, 64.0F, 64.0F, 1, 2, -2894893);
                     GlStateManager.enableAlpha();
                     GlStateManager.enableTexture2D();
                     flag = true;
                  }

                  boolean selected = this.displacementTargetBinding != null && this.displacementTargetBinding.kbDisplacementHotkeyGroup == group;
                  float displayDegree = selected ? this.displacementTargetBinding.degreeOffset : (float)degreeRange.getLastValue();
                  double d = Math.toRadians((double)displayDegree);
                  int n3 = (int)Math.round(64.0 * Math.sin(d));
                  int n4 = (int)Math.round(-64.0 * Math.cos(d));
                  RenderUtil.drawRoundedRect(
                     (float)(n3 - 18), (float)(n4 - 18), (float)(n3 + 18), (float)(n4 + 18), 6.0F, 1, this.hudBoxBackgroundColor
                  );
                  int n6 = selected ? this.hudSelectedColor.getColorInt(0) : this.hudBoxBorderColor;
                  RenderUtil.drawRoundedRectOutline((float)(n3 - 20), (float)(n4 - 20), (float)(n3 + 20), (float)(n4 + 20), 6.0F, 1, 4, n6);
                  String str = KeyboardInputUtil.getKeyDisplayName(keyCode).toUpperCase();
                  if (str.length() > 5) {
                     str = str.substring(0, 5);
                  }

                  int stringWidth = mc.fontRendererObj.getStringWidth(str);
                  float f2 = stringWidth <= 16 ? 2.0F : 1.0F;
                  GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                  GlStateManager.pushMatrix();
                  GlStateManager.translate((float)n3, (float)n4, 0.0F);
                  GlStateManager.scale(f2, f2, 1.0F);
                  mc.fontRendererObj
                     .drawString(
                        str,
                        f2 == 1.0F ? (float)((int)((float)(-stringWidth) / 2.0F + 0.5F)) : (float)(-stringWidth) / 2.0F + 0.5F,
                        f2 == 1.0F ? -3.0F : -3.5F,
                        -788741,
                        false
                     );
                  GlStateManager.popMatrix();
               }
            }
         }

         GlStateManager.popMatrix();
         RenderUtil.resetGlColorState();
      }
   }

   private EntityLivingBase findTargetEntity() {
      if (this.onlyAtKillAuraTarget.getValue()) {
         return CombatTargetUtil.getActiveTarget();
      } else {
         long l = (long)this.retargetDelay.getValue();
         if (!this.timeHelper.reached2(l)) {
            return null;
         } else {
            Rotation currentRotation = ClientManagers.rotationController.getCurrentRotation();
            if (currentRotation == null) {
               return null;
            } else {
               double d = 0.0;
               double d2 = 4.0;
               MovingObjectPosition hit = RayTraceUtil.rayTraceEntity(1.0F, currentRotation, d2, d);
               return hit != null && hit.entityHit instanceof EntityLivingBase
                  ? CombatTargetUtil.getActiveTargetOrDefault((EntityLivingBase)hit.entityHit)
                  : null;
            }
         }
      }
   }

   private double getEffectiveAttackRange() {
      return ClientManagers.moduleManager.killAura.isToggled() && ClientManagers.moduleManager.killAura.target != null
         ? ClientManagers.moduleManager.killAura.currentRange
         : (ClientManagers.moduleManager.range.isCombatRangeActive() ? ClientManagers.moduleManager.range.getCurrentRange() : (mc.playerController.isInCreativeMode() ? 4.5 : 3.0));
   }
}
