package net.augustus.modules.combat;

import java.awt.Color;
import java.util.ArrayList;
import net.augustus.modules.Categorys;
import net.augustus.modules.Module;
import net.augustus.utils.LicenseTimestampStore;
import net.augustus.events.listeners.TickListener;
import net.augustus.settings.BooleanValue;
import net.augustus.settings.BooleansSetting;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

public class Teams extends Module implements TickListener {
   private final BooleansSetting modes;
   private final BooleanValue autoTeams;
   private final ArrayList teammates;
   private boolean hasMultipleTeams;
   private String localClanTag;

   public Teams() {
       super("Teams", "Verbündete", Color.red, Categorys.COMBAT);
      this.modes = (BooleansSetting)(new BooleansSetting(this, "Modes", "Color", new String[]{"Name", "Color", "Clan"})).markVisualOnly();
      this.autoTeams = (BooleanValue)(new BooleanValue(this, "AutoTeams", false)).markVisualOnly();
      this.teammates = new ArrayList();
      this.hasMultipleTeams = false;
      this.localClanTag = "";
   }

   public void onEnable() {
      this.teammates.clear();
      this.hasMultipleTeams = false;
      this.localClanTag = "";
   }

   public void onDisable() {
      this.teammates.clear();
      this.hasMultipleTeams = false;
      this.localClanTag = "";
   }

   public void updateEventSubscriptions() {
      byte b = 40;
      this.toggleEventSubscription(b);
   }

   public void onTick2() {
      this.teammates.clear();
      this.hasMultipleTeams = false;
      this.localClanTag = "";
      if (mc.theWorld == null || mc.thePlayer == null) return;
      this.localClanTag = this.getClanTag(mc.thePlayer);
      for (Entity entity : (Iterable<Entity>)(mc.theWorld.loadedEntityList)) {
         if (this.isCurrentPlayer(entity) && this.isOpposingTeam((EntityPlayer)entity)) this.hasMultipleTeams = true;
      }
      for (Entity entity : (Iterable<Entity>)(mc.theWorld.loadedEntityList)) {
         if (this.matchesTeamCheck(entity)) this.teammates.add((EntityPlayer)entity);
      }
   }

   private boolean isCurrentPlayer(Entity entity) {
      return mc.theWorld != null && mc.thePlayer != null && entity instanceof EntityPlayer
            && entity != mc.thePlayer && entity.entityWorld == mc.theWorld
            && !entity.isDead && mc.theWorld.loadedEntityList.contains(entity);
   }

   private ScorePlayerTeam getScoreTeam(EntityPlayer player) {
      Scoreboard scoreboard = mc.theWorld.getScoreboard();
      return scoreboard == null ? null : scoreboard.getPlayersTeam(player.getName());
   }

   private boolean matchesTeamCheck(Entity entity) {
      if (!this.isCurrentPlayer(entity)) return false;
      EntityPlayer player = (EntityPlayer)entity;
      String mode = this.modes.getSelectedValue();
      if ("Clan".equals(mode)) {
         String local = this.getClanTag(mc.thePlayer);
         return !local.isEmpty() && local.equals(this.getClanTag(player));
      }
      ScorePlayerTeam local = this.getScoreTeam(mc.thePlayer);
      ScorePlayerTeam other = this.getScoreTeam(player);
      if (local == null || other == null) return false;
      if ("Name".equals(mode)) return local.isSameTeam(other);
      if (!"Color".equals(mode) || !this.isLicenseTimestampValid()) return false;
      int color = this.getTeamColor(local);
      // Empty/reset/format-only and default-white prefixes do not identify a team.
      if (!this.isMeaningfulColor(color) || color != this.getTeamColor(other)) return false;
      return local.isSameTeam(other) || this.hasOpposingColor(color);
   }

