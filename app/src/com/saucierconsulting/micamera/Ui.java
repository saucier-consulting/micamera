package com.saucierconsulting.micamera;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared look: near-black, neon accents, glassy gradient-bordered buttons. */
final class Ui {
    static final int BG = Color.rgb(7, 7, 12);
    static final int CYAN = Color.rgb(0, 229, 255);
    static final int MAGENTA = Color.rgb(255, 43, 214);
    static final int LIME = Color.rgb(182, 255, 59);
    static final Typeface HEAVY = Typeface.create("sans-serif-black", Typeface.BOLD);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    /** Gradient text that paints itself once it knows its width. */
    static TextView gradientText(final Context c, String s, float sp, final int a, final int b) {
        final TextView t = new TextView(c) {
            @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
                super.onSizeChanged(w, h, ow, oh);
                getPaint().setShader(new LinearGradient(0, 0, w, h, a, b, Shader.TileMode.CLAMP));
            }
        };
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(HEAVY);
        t.setLetterSpacing(0.06f);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Color.WHITE);
        return t;
    }

    static TextView label(Context c, String s, float sp, int color, float tracking) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(MEDIUM);
        t.setLetterSpacing(tracking);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /** Glass pill with a 2dp gradient border. */
    static LayerDrawable glass(Context c, int a, int b, float radiusDp) {
        float r = dp(c, radiusDp);
        GradientDrawable border = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        border.setCornerRadius(r);
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(255, 22, 22, 32), Color.argb(255, 12, 12, 18)});
        fill.setCornerRadius(r - dp(c, 2));
        LayerDrawable ld = new LayerDrawable(new android.graphics.drawable.Drawable[]{border, fill});
        int i = dp(c, 2);
        ld.setLayerInset(1, i, i, i, i);
        return ld;
    }

    /** Big neon action button: icon + bold uppercase label + small caption. */
    static LinearLayout actionButton(Context c, int iconRes, String text, String caption, int a, int b) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 22), 0, dp(c, 22), 0);
        row.setBackground(glass(c, a, b, 26));
        row.setElevation(dp(c, 14));
        row.setOutlineAmbientShadowColor(a);
        row.setOutlineSpotShadowColor(b);
        row.setClickable(true);

        ImageView icon = new ImageView(c);
        icon.setImageResource(iconRes);
        icon.setColorFilter(a);
        GradientDrawable chip = new GradientDrawable();
        chip.setShape(GradientDrawable.OVAL);
        chip.setColor(Color.argb(40, Color.red(a), Color.green(a), Color.blue(a)));
        icon.setBackground(chip);
        int p = dp(c, 13);
        icon.setPadding(p, p, p, p);
        row.addView(icon, new LinearLayout.LayoutParams(dp(c, 58), dp(c, 58)));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(c, 18), 0, 0, 0);
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(24);
        t.setTypeface(HEAVY);
        t.setLetterSpacing(0.08f);
        t.setTextColor(Color.WHITE);
        col.addView(t);
        TextView cap = label(c, caption, 12, Color.argb(150, 255, 255, 255), 0.18f);
        cap.setGravity(Gravity.START);
        col.addView(cap);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = label(c, "\u2192", 26, b, 0f);
        row.addView(arrow);
        pressFx(row);
        return row;
    }

    /** Press: quick shrink + dim; release: springy overshoot back. */
    static void pressFx(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.95f).scaleY(0.95f).alpha(0.85f).setDuration(90).setInterpolator(null).start();
                } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320)
                        .setInterpolator(new OvershootInterpolator(3f)).start();
                }
                return false;
            }
        });
    }

    static void breathe(View v) {
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v,
            PropertyValuesHolder.ofFloat("alpha", 0.55f, 1f));
        a.setDuration(2200);
        a.setRepeatCount(ObjectAnimator.INFINITE);
        a.setRepeatMode(ObjectAnimator.REVERSE);
        a.start();
    }

    /** Near-black backdrop with two soft neon glows and a faint grid. */
    static class GlowBackground extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grid = new Paint();
        GlowBackground(Context c) { super(c); grid.setColor(Color.argb(14, 255, 255, 255)); grid.setStrokeWidth(1); }
        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            cv.drawColor(BG);
            float step = w / 9f;
            for (float x = step; x < w; x += step) cv.drawLine(x, 0, x, h, grid);
            for (float y = step; y < h; y += step) cv.drawLine(0, y, w, y, grid);
            glow(cv, w * 0.05f, h * 0.12f, w * 0.85f, CYAN, 70);
            glow(cv, w * 0.95f, h * 0.88f, w * 0.95f, MAGENTA, 70);
            glow(cv, w * 0.9f, h * 0.35f, w * 0.45f, LIME, 22);
        }
        private void glow(Canvas cv, float x, float y, float r, int col, int alpha) {
            p.setShader(new RadialGradient(x, y, r,
                Color.argb(alpha, Color.red(col), Color.green(col), Color.blue(col)), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r, p);
        }
    }
}
