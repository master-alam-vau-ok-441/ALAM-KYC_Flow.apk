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

import java.io.OutputStream;

@CapacitorPlugin(name = "MediaStorePlugin")
public class MediaStorePlugin extends Plugin {

    @PluginMethod
    public void saveImage(PluginCall call) {
        saveMediaInternal(call, true);
    }

    @PluginMethod
    public void saveVideo(PluginCall call) {
        saveMediaInternal(call, false);
    }

    @PluginMethod
    public void saveMedia(PluginCall call) {
        String mimeType = call.getString("mimeType", "image/png");
        boolean isImage = mimeType == null || !mimeType.startsWith("video/");
        saveMediaInternal(call, isImage);
    }

    private void saveMediaInternal(PluginCall call, boolean isImage) {
        String base64 = call.getString("base64");
        String fileName = call.getString("fileName", isImage ? "kyc_" + System.currentTimeMillis() + ".png" : "kyc_" + System.currentTimeMillis() + ".webm");
        String album = call.getString("album", "KYC_Flow");
        String mimeType = call.getString("mimeType", isImage ? "image/png" : "video/webm");

        if (base64 == null || base64.isEmpty()) {
            call.reject("Missing base64 media data");
            return;
        }

        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            ContentResolver resolver = getContext().getContentResolver();

            Uri collection = isImage
                    ? (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        : MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                    : (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        : MediaStore.Video.Media.EXTERNAL_CONTENT_URI);

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                String baseDir = isImage ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_MOVIES;
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, baseDir + "/" + album);
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            }

            Uri itemUri = resolver.insert(collection, values);
            if (itemUri == null) {
                call.reject("MediaStore insert returned null");
                return;
            }

            try (OutputStream out = resolver.openOutputStream(itemUri)) {
                if (out == null) {
                    call.reject("Failed to open OutputStream");
                    return;
                }
                out.write(bytes);
                out.flush();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(itemUri, values, null, null);
            }

            JSObject ret = new JSObject();
            ret.put("uri", itemUri.toString());
            ret.put("fileName", fileName);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Gallery save failed: " + e.getMessage(), e);
        }
    }
}