   private boolean isOpposingTeam(EntityPlayer player) {
      String mode = this.modes.getSelectedValue();
      if ("Clan".equals(mode)) {
         String other = this.getClanTag(player);
         return !this.localClanTag.isEmpty() && !other.isEmpty() && !this.localClanTag.equals(other);
      }
      ScorePlayerTeam local = this.getScoreTeam(mc.thePlayer);
      ScorePlayerTeam other = this.getScoreTeam(player);
      if (local == null || other == null || local.isSameTeam(other)) return false;
      if ("Name".equals(mode)) return true;
      int localColor = this.getTeamColor(local), otherColor = this.getTeamColor(other);
      return "Color".equals(mode) && this.isMeaningfulColor(localColor)
            && this.isMeaningfulColor(otherColor) && localColor != otherColor;
   }

   private boolean isMeaningfulColor(int color) {
      return color >= 0 && color != 15;
   }

   private boolean hasOpposingColor(int localColor) {
      for (Entity entity : (Iterable<Entity>)(mc.theWorld.loadedEntityList)) {
         if (!this.isCurrentPlayer(entity)) continue;
         ScorePlayerTeam team = this.getScoreTeam((EntityPlayer)entity);
         if (team != null) {
            int color = this.getTeamColor(team);
            if (this.isMeaningfulColor(color) && color != localColor) return true;
         }
      }
      return false;
   }

   private int getTeamColor(ScorePlayerTeam team) {
      int color = -1;
      String prefix = team.getColorPrefix();
      boolean hasColorCode = false;
      for (int i = 0; i + 1 < prefix.length(); i++) {
         if (prefix.charAt(i) != '§') continue;
         char code = Character.toLowerCase(prefix.charAt(++i));
         int index = "0123456789abcdef".indexOf(code);
         if (index >= 0) {
            color = index;
            hasColorCode = true;
         } else if (code == 'r') {
            color = -1;
            hasColorCode = true;
         }
      }
      EnumChatFormatting format = team.getChatFormat();
      return !hasColorCode && format != null && format.isColor() ? format.getColorIndex() : color;
   }

   private String getClanTag(EntityPlayer player) {
      IChatComponent display = player.getDisplayName();
      if (display == null) return "";
      String text = display.getFormattedText();
      if (text == null) return "";
      String marker = "§7 [§e";
      int start = text.indexOf(marker);
      if (start < 0) return "";
      start += marker.length();
      int end = text.indexOf(']', start);
      if (end < 0) return "";
      return EnumChatFormatting.getTextWithoutFormattingCodes(text.substring(start, end)).trim();
   }

   private boolean canUseTeammates() {
      return mc.theWorld != null && mc.thePlayer != null && this.isToggled()
            && (!this.autoTeams.getValue() || this.hasMultipleTeams);
   }

   public boolean isTeammate(Entity entity) {
      return this.canUseTeammates() && this.teammates.contains(entity) && this.matchesTeamCheck(entity);
   }

   public boolean isTeammateName(String str) {
      if (str == null || !this.canUseTeammates()) return false;
      for (EntityPlayer player : (Iterable<EntityPlayer>)(this.teammates)) {
         if (player.getName().equals(str) && this.matchesTeamCheck(player)) return true;
      }
      return false;
   }

   public ArrayList getTeammates() {
      ArrayList current = new ArrayList();
      if (this.canUseTeammates()) {
         for (EntityPlayer player : (Iterable<EntityPlayer>)(this.teammates)) {
            if (this.matchesTeamCheck(player)) current.add(player);
         }
      }
      return current;
   }

   private boolean isLicenseTimestampValid() {
      byte[] timestampBytes = LicenseTimestampStore.timestampBytes;
      boolean flag = false;
      if (timestampBytes != null && timestampBytes.length >= 8) {
         long l = 0L;

         for (int i = 0; i < 8; i++) {
            l <<= 8;
            l |= (long)(timestampBytes[i] & 255);
         }

         long l2 = System.currentTimeMillis() - l;
         String str = "518400000";
         long l3 = 0L;
         int n = 0;
         int length = str.length();

         while (n < length) {
            int n2 = Character.digit(str.charAt(n++), 10);
            l3 *= 10L;
            l3 -= (long)n2;
         }

         l3 = -l3;
         flag = l2 <= l3;
      }

      return flag;
   }


}
