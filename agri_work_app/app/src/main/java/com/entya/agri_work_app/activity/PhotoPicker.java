package com.entya.agri_work_app.activity;

import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.entya.agri_work_app.R;

import java.util.function.Consumer;

final class PhotoPicker {
    private final ActivityResultLauncher<String[]> launcher;

    PhotoPicker(ComponentActivity activity, Consumer<Uri> onSelected) {
        launcher = activity.registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri == null) {
                return;
            }
            try {
                activity.getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException | IllegalArgumentException e) {
                Toast.makeText(activity, R.string.image_access_error, Toast.LENGTH_SHORT).show();
                return;
            }
            onSelected.accept(uri);
        });
    }

    void launch() {
        launcher.launch(new String[]{"image/*"});
    }
}
