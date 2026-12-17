package com.entya.agri_work_app.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.entya.agri_work_app.R;
import com.entya.agri_work_app.data.DiaryDb;

import java.util.function.Consumer;

public abstract class Screen extends AppCompatActivity {
    protected static final int INK = 0xff18382c,
            GREEN = 0xff116044,
            MUTE = 0xff536b60,
            LIGHT = 0xffe1f1e6,
            WHITE = 0xffffffff,
            LINE = 0xffd7e3da,
            WARN = 0xff994a22;
    protected LinearLayout top, body, bottom;
    protected ScrollView scroll;
    protected DiaryDb db;
    protected String day;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this);
        db = DiaryDb.get(this);
        day = state == null ? getIntent().getStringExtra("day") : state.getString("day");
        LinearLayout root = column(null, 0);
        top = column(root, 0);
        scroll = new ScrollView(this);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        body = column(null, 0);
        pad(body, 16, 12);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        bottom = column(root, 0);
        bottom.setBackgroundColor(WHITE);
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (v, window) -> {
                    Insets i =
                            window.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.ime()
                                            | WindowInsetsCompat.Type.displayCutout());
                    v.setPadding(i.left, i.top, i.right, i.bottom);
                    keyboardChanged(window.isVisible(WindowInsetsCompat.Type.ime()));
                    return window;
                });
    }

    protected void keyboardChanged(boolean visible) {}

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString("day", day);
        super.onSaveInstanceState(state);
    }

    protected void open(Class<?> screen) {
        startActivity(new Intent(this, screen).putExtra("day", day));
    }

    protected void note(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    protected int dp(int i) {
        return Math.round(i * getResources().getDisplayMetrics().density);
    }

    protected void pad(View v, int x, int y) {
        v.setPadding(dp(x), dp(y), dp(x), dp(y));
    }

    protected GradientDrawable box(int color, int radius, int border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(radius));
        shape.setColor(color);
        if (border != 0) shape.setStroke(dp(1), border);
        return shape;
    }

    protected <T extends View> T add(LinearLayout parent, T v) {
        if (parent != null)
            parent.addView(
                    v,
                    new LinearLayout.LayoutParams(
                            parent.getOrientation() == LinearLayout.VERTICAL ? -1 : -2, -2));
        return v;
    }

    protected <T extends View> T stretch(T v) {
        v.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return v;
    }

    protected LinearLayout column(LinearLayout parent, int padding) {
        LinearLayout result = add(parent, new LinearLayout(this));
        result.setOrientation(LinearLayout.VERTICAL);
        pad(result, padding, padding);
        return result;
    }

    protected LinearLayout row(LinearLayout parent) {
        LinearLayout result = add(parent, new LinearLayout(this));
        result.setGravity(Gravity.CENTER_VERTICAL);
        return result;
    }

    protected void space(LinearLayout p, int n) {
        p.addView(new View(this), dp(n), dp(n));
    }

    protected void rule(LinearLayout p) {
        View line = new View(this);
        line.setBackgroundColor(LINE);
        p.addView(line, -1, dp(1));
    }

    protected LinearLayout card(LinearLayout parent) {
        LinearLayout c = column(parent, 14);
        c.setBackground(box(WHITE, 18, LINE));
        space(parent, 12);
        return c;
    }

    protected TextView text(LinearLayout p, String s, int size, int color, boolean bold) {
        TextView t = add(p, new TextView(this));
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    protected void icon(TextView t, int resource) {
        if (resource == 0) return;
        Drawable d =
                androidx.appcompat.content.res.AppCompatResources.getDrawable(this, resource)
                        .mutate();
        d.setTint(t.getCurrentTextColor());
        t.setCompoundDrawablesWithIntrinsicBounds(d, null, null, null);
        t.setCompoundDrawablePadding(dp(7));
    }

    protected TextView button(LinearLayout p, String label, int image, int bg, Runnable action) {
        TextView b = text(p, label, 15, bg == GREEN ? WHITE : GREEN, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(bg == GREEN ? 54 : 48));
        pad(b, 7, 6);
        icon(b, image);
        b.setFocusable(true);
        b.setAccessibilityDelegate(
                new View.AccessibilityDelegate() {
                    @Override
                    public void onInitializeAccessibilityNodeInfo(
                            View host, android.view.accessibility.AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        info.setClassName(android.widget.Button.class.getName());
                    }
                });
        b.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(0x304bb983), box(bg, 13, 0), box(WHITE, 13, 0)));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    protected TextView symbol(LinearLayout p, int image, String description, Runnable action) {
        TextView b = button(p, "", image, 0, action);
        b.setContentDescription(description);
        b.setCompoundDrawablePadding(0);
        b.setGravity(Gravity.CENTER);
        pad(b, 13, 0);
        return b;
    }

    protected EditText input(
            LinearLayout p,
            String value,
            String hint,
            int size,
            boolean multi,
            Consumer<String> change) {
        EditText e = add(p, new EditText(this));
        e.setTextSize(size);
        e.setInputType(
                InputType.TYPE_CLASS_TEXT | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        e.setMinHeight(dp(50));
        e.setBackground(null);
        pad(e, 2, 9);
        e.setTextColor(INK);
        e.setHintTextColor(0xff698076);
        e.setHint(hint);
        e.setText(value);
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void afterTextChanged(Editable s) {
                        change.accept(s.toString());
                    }
                });
        return e;
    }

    protected void heading(String title) {
        LinearLayout bar = row(top);
        bar.setBackgroundColor(WHITE);
        pad(bar, 6, 4);
        symbol(bar, R.drawable.ic_back, "戻る", this::finish);
        text(bar, title, 20, INK, true);
        rule(top);
    }
}
