package com.kycflow.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Locale;

@CapacitorPlugin(name = "MediaStorePlugin")
public class MediaStorePlugin extends Plugin {

    @PluginMethod
    public void saveImage(PluginCall call) {
        String base64 = call.getString("base64");
        String fileName = call.getString("fileName", "KYC_" + System.currentTimeMillis() + ".png");
        String album = call.getString("album", "KYC_Flow");
        String mimeType = detectMimeType(fileName, call.getString("mimeType"), "image/png");
        writeToMediaStore(call, base64, fileName, album, mimeType, true);
    }

    @PluginMethod
    public void saveVideo(PluginCall call) {
        String base64 = call.getString("base64");
        String fileName = call.getString("fileName", "KYC_MOTION_" + System.currentTimeMillis() + ".webm");
        String album = call.getString("album", "KYC_Flow");
        String mimeType = detectMimeType(fileName, call.getString("mimeType"), "video/webm");
        writeToMediaStore(call, base64, fileName, album, mimeType, false);
    }

    @PluginMethod
    public void saveMedia(PluginCall call) {
        String base64 = call.getString("base64");
        String fileName = call.getString("fileName", "KYC_" + System.currentTimeMillis() + ".png");
        String album = call.getString("album", "KYC_Flow");
        String explicitMime = call.getString("mimeType");
        String mimeType = detectMimeType(fileName, explicitMime, "image/png");
        boolean isImage = !mimeType.toLowerCase(Locale.ROOT).startsWith("video/");
        writeToMediaStore(call, base64, fileName, album, mimeType, isImage);
    }

    private String detectMimeType(String fileName, String explicitMime, String fallback) {
        if (explicitMime != null && !explicitMime.trim().isEmpty()) {
            return explicitMime.trim();
        }
        String lower = (fileName == null ? "" : fileName).toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mov")) return "video/quicktime";
        return fallback;
    }

    private void writeToMediaStore(
            PluginCall call,
            String base64,
            String fileName,
            String album,
            String mimeType,
            boolean isImage
    ) {
        if (base64 == null || base64.isEmpty()) {
            call.reject("Media base64 data is required");
            return;
        }

        int commaIndex = base64.indexOf(",");
        if (commaIndex != -1) {
            base64 = base64.substring(commaIndex + 1);
        }

        byte[] mediaBytes;
        try {
            mediaBytes = Base64.decode(base64, Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            call.reject("Invalid base64 media data: " + e.getMessage());
            return;
        }

        String safeAlbum = (album == null || album.trim().isEmpty()) ? "KYC_Flow" : album.trim();

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContext().getContentResolver();
                ContentValues values = new ContentValues();

                Uri collection = isImage
                        ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                String baseDir = isImage
                        ? Environment.DIRECTORY_PICTURES
                        : Environment.DIRECTORY_MOVIES;

                values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, baseDir + "/" + safeAlbum);
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);

                Uri mediaUri = resolver.insert(collection, values);
                if (mediaUri == null) {
                    call.reject("Failed to create MediaStore entry");
                    return;
                }

                try (OutputStream out = resolver.openOutputStream(mediaUri)) {
                    if (out == null) {
                        call.reject("Failed to open output stream");
                        return;
                    }
                    out.write(mediaBytes);
                    out.flush();
                }

                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(mediaUri, values, null, null);

                JSObject ret = new JSObject();
                ret.put("uri", mediaUri.toString());
                ret.put("fileName", fileName);
                ret.put("album", safeAlbum);
                ret.put("folder", baseDir + "/" + safeAlbum);
                call.resolve(ret);
            } else {
                File baseDir = Environment.getExternalStoragePublicDirectory(
                        isImage ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_MOVIES
                );
                File dir = new File(baseDir, safeAlbum);
                if (!dir.exists() && !dir.mkdirs()) {
                    call.reject("Failed to create media directory");
                    return;
                }
                File outFile = new File(dir, fileName);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(mediaBytes);
                    fos.flush();
                }
                JSObject ret = new JSObject();
                ret.put("path", outFile.getAbsolutePath());
                ret.put("fileName", fileName);
                ret.put("album", safeAlbum);
                ret.put("folder", dir.getAbsolutePath());
                call.resolve(ret);
            }
        } catch (Exception e) {
            call.reject("Save failed: " + e.getMessage());
        }
    }
}
