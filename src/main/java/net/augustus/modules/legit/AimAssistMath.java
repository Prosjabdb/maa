package net.augustus.modules.legit;

import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;

/** Geometry and elapsed-time integration used only by AimAssist. */
final class AimAssistMath {
   static final double DEGREES_PER_COUNT = 0.15;
   static final double MAX_FRAME_SECONDS = 0.05;
   private static final double EPSILON = 1.0E-10;

   private AimAssistMath() { }

   static double clamp(double value, double low, double high) {
      return Math.max(low, Math.min(high, value));
   }

   static double finiteClamp(double value, double low, double high) {
      return Double.isFinite(value) ? clamp(value, low, high) : low;
   }

   static double wrap(double angle) {
      angle %= 360.0;
      if (angle >= 180.0) angle -= 360.0;
      if (angle < -180.0) angle += 360.0;
      return angle;
   }

   static double frameSeconds(long previousNanos, long nowNanos) {
      if (previousNanos == 0L || nowNanos <= previousNanos) return 0.0;
      return Math.min((nowNanos - previousNanos) / 1.0E9, MAX_FRAME_SECONDS);
   }

   /** Exact integration of min(maximum rate, proportional response), with no overshoot. */
   static double smoothStep(double error, double degreesPerSecond, double smoothness, double seconds) {
      if (!Double.isFinite(error) || !Double.isFinite(degreesPerSecond) || degreesPerSecond <= 0.0
         || !Double.isFinite(smoothness) || smoothness < 1.0 || !Double.isFinite(seconds) || seconds <= 0.0) return 0.0;
      seconds = Math.min(seconds, MAX_FRAME_SECONDS);
      double distance = Math.abs(error);
      // Speed retains the existing degrees-per-tick scale; smoothness retains its near-target response.
      double response = 20.0 / smoothness;
      double transition = degreesPerSecond / response;
      double linearSeconds = Math.max(0.0, (distance - transition) / degreesPerSecond);
      double step = seconds <= linearSeconds ? degreesPerSecond * seconds
         : distance - Math.min(distance, transition) * Math.exp(-response * (seconds - linearSeconds));
      return Math.copySign(Math.min(distance, Math.max(0.0, step)), error);
   }

   static double yawTo(Vec3 eye, Vec3 point, double fallback) {
      double x = point.xCoord - eye.xCoord, z = point.zCoord - eye.zCoord;
      return x * x + z * z < EPSILON ? fallback : Math.toDegrees(Math.atan2(z, x)) - 90.0;
   }

