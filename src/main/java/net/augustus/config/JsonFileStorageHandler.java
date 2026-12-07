package net.augustus.config;

import net.augustus.settings.Setting;
import net.augustus.utils.UnaryFunction;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

public class JsonFileStorageHandler {
   private final UnaryFunction encoder;
   private final UnaryFunction decoder;

   public void ensureParentDirectory(File file) {
      try {
         Files.createDirectories(file.toPath().toAbsolutePath().getParent());
      } catch (IOException e) {
         throw new UncheckedIOException("Cannot create config directory for " + file, e);
      }
   }

   public JsonElement read(File file, Gson gson, Class clazz, Supplier supplier) {
      Setting[] cachedSettings = ConfigManager.getCachedSettings();
      JsonElement elem;
      try {
         this.ensureParentDirectory(file);
         byte[] bytes = Files.readAllBytes(file.toPath());
         if (this.decoder != null) {
            String str = (String)this.decoder.apply(bytes);
            elem = (JsonElement)gson.fromJson(str, clazz);
         } else {
            elem = (JsonElement)gson.fromJson(new String(bytes, StandardCharsets.UTF_8), clazz);
         }
      } catch (Exception e) {
         elem = supplier != null ? (JsonElement)supplier.get() : null;
      }

      if (supplier != null && this.isEmpty(elem)) {
         elem = (JsonElement)supplier.get();
      }

      return elem;
   }

   public JsonElement read(File file, Gson gson, Class clazz) {
      Object obj = null;
      return this.read(file, gson, clazz, (Supplier)obj);
   }

   public JsonFileStorageHandler() {
      this.encoder = null;
      this.decoder = null;
   }

   public boolean isEmpty(JsonElement elem) {
      Setting[] cachedSettings = ConfigManager.getCachedSettings();
      if (elem == null) {
         return true;
      } else {
         if (elem instanceof JsonObject) {
            JsonObject json = (JsonObject)elem;
            if (json.entrySet().isEmpty()) {
               return true;
            }
         } else if (elem instanceof JsonArray) {
            JsonArray array = (JsonArray)elem;
            if (array.isEmpty()) {
               return true;
            }
         }

         return false;
      }
   }

   public JsonFileStorageHandler(UnaryFunction unaryFunction, UnaryFunction unaryFunction2) {
      this.encoder = unaryFunction;
      this.decoder = unaryFunction2;
   }

   public void write(File file, JsonElement elem, Gson gson) {
      Path temporary = null;
      try {
         this.ensureParentDirectory(file);
         String str = gson.toJson(elem);
         byte[] bytes = this.encoder == null ? str.getBytes(StandardCharsets.UTF_8) : (byte[])this.encoder.apply(str);
         if (bytes == null || bytes.length == 0) throw new IOException("Config encoder produced no data");
         Path target = file.toPath().toAbsolutePath();
         temporary = Files.createTempFile(target.getParent(), ".augustus-config-", ".tmp");
         if (Files.exists(target) && Files.getFileStore(target).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(temporary, Files.getPosixFilePermissions(target));
         }
         try (FileOutputStream output = new FileOutputStream(temporary.toFile())) {
            output.write(bytes);
            output.getFD().sync();
         }
         try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException e) {
         throw new UncheckedIOException("Cannot save config " + file, e);
      } finally {
         if (temporary != null) {
            try { Files.deleteIfExists(temporary); }
            catch (IOException cleanupFailure) { cleanupFailure.printStackTrace(); }
         }
      }
   }
}
