package com.kugou.autosignin;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class ProjectDialog extends Dialog {
    private static final int BACKGROUND = Color.rgb(30, 31, 38);
    private static final int CARD = Color.rgb(43, 45, 55);
    private static final int PRIMARY = Color.rgb(160, 204, 255);
    private static final int TEXT = Color.rgb(243, 245, 249);
    private static final int MUTED = Color.rgb(189, 197, 209);
    private final Activity activity;
    private final TextView result;
    private final Button sign;

    ProjectDialog(Activity activity, String lastResult) {
        super(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
        this.activity = activity;
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(24), dp(24), dp(20));
        content.setBackground(shape(BACKGROUND, 24));

        TextView title = text("KugouAutoSignin", 22, TEXT, true);
        content.addView(title);
        TextView subtitle = text("每日签到 · 自动领取", 14, MUTED, false);
        add(content, subtitle, 5);

        TextView heading = text("最近一次尝试", 14, MUTED, true);
        add(content, heading, 24);
        result = text(lastResult, 15, TEXT, false);
        result.setLineSpacing(dp(5), 1f);
        result.setPadding(dp(16), dp(14), dp(16), dp(14));
        result.setBackground(shape(CARD, 14));
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(content, result, 10);

        TextView info = text("每天首次打开酷狗概念版时自动尝试签到和领取 VIP。手动补签将重新尝试当天的两个接口。", 14, MUTED, false);
        info.setLineSpacing(dp(3), 1f);
        add(content, info, 18);

        sign = button("手动补签", PRIMARY, Color.rgb(17, 35, 53));
        add(content, sign, 22);
        Button github = button("打开 GitHub 项目", CARD, TEXT);
        add(content, github, 10);
        Button close = button("关闭", BACKGROUND, MUTED);
        add(content, close, 6);
        close.setOnClickListener(view -> dismiss());
        github.setOnClickListener(view -> { if (githubAction != null) githubAction.run(); });
        sign.setOnClickListener(view -> { if (signAction != null) signAction.run(); });

        TextView disclaimer = text("仅供学习交流，请遵守酷狗服务条款。领取结果和权益以平台实际返回为准，使用风险由使用者承担。", 12, MUTED, false);
        disclaimer.setLineSpacing(dp(2), 1f);
        add(content, disclaimer, 18);

        ScrollView scroll = new ScrollView(activity) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
                if (View.MeasureSpec.getMode(heightMeasureSpec) != View.MeasureSpec.UNSPECIFIED) {
                    maxHeight = Math.min(maxHeight, View.MeasureSpec.getSize(heightMeasureSpec));
                }
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST));
            }
        };
        scroll.setFillViewport(false);
        scroll.setClipToOutline(true);
        scroll.setBackground(shape(BACKGROUND, 24));
        scroll.addView(content);
        setContentView(scroll);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.65f);
        }
    }

    private Runnable githubAction;
    private Runnable signAction;

    void setGithubAction(Runnable action) { githubAction = action; }
    void setSignAction(Runnable action) { signAction = action; }

    void setResult(String value, boolean running) {
        result.setText(value);
        sign.setEnabled(!running);
        sign.setAlpha(running ? 0.6f : 1f);
        sign.setText(running ? "正在补签…" : "手动补签");
    }

    @Override public void show() {
        super.show();
        Window window = getWindow();
        if (window != null) {
            int width = Math.min(activity.getResources().getDisplayMetrics().widthPixels - dp(32), dp(440));
            window.setLayout(width, android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String value, int background, int color) {
        Button view = new Button(activity);
        view.setText(value);
        view.setTextSize(15);
        view.setTextColor(color);
        view.setAllCaps(false);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
        view.setBackgroundTintList(null);
        view.setBackground(shape(background, 12));
        return view;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private int dp(float value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }
}