   static double pitchTo(Vec3 eye, Vec3 point, double fallback) {
      double x = point.xCoord - eye.xCoord, y = point.yCoord - eye.yCoord, z = point.zCoord - eye.zCoord;
      return x * x + y * y + z * z < EPSILON ? fallback : -Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z)));
   }

   static boolean finiteBox(AxisAlignedBB box) {
      return box != null && Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ)
         && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ)
         && box.minX <= box.maxX && box.minY <= box.maxY && box.minZ <= box.maxZ;
   }

   private static double rayLength(AxisAlignedBB box, Vec3 eye) {
      double x = (box.minX + box.maxX) * 0.5 - eye.xCoord;
      double y = (box.minY + box.maxY) * 0.5 - eye.yCoord;
      double z = (box.minZ + box.maxZ) * 0.5 - eye.zCoord;
      double width = box.maxX - box.minX, height = box.maxY - box.minY, depth = box.maxZ - box.minZ;
      return Math.sqrt(x * x + y * y + z * z) + Math.sqrt(width * width + height * height + depth * depth) + 1.0E-6;
   }

   static Vec3 rayIntersection(AxisAlignedBB box, Vec3 eye, double yaw, double pitch) {
      double yawRadians = Math.toRadians(yaw), pitchRadians = Math.toRadians(pitch);
      double cosPitch = Math.cos(pitchRadians);
      double dx = -Math.sin(yawRadians) * cosPitch, dy = -Math.sin(pitchRadians), dz = Math.cos(yawRadians) * cosPitch;
      double near = 0.0, far = rayLength(box, eye);
      for (int axis = 0; axis < 3; axis++) {
         double origin = axis == 0 ? eye.xCoord : axis == 1 ? eye.yCoord : eye.zCoord;
         double direction = axis == 0 ? dx : axis == 1 ? dy : dz;
         double min = axis == 0 ? box.minX : axis == 1 ? box.minY : box.minZ;
         double max = axis == 0 ? box.maxX : axis == 1 ? box.maxY : box.maxZ;
         if (Math.abs(direction) < EPSILON) {
            if (origin < min || origin > max) return null;
         } else {
            double first = (min - origin) / direction, second = (max - origin) / direction;
            near = Math.max(near, Math.min(first, second));
            far = Math.min(far, Math.max(first, second));
            if (near > far) return null;
         }
      }
      return new Vec3(eye.xCoord + dx * near, eye.yCoord + dy * near, eye.zCoord + dz * near);
   }

   /** Keeps a ray already on the box; otherwise finds the box point nearest the finite forward ray. */
   static Vec3 closestAimPoint(AxisAlignedBB box, Vec3 eye, double yaw, double pitch) {
      Vec3 intersection = rayIntersection(box, eye, yaw, pitch);
      if (intersection != null) return intersection;
      double yawRadians = Math.toRadians(yaw), pitchRadians = Math.toRadians(pitch), cosPitch = Math.cos(pitchRadians);
      double dx = -Math.sin(yawRadians) * cosPitch, dy = -Math.sin(pitchRadians), dz = Math.cos(yawRadians) * cosPitch;
      double low = 0.0, high = rayLength(box, eye);
      // Squared distance from a point on a line to a convex box is convex. No per-iteration objects.
      for (int i = 0; i < 24; i++) {
         double first = low + (high - low) / 3.0, second = high - (high - low) / 3.0;
         if (distanceToBoxSquared(box, eye.xCoord + dx * first, eye.yCoord + dy * first, eye.zCoord + dz * first)
            <= distanceToBoxSquared(box, eye.xCoord + dx * second, eye.yCoord + dy * second, eye.zCoord + dz * second)) high = second;
         else low = first;
      }
      double length = (low + high) * 0.5;
      return new Vec3(clamp(eye.xCoord + dx * length, box.minX, box.maxX),
         clamp(eye.yCoord + dy * length, box.minY, box.maxY), clamp(eye.zCoord + dz * length, box.minZ, box.maxZ));
   }

   private static double distanceToBoxSquared(AxisAlignedBB box, double x, double y, double z) {
      double dx = x - clamp(x, box.minX, box.maxX), dy = y - clamp(y, box.minY, box.maxY), dz = z - clamp(z, box.minZ, box.maxZ);
      return dx * dx + dy * dy + dz * dz;
   }

   /** Signed movement needed to enter one projected angular band; axes remain independent. */
   static double errorToBox(AxisAlignedBB box, Vec3 eye, double angle, boolean horizontal) {
      if (horizontal) {
         if (eye.xCoord >= box.minX && eye.xCoord <= box.maxX && eye.zCoord >= box.minZ && eye.zCoord <= box.maxZ) return 0.0;
         double centerYaw = Math.toDegrees(Math.atan2((box.minZ + box.maxZ) * 0.5 - eye.zCoord,
            (box.minX + box.maxX) * 0.5 - eye.xCoord)) - 90.0;
         double min = 180.0, max = -180.0;
         for (int corner = 0; corner < 4; corner++) {
            double x = (corner < 2 ? box.minX : box.maxX) - eye.xCoord;
            double z = (corner % 2 == 0 ? box.minZ : box.maxZ) - eye.zCoord;
            double relative = wrap(Math.toDegrees(Math.atan2(z, x)) - 90.0 - centerYaw);
            min = Math.min(min, relative); max = Math.max(max, relative);
         }
         double relative = wrap(angle - centerYaw);
         return wrap(clamp(relative, min, max) - relative);
      }
      double nearX = eye.xCoord - clamp(eye.xCoord, box.minX, box.maxX), nearZ = eye.zCoord - clamp(eye.zCoord, box.minZ, box.maxZ);
      double farX = Math.max(Math.abs(box.minX - eye.xCoord), Math.abs(box.maxX - eye.xCoord));
      double farZ = Math.max(Math.abs(box.minZ - eye.zCoord), Math.abs(box.maxZ - eye.zCoord));
      double near = Math.sqrt(nearX * nearX + nearZ * nearZ), far = Math.sqrt(farX * farX + farZ * farZ);
      double min = 90.0, max = -90.0;
      for (int endpoint = 0; endpoint < 4; endpoint++) {
         double y = (endpoint < 2 ? box.minY : box.maxY) - eye.yCoord;
         double distance = endpoint % 2 == 0 ? near : far;
         double pitch = -Math.toDegrees(Math.atan2(y, distance));
         min = Math.min(min, pitch); max = Math.max(max, pitch);
      }
      return clamp(angle, min, max) - angle;
   }
}
