package com.entya.agri_work_app.blog;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class WordPressTest {
    private static Publisher.Stop rejected(int status, String answer) {
        return WordPress.rejected("記事の更新", status, answer);
    }

    @Test
    public void refusalNamesTheStepAndTheReason() {
        Publisher.Stop role =
                rejected(
                        403,
                        "{\"code\":\"rest_cannot_edit\",\"message\":\"この投稿を<b>編集</b>する権限がありません。\"}");
        assertEquals(
                "記事の更新に失敗しました（403）\nこの投稿を編集する権限がありません。\n[rest_cannot_edit]",
                role.getMessage());
        assertEquals("rest_cannot_edit", role.code);
        for (String page : new String[] {"<html>403 Forbidden</html>", "", "{}", "[]"})
            assertTrue(rejected(403, page).getMessage().contains("WAF"));
    }

    @Test
    public void onlyADeletedArticleCountsAsGone() {
        String deleted = "{\"code\":\"rest_post_invalid_id\",\"message\":\"Invalid post ID.\"}";
        assertTrue(rejected(404, deleted) instanceof Publisher.Gone);
        assertFalse(rejected(404, "{\"code\":\"rest_no_route\"}") instanceof Publisher.Gone);
        assertFalse(rejected(404, "<html>") instanceof Publisher.Gone);
    }
}
