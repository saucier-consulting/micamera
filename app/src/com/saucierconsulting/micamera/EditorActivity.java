package com.saucierconsulting.micamera;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Built-in editor: crop, rotate, filters, brightness/contrast/saturation. Saves a new copy. */
public class EditorActivity extends Activity {
    static final String[] FILTERS = {"ORIGINAL", "B&W", "VIVID", "WARM", "COOL", "FADE", "NEON"};

    private Bitmap src;          // decoded original (EXIF-corrected)
    private Bitmap work;         // src rotated by `rot`
    private int rot = 0;
    private int filter = 0;
    private int bright = 0, contrast = 0, sat = 0;   // -100..100

    private ImageView iv;
    private CropView crop;
    private FrameLayout panel;
    private View cropPanel, filterPanel, adjustPanel;
    private final TextView[] tabs = new TextView[3];
    private final ImageView[] thumbs = new ImageView[FILTERS.length];
    private TextView saveBtn;
    private boolean saving = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri uri = getIntent().getData();
        try {
            src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri),
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder d, ImageDecoder.ImageInfo info, ImageDecoder.Source s) {
                        int m = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        d.setTargetSampleSize(Math.max(1, m / 2400));
                        d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        d.setMutableRequired(false);
                    }
                });
        } catch (Exception e) {
            Toast.makeText(this, "Could not open photo", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        work = src;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // top bar
        FrameLayout top = new FrameLayout(this);
        int p = Ui.dp(this, 14);
        top.setPadding(p, p, p, p / 2);
        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_close);
        GradientDrawable circ = new GradientDrawable();
        circ.setShape(GradientDrawable.OVAL);
        circ.setColor(Color.argb(40, 255, 255, 255));
        circ.setStroke(Ui.dp(this, 1), Color.argb(90, 255, 255, 255));
        close.setBackground(circ);
        int cp = Ui.dp(this, 11);
        close.setPadding(cp, cp, cp, cp);
        close.setClickable(true);
        Ui.pressFx(close);
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        top.addView(close, new FrameLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46), Gravity.START | Gravity.CENTER_VERTICAL));
        TextView title = Ui.gradientText(this, "EDIT", 22, Ui.CYAN, Ui.MAGENTA);
        title.setLetterSpacing(0.3f);
        top.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        saveBtn = pill("SAVE COPY", Ui.CYAN, Ui.LIME);
        saveBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { save(); } });
        top.addView(saveBtn, new FrameLayout.LayoutParams(-2, Ui.dp(this, 46), Gravity.END | Gravity.CENTER_VERTICAL));
        root.addView(top);

        // image area
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stage.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        crop = new CropView(this);
        stage.addView(crop, new FrameLayout.LayoutParams(-1, -1));
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));

        // tabs
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setGravity(Gravity.CENTER);
        tabRow.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        String[] names = {"CROP", "FILTERS", "ADJUST"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = Ui.label(this, names[i], 13, Color.WHITE, 0.25f);
            t.setTypeface(Ui.HEAVY);
            t.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showTab(k); } });
            tabs[i] = t;
            tabRow.addView(t);
        }
        root.addView(tabRow);

        panel = new FrameLayout(this);
        cropPanel = buildCropPanel();
        filterPanel = buildFilterPanel();
        adjustPanel = buildAdjustPanel();
        panel.addView(cropPanel);
        panel.addView(filterPanel);
        panel.addView(adjustPanel);
        root.addView(panel, new LinearLayout.LayoutParams(-1, Ui.dp(this, 150)));

        setContentView(root);
        getWindow().setNavigationBarColor(Ui.BG);
        setWork(src);
        showTab(1);
    }

    // ---------- UI pieces ----------

    private TextView pill(String text, int a, int b) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(Ui.HEAVY);
        t.setTextSize(13);
        t.setLetterSpacing(0.2f);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        t.setBackground(Ui.glass(this, a, b, 23));
        t.setClickable(true);
        Ui.pressFx(t);
        return t;
    }

    private void showTab(int k) {
        cropPanel.setVisibility(k == 0 ? View.VISIBLE : View.GONE);
        filterPanel.setVisibility(k == 1 ? View.VISIBLE : View.GONE);
        adjustPanel.setVisibility(k == 2 ? View.VISIBLE : View.GONE);
        crop.setActive(k == 0);
        int[] col = {Ui.CYAN, Ui.MAGENTA, Ui.LIME};
        for (int i = 0; i < 3; i++) {
            tabs[i].setTextColor(i == k ? col[i] : Color.argb(130, 255, 255, 255));
            GradientDrawable u = new GradientDrawable();
            u.setCornerRadius(Ui.dp(this, 16));
            if (i == k) { u.setColor(Color.argb(30, Color.red(col[i]), Color.green(col[i]), Color.blue(col[i]))); u.setStroke(Ui.dp(this, 1), col[i]); }
            else u.setColor(Color.TRANSPARENT);
            tabs[i].setBackground(u);
        }
    }

    private View buildCropPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        ImageView rl = iconBtn(R.drawable.ic_rotate, false);
        rl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { rotate(-90); } });
        ImageView rr = iconBtn(R.drawable.ic_rotate, true);
        rr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { rotate(90); } });
        row.addView(rl); row.addView(rr);
        final String[] asp = {"FREE", "1:1", "4:5", "16:9"};
        final float[] val = {0f, 1f, 0.8f, 16f / 9f};
        final TextView[] chips = new TextView[asp.length];
        for (int i = 0; i < asp.length; i++) {
            final int k = i;
            TextView c = Ui.label(this, asp[i], 12, Color.WHITE, 0.15f);
            c.setTypeface(Ui.HEAVY);
            c.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
            c.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                crop.setAspect(val[k]);
                for (int j = 0; j < chips.length; j++) styleChip(chips[j], j == k);
            } });
            chips[i] = c;
            styleChip(c, i == 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = Ui.dp(this, 6);
            row.addView(c, lp);
        }
        col.addView(row);
        TextView hint = Ui.label(this, "DRAG CORNERS TO CROP  \u00B7  DRAG INSIDE TO MOVE", 10, Color.argb(120, 255, 255, 255), 0.15f);
        hint.setPadding(0, Ui.dp(this, 14), 0, 0);
        col.addView(hint);
        return col;
    }

    private void styleChip(TextView c, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 16));
        g.setColor(on ? Color.argb(40, 0, 229, 255) : Color.argb(18, 255, 255, 255));
        g.setStroke(Ui.dp(this, 1), on ? Ui.CYAN : Color.argb(60, 255, 255, 255));
        c.setBackground(g);
        c.setTextColor(on ? Ui.CYAN : Color.WHITE);
    }

    private ImageView iconBtn(int res, boolean mirror) {
        ImageView b = new ImageView(this);
        b.setImageResource(res);
        b.setColorFilter(Ui.CYAN);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.argb(30, 0, 229, 255));
        g.setStroke(Ui.dp(this, 1), Color.argb(120, 0, 229, 255));
        b.setBackground(g);
        int p = Ui.dp(this, 10);
        b.setPadding(p, p, p, p);
        if (mirror) b.setScaleX(-1f);
        b.setClickable(true);
        Ui.pressFx(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46));
        lp.leftMargin = Ui.dp(this, 6);
        b.setLayoutParams(lp);
        return b;
    }

    private View buildFilterPanel() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        for (int i = 0; i < FILTERS.length; i++) {
            final int k = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(Ui.dp(this, 5), 0, Ui.dp(this, 5), 0);
            ImageView t = new ImageView(this);
            t.setScaleType(ImageView.ScaleType.CENTER_CROP);
            t.setClipToOutline(true);
            thumbs[i] = t;
            int px = Ui.dp(this, 3);
            t.setPadding(px, px, px, px);
            cell.addView(t, new LinearLayout.LayoutParams(Ui.dp(this, 78), Ui.dp(this, 78)));
            TextView l = Ui.label(this, FILTERS[i], 10, Color.WHITE, 0.15f);
            l.setTypeface(Ui.HEAVY);
            l.setPadding(0, Ui.dp(this, 6), 0, 0);
            cell.addView(l);
            cell.setClickable(true);
            Ui.pressFx(cell);
            cell.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { filter = k; refreshFilterThumbs(); applyColor(); } });
            row.addView(cell);
        }
        hs.addView(row);
        return hs;
    }

    private View buildAdjustPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        col.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        col.addView(slider("BRIGHTNESS", Ui.CYAN, 0));
        col.addView(slider("CONTRAST", Ui.MAGENTA, 1));
        col.addView(slider("SATURATION", Ui.LIME, 2));
        return col;
    }

    private View slider(String name, int color, final int which) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = Ui.label(this, name, 10, Color.argb(190, 255, 255, 255), 0.15f);
        l.setTypeface(Ui.HEAVY);
        l.setGravity(Gravity.START);
        row.addView(l, new LinearLayout.LayoutParams(Ui.dp(this, 96), -2));
        final TextView v = Ui.label(this, "0", 11, color, 0f);
        v.setTypeface(Ui.HEAVY);
        SeekBar sb = new SeekBar(this);
        sb.setMax(200);
        sb.setProgress(100);
        sb.setProgressTintList(ColorStateList.valueOf(color));
        sb.setThumbTintList(ColorStateList.valueOf(color));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(Color.argb(90, 255, 255, 255)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int prog, boolean u) {
                int x = prog - 100;
                if (which == 0) bright = x; else if (which == 1) contrast = x; else sat = x;
                v.setText((x > 0 ? "+" : "") + x);
                applyColor();
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        row.addView(sb, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f));
        row.addView(v, new LinearLayout.LayoutParams(Ui.dp(this, 40), -2));
        return row;
    }

    // ---------- image state ----------

    private void setWork(Bitmap bm) {
        work = bm;
        iv.setImageBitmap(work);
        crop.setImage(work.getWidth(), work.getHeight());
        Bitmap small = Bitmap.createScaledBitmap(work, 200, Math.max(1, 200 * work.getHeight() / work.getWidth()), true);
        for (ImageView t : thumbs) t.setImageBitmap(small);
        refreshFilterThumbs();
        applyColor();
    }

    private void rotate(int deg) {
        rot = (rot + deg + 360) % 360;
        Matrix m = new Matrix();
        m.postRotate(rot);
        Bitmap r = rot == 0 ? src : Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
        if (work != src && work != r) work.recycle();
        setWork(r);
    }

    private void refreshFilterThumbs() {
        for (int i = 0; i < thumbs.length; i++) {
            thumbs[i].setColorFilter(new ColorMatrixColorFilter(filterMatrix(i)));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(this, 14));
            g.setColor(Color.BLACK);
            g.setStroke(Ui.dp(this, i == filter ? 3 : 1), i == filter ? Ui.MAGENTA : Color.argb(60, 255, 255, 255));
            thumbs[i].setBackground(g);
        }
    }

    static ColorMatrix filterMatrix(int f) {
        ColorMatrix m = new ColorMatrix();
        switch (f) {
            case 1: m.setSaturation(0f); m.postConcat(contrastMatrix(1.15f)); break;
            case 2: m.setSaturation(1.6f); m.postConcat(contrastMatrix(1.12f)); break;
            case 3: m.set(new float[]{1.10f,0,0,0,12, 0,1.02f,0,0,4, 0,0,0.85f,0,-6, 0,0,0,1,0}); break;
            case 4: m.set(new float[]{0.88f,0,0,0,-6, 0,1.0f,0,0,2, 0,0,1.14f,0,12, 0,0,0,1,0}); break;
            case 5: m.setSaturation(0.7f); m.postConcat(new ColorMatrix(new float[]{0.80f,0,0,0,38, 0,0.80f,0,0,36, 0,0,0.80f,0,42, 0,0,0,1,0})); break;
            case 6: m.setSaturation(1.45f);
                    m.postConcat(new ColorMatrix(new float[]{1.10f,0,0,0,8, 0,0.90f,0,0,0, 0,0,1.18f,0,14, 0,0,0,1,0}));
                    m.postConcat(contrastMatrix(1.1f)); break;
            default: break;
        }
        return m;
    }

    static ColorMatrix contrastMatrix(float c) {
        float t = 128f * (1f - c);
        return new ColorMatrix(new float[]{c,0,0,0,t, 0,c,0,0,t, 0,0,c,0,t, 0,0,0,1,0});
    }

    private ColorMatrix fullMatrix() {
        ColorMatrix m = filterMatrix(filter);
        ColorMatrix s = new ColorMatrix();
        s.setSaturation(1f + sat / 100f);
        m.postConcat(s);
        m.postConcat(contrastMatrix(1f + contrast / 100f));
        float br = bright * 0.9f;
        m.postConcat(new ColorMatrix(new float[]{1,0,0,0,br, 0,1,0,0,br, 0,0,1,0,br, 0,0,0,1,0}));
        return m;
    }

    private void applyColor() { iv.setColorFilter(new ColorMatrixColorFilter(fullMatrix())); }

    // ---------- save ----------

    private void save() {
        if (saving) return;
        saving = true;
        saveBtn.setText("SAVING\u2026");
        final RectF r = crop.getCrop();
        final ColorMatrix cm = fullMatrix();
        final Bitmap base = work;
        new Thread(new Runnable() { public void run() {
            Uri out = null;
            try {
                int x = Math.max(0, Math.round(r.left)), y = Math.max(0, Math.round(r.top));
                int w = Math.min(base.getWidth() - x, Math.round(r.width()));
                int h = Math.min(base.getHeight() - y, Math.round(r.height()));
                Bitmap res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(res);
                Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                p.setColorFilter(new ColorMatrixColorFilter(cm));
                c.drawBitmap(base, -x, -y, p);

                String name = "MICAMERA_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg";
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Micamera");
                v.put(MediaStore.Images.Media.IS_PENDING, 1);
                ContentResolver cr = getContentResolver();
                out = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                OutputStream os = cr.openOutputStream(out);
                res.compress(Bitmap.CompressFormat.JPEG, 94, os);
                os.close();
                res.recycle();
                v.clear();
                v.put(MediaStore.Images.Media.IS_PENDING, 0);
                cr.update(out, v, null, null);
            } catch (Exception e) {
                if (out != null) try { getContentResolver().delete(out, null, null); } catch (Exception ignored) { }
                out = null;
            }
            final Uri done = out;
            runOnUiThread(new Runnable() { public void run() {
                saving = false;
                if (done == null) { saveBtn.setText("SAVE COPY"); Toast.makeText(EditorActivity.this, "Save failed", Toast.LENGTH_SHORT).show(); return; }
                Toast.makeText(EditorActivity.this, "Saved to Pictures/Micamera", Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK, new android.content.Intent().setData(done));
                finish();
            } });
        } }).start();
    }

    // ---------- crop overlay ----------

    /** Crop rectangle in image-pixel space, drawn over a FIT_CENTER ImageView. */
    static class CropView extends View {
        private int iw = 1, ih = 1;
        private final RectF crop = new RectF();
        private float aspect = 0f;
        private boolean active = false;
        private int mode = -1;        // 0..3 corner, 4 move
        private float lastX, lastY;
        private final Paint dim = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG),
                grid = new Paint(Paint.ANTI_ALIAS_FLAG), handle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;

        CropView(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            dim.setColor(Color.argb(150, 0, 0, 0));
            line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(2 * d); line.setColor(Ui.CYAN);
            line.setShadowLayer(6 * d, 0, 0, Ui.CYAN);
            grid.setStyle(Paint.Style.STROKE); grid.setStrokeWidth(1 * d); grid.setColor(Color.argb(90, 255, 255, 255));
            handle.setStyle(Paint.Style.STROKE); handle.setStrokeWidth(4 * d); handle.setColor(Ui.MAGENTA);
            handle.setStrokeCap(Paint.Cap.ROUND);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void setImage(int w, int h) { iw = w; ih = h; resetCrop(); }
        void setActive(boolean a) { active = a; invalidate(); }
        RectF getCrop() { return new RectF(crop); }

        void setAspect(float a) { aspect = a; resetCrop(); }

        private void resetCrop() {
            if (aspect <= 0) crop.set(0, 0, iw, ih);
            else {
                float w = iw, h = iw / aspect;
                if (h > ih) { h = ih; w = ih * aspect; }
                crop.set((iw - w) / 2, (ih - h) / 2, (iw + w) / 2, (ih + h) / 2);
            }
            invalidate();
        }

        private float scale() { return Math.min(getWidth() / (float) iw, getHeight() / (float) ih); }
        private float ox() { return (getWidth() - iw * scale()) / 2; }
        private float oy() { return (getHeight() - ih * scale()) / 2; }
        private RectF screenRect() {
            float s = scale();
            return new RectF(ox() + crop.left * s, oy() + crop.top * s, ox() + crop.right * s, oy() + crop.bottom * s);
        }

        @Override protected void onDraw(Canvas c) {
            if (!active) return;
            RectF r = screenRect();
            Path p = new Path();
            p.setFillType(Path.FillType.EVEN_ODD);
            p.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            p.addRect(r, Path.Direction.CW);
            c.drawPath(p, dim);
            for (int i = 1; i < 3; i++) {
                float x = r.left + r.width() * i / 3f, y = r.top + r.height() * i / 3f;
                c.drawLine(x, r.top, x, r.bottom, grid);
                c.drawLine(r.left, y, r.right, y, grid);
            }
            c.drawRect(r, line);
            float L = 18 * d;
            float[][] cs = {{r.left, r.top, 1, 1}, {r.right, r.top, -1, 1}, {r.left, r.bottom, 1, -1}, {r.right, r.bottom, -1, -1}};
            for (float[] k : cs) {
                c.drawLine(k[0], k[1], k[0] + L * k[2], k[1], handle);
                c.drawLine(k[0], k[1], k[0], k[1] + L * k[3], handle);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!active) return false;
            float x = e.getX(), y = e.getY();
            RectF r = screenRect();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    float[][] cs = {{r.left, r.top}, {r.right, r.top}, {r.left, r.bottom}, {r.right, r.bottom}};
                    mode = -1;
                    float best = 36 * d;
                    for (int i = 0; i < 4; i++) {
                        float dist = (float) Math.hypot(x - cs[i][0], y - cs[i][1]);
                        if (dist < best) { best = dist; mode = i; }
                    }
                    if (mode < 0 && r.contains(x, y)) mode = 4;
                    lastX = x; lastY = y;
                    return mode >= 0;
                case MotionEvent.ACTION_MOVE:
                    float s = scale();
                    if (mode == 4) {
                        float dx = (x - lastX) / s, dy = (y - lastY) / s;
                        dx = Math.max(-crop.left, Math.min(iw - crop.right, dx));
                        dy = Math.max(-crop.top, Math.min(ih - crop.bottom, dy));
                        crop.offset(dx, dy);
                    } else if (mode >= 0) {
                        float px = Math.max(0, Math.min(iw, (x - ox()) / s));
                        float py = Math.max(0, Math.min(ih, (y - oy()) / s));
                        float fx = (mode == 0 || mode == 2) ? crop.right : crop.left;
                        float fy = (mode == 0 || mode == 1) ? crop.bottom : crop.top;
                        float minSz = Math.max(64, Math.min(iw, ih) * 0.08f);
                        float w = Math.max(minSz, Math.abs(px - fx)), h = Math.max(minSz, Math.abs(py - fy));
                        if (aspect > 0) { if (w / h > aspect) w = h * aspect; else h = w / aspect; }
                        float sx = (mode == 0 || mode == 2) ? -1 : 1, sy = (mode == 0 || mode == 1) ? -1 : 1;
                        // keep inside image
                        float maxW = sx < 0 ? fx : iw - fx, maxH = sy < 0 ? fy : ih - fy;
                        if (w > maxW) { w = maxW; if (aspect > 0) h = w / aspect; }
                        if (h > maxH) { h = maxH; if (aspect > 0) w = h * aspect; }
                        float l = sx < 0 ? fx - w : fx, t = sy < 0 ? fy - h : fy;
                        crop.set(l, t, l + w, t + h);
                    }
                    lastX = x; lastY = y;
                    invalidate();
                    return true;
                default:
                    mode = -1;
                    return true;
            }
        }
    }
}
