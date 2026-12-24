package com.entya.agri_work_app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.net.Uri;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.appcompat.widget.AppCompatImageView;
import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Photos {
    public static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private Photos() {}

    public static File file(Context c, String name) {
        return new File(new File(c.getFilesDir(), "photos"), name);
    }

    private static Bitmap read(File file, int max) throws IOException {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), opts);
        opts.inSampleSize = 1;
        int side = Math.max(opts.outWidth, opts.outHeight);
        while (side / opts.inSampleSize > max * 1.5) opts.inSampleSize *= 2;
        opts.inJustDecodeBounds = false;
        Bitmap b = BitmapFactory.decodeFile(file.getPath(), opts);
        if (b == null) throw new IOException("画像を読み込めません");
        return b;
    }

    // Normalize orientation and omit EXIF (including GPS) in the stored upload copy.
    public static String store(Context c, Uri uri, int max) throws IOException {
        File temp = File.createTempFile("import-", ".tmp", c.getCacheDir());
        try {
            try (InputStream in = c.getContentResolver().openInputStream(uri);
                    FileOutputStream out = new FileOutputStream(temp)) {
                if (in == null) throw new IOException();
                byte[] buf = new byte[32768];
                int count;
                while ((count = in.read(buf)) != -1) out.write(buf, 0, count);
            }
            Bitmap b = read(temp, max);
            Matrix transform = new Matrix();
            int orientation =
                    new ExifInterface(temp.getPath())
                            .getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            switch (orientation) {
                case 2:
                    transform.setScale(-1, 1);
                    break;
                case 3:
                    transform.setRotate(180);
                    break;
                case 4:
                    transform.setScale(1, -1);
                    break;
                case 5:
                    transform.setRotate(90);
                    transform.postScale(-1, 1);
                    break;
                case 6:
                    transform.setRotate(90);
                    break;
                case 7:
                    transform.setRotate(-90);
                    transform.postScale(-1, 1);
                    break;
                case 8:
                    transform.setRotate(-90);
                    break;
            }
            float scale = Math.min(1f, (float) max / Math.max(b.getWidth(), b.getHeight()));
            transform.postScale(scale, scale);
            Bitmap normalized =
                    Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), transform, true);
            if (b != normalized) b.recycle();
            File folder = file(c, "");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException();
            File result = File.createTempFile("farm-", ".jpg", folder);
            try (FileOutputStream out = new FileOutputStream(result)) {
                if (!normalized.compress(Bitmap.CompressFormat.JPEG, 85, out))
                    throw new IOException();
            } finally {
                normalized.recycle();
            }
            return result.getName();
        } finally {
            temp.delete();
        }
    }

    // Returns the same file when it is small enough, otherwise a smaller copy in the cache with the
    // same name. The stored photo is not changed; the caller deletes the copy.
    public static File fit(Context c, File source, int bytes) throws IOException {
        if (source.length() <= bytes) return source;
        File folder = new File(c.getCacheDir(), "upload");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException();
        File result = new File(folder, source.getName());
        Bitmap b = BitmapFactory.decodeFile(source.getPath());
        if (b == null) throw new IOException("画像を読み込めません");
        try {
            while (true) {
                for (int quality = 85; quality >= 55; quality -= 10) {
                    try (FileOutputStream out = new FileOutputStream(result)) {
                        if (!b.compress(Bitmap.CompressFormat.JPEG, quality, out))
                            throw new IOException();
                    }
                    if (result.length() <= bytes) return result;
                }
                // Prefer fewer pixels to visible JPEG artifacts.
                int width = b.getWidth() * 4 / 5, height = b.getHeight() * 4 / 5;
                if (width < 1 || height < 1) throw new IOException();
                Bitmap smaller = Bitmap.createScaledBitmap(b, width, height, true);
                b.recycle();
                b = smaller;
            }
        } catch (IOException e) {
            result.delete();
            throw e;
        } finally {
            b.recycle();
        }
    }

    public static void show(Screen screen, LinearLayout parent, String name, int height) {
        ImageView image = new Thumbnail(screen, name, height);
        image.setContentDescription("作業写真");
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(screen.box(0xffeef2ef, 12, 0));
        image.setClipToOutline(true);
        parent.addView(image, new LinearLayout.LayoutParams(-1, screen.dp(height)));
    }

    // A long day may include dozens of photos. Keep bitmaps only for visible views.
    private static final class Thumbnail extends AppCompatImageView
            implements ViewTreeObserver.OnPreDrawListener {
        private final File source;
        private final int limit;
        private final Rect viewport = new Rect();
        private final android.os.Handler main =
                new android.os.Handler(android.os.Looper.getMainLooper());
        private volatile int generation;
        private boolean visible;

        Thumbnail(Screen screen, String name, int height) {
            super(screen);
            source = file(screen, name);
            limit = height <= 120 ? 400 : 800;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override
        protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnPreDrawListener(this);
            generation++;
            visible = false;
            setImageDrawable(null);
            super.onDetachedFromWindow();
        }

        @Override
        public boolean onPreDraw() {
            boolean show = isShown() && getLocalVisibleRect(viewport);
            if (show == visible) return true;
            visible = show;
            int request = ++generation;
            if (!visible) {
                setImageDrawable(null);
                return true;
            }
            IO.execute(
                    () -> {
                        if (request != generation) return;
                        try {
                            Bitmap bitmap = read(source, limit);
                            main.post(
                                    () -> {
                                        if (request == generation) setImageBitmap(bitmap);
                                        else bitmap.recycle();
                                    });
                        } catch (IOException e) {
                            main.post(
                                    () -> {
                                        if (request == generation)
                                            setImageResource(android.R.drawable.ic_dialog_alert);
                                    });
                        }
                    });
            return true;
        }
    }
}
