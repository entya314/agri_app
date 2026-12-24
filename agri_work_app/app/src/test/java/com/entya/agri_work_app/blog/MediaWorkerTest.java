package com.entya.agri_work_app.blog;

import static org.junit.Assert.*;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class MediaWorkerTest {
    private Context c;

    @Before
    public void prepare() throws Exception {
        c = RuntimeEnvironment.getApplication();
        File folder = new File(c.getFilesDir(), "outbox");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        for (int i = 3; i > 0; i--) assertTrue(new File(folder, "farm-" + i + ".jpg").createNewFile());
    }

    @Test
    public void lostAnswerIsNotUploadedTwice() throws Exception {
        List<String> server = new ArrayList<>();
        MediaWorker.Api api =
                new MediaWorker.Api() {
                    boolean failed;

                    @Override
                    public boolean uploaded(File image) {
                        return server.contains(image.getName());
                    }

                    @Override
                    public void upload(File image) throws Exception {
                        server.add(image.getName());
                        if (server.size() == 2 && !failed) {
                            failed = true;
                            throw new IOException();
                        }
                    }
                };
        assertThrows(IOException.class, () -> MediaWorker.drain(c, api, () -> false));
        assertEquals(2, MediaWorker.waiting(c).length);
        MediaWorker.drain(c, api, () -> false);
        assertEquals(Arrays.asList("farm-1.jpg", "farm-2.jpg", "farm-3.jpg"), server);
        assertEquals(0, MediaWorker.waiting(c).length);
    }
}
