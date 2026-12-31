package com.saucierconsulting.micamera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Grid of every photo and video, with multi-select delete. Tapping one opens ViewerActivity. */
public class GalleryActivity extends Activity {
    private static final int COLUMNS = 3;

    private final List<ViewerActivity.Item> items = new ArrayList<ViewerActivity.Item>();
    private final LinkedHashSet<ViewerActivity.Item> selected = new LinkedHashSet<ViewerActivity.Item>();
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final LruCache<Uri, Bitmap> cache =
        new LruCache<Uri, Bitmap>((int) Math.min(32L << 20, Runtime.getRuntime().maxMemory() / 8)) {
            @Override protected int sizeOf(Uri k, Bitmap b) { return b.getByteCount(); }
        };
    private boolean selecting = false, deleting = false;
    private int loadGen = 0;
    private int thumbPx;

    private TextView title, selectBtn, allBtn, deleteBtn, empty;
    private LinearLayout actions;
    private final Grid adapter = new Grid();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        thumbPx = getResources().getDisplayMetrics().widthPixels / COLUMNS;

        FrameLayout frame = new FrameLayout(this);
        frame.addView(new Ui.GlowBackground(this), new FrameLayout.LayoutParams(-1, -1));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_close);
        close.setContentDescription("Close");
        GradientDrawable circ = new GradientDrawable();
        circ.setShape(GradientDrawable.OVAL);
        circ.setColor(Color.argb(110, 0, 0, 0));
        circ.setStroke(Ui.dp(this, 1), Color.argb(90, 255, 255, 255));
        close.setBackground(circ);
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        Ui.pressFx(close);
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { onBackPressed(); } });
        top.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        title = Ui.label(this, "MY PHOTOS", 16, Color.WHITE, 0.12f);
        title.setTypeface(Ui.HEAVY);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        selectBtn = pill("SELECT", Ui.CYAN, Ui.LIME);
        selectBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { setSelecting(!selecting); } });
        top.addView(selectBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 48)));
        root.addView(top);

        FrameLayout body = new FrameLayout(this);
        GridView grid = new GridView(this);
        grid.setNumColumns(COLUMNS);
        int gap = Ui.dp(this, 3);
        grid.setHorizontalSpacing(gap);
        grid.setVerticalSpacing(gap);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (deleting) return;
                ViewerActivity.Item it = items.get(pos);
                if (selecting) toggle(it);
                else startActivity(new Intent(GalleryActivity.this, ViewerActivity.class).setData(it.uri));
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                if (deleting) return true;
                selecting = true;
                toggle(items.get(pos));
                return true;
            }
        });
        body.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        empty = Ui.gradientText(this, "NO SHOTS YET", 34, Ui.CYAN, Ui.MAGENTA);
        empty.setVisibility(View.GONE);
        body.addView(empty, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        actions = new LinearLayout(this);
        actions.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 14));
        allBtn = pill("SELECT ALL", Ui.CYAN, Ui.LIME);
        allBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (deleting) return;
            if (selected.size() == items.size()) selected.clear(); else selected.addAll(items);
            refresh();
        } });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f);
        al.rightMargin = Ui.dp(this, 12);
        actions.addView(allBtn, al);
        deleteBtn = pill("DELETE", Ui.MAGENTA, Color.rgb(255, 80, 80));
        deleteBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { confirmDelete(); } });
        actions.addView(deleteBtn, new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f));
        root.addView(actions);

        setContentView(frame);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        refresh();
    }

    private TextView pill(String s, int a, int b) {
        TextView t = Ui.label(this, s, 13, Color.WHITE, 0.1f);
        t.setTypeface(Ui.HEAVY);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        t.setBackground(Ui.glass(this, a, b, 24));
        Ui.pressFx(t);
        return t;
    }

    @Override protected void onResume() { super.onResume(); if (!deleting) reload(); }
    @Override protected void onDestroy() { super.onDestroy(); pool.shutdownNow(); }

    @Override public void onBackPressed() {
        if (deleting) return;
        if (selecting) setSelecting(false); else super.onBackPressed();
    }

    private void setSelecting(boolean on) {
        if (deleting || (on && items.isEmpty())) return;
        selecting = on;
        selected.clear();
        refresh();
    }

    private void toggle(ViewerActivity.Item it) {
        if (!selected.remove(it)) selected.add(it);
        refresh();
    }

    private void refresh() {
        int n = selected.size();
        title.setText(deleting ? "DELETING\u2026" : selecting ? n + " SELECTED" : "MY PHOTOS");
        selectBtn.setText(selecting ? "CANCEL" : "SELECT");
        selectBtn.setVisibility(items.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        actions.setVisibility(selecting ? View.VISIBLE : View.GONE);
        allBtn.setText(!items.isEmpty() && n == items.size() ? "SELECT NONE" : "SELECT ALL");
        deleteBtn.setText(n == 0 ? "DELETE" : "DELETE " + n);
        deleteBtn.setEnabled(n > 0 && !deleting);
        allBtn.setEnabled(!deleting);
        selectBtn.setEnabled(!deleting);
        deleteBtn.setTextColor(Color.argb(n > 0 && !deleting ? 255 : 90, 255, 255, 255));
        adapter.notifyDataSetChanged();
    }

    private void reload() {
        final int my = ++loadGen;
        final ContentResolver cr = getApplicationContext().getContentResolver();
        new Thread(new Runnable() { public void run() {
            final List<ViewerActivity.Item> fresh = ViewerActivity.loadItems(cr);
            runOnUiThread(new Runnable() { public void run() {
                if (my != loadGen || deleting || isDestroyed()) return;
                items.clear();
                items.addAll(fresh);
                selected.retainAll(new java.util.HashSet<ViewerActivity.Item>(fresh));
                if (items.isEmpty()) selecting = false;
                empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                refresh();
            } });
        } }).start();
    }

    private static String count(int n) { return n + (n == 1 ? " item" : " items"); }

    private void confirmDelete() {
        if (deleting || selected.isEmpty()) return;
        // Snapshot: exactly what the dialog counts is what gets deleted.
        final List<ViewerActivity.Item> doomed = new ArrayList<ViewerActivity.Item>(selected);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Delete " + count(doomed.size()) + "?")
            .setMessage("This can't be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { delete(doomed); }
            }).show();
    }

    private void delete(final List<ViewerActivity.Item> doomed) {
        if (deleting) return;
        deleting = true;
        loadGen++;                      // drop any list load already in flight
        refresh();
        final Context app = getApplicationContext();
        new Thread(new Runnable() { public void run() {
            int bad = 0;
            for (ViewerActivity.Item it : doomed) if (!deleteOne(app, it.uri)) bad++;
            final int failed = bad;
            runOnUiThread(new Runnable() { public void run() {
                deleting = false;
                if (isFinishing() || isDestroyed()) return;
                selected.clear();
                selecting = false;
                refresh();
                reload();
                if (failed > 0) new AlertDialog.Builder(GalleryActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Not everything was deleted")
                    .setMessage(count(doomed.size() - failed) + " deleted. " + count(failed) + " could not be deleted.")
                    .setPositiveButton("OK", null).show();
            } });
        } }).start();
    }

    /** True only if the file is gone too: MediaStore can drop its row while the file stays on disk. */
    @SuppressWarnings("deprecation")
    private static boolean deleteOne(Context app, Uri uri) {
        ContentResolver cr = app.getContentResolver();
        String path = null;
        Cursor c = null;
        try {
            c = cr.query(uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
            if (c != null && c.moveToFirst()) path = c.getString(0);
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        int rows;
        try { rows = cr.delete(uri, null, null); }
        catch (Exception e) { return false; }
        if (path == null) return rows > 0;
        File f = new File(path);
        if (!f.exists()) return rows > 0;
        if (rows > 0 && f.delete()) return true;
        MediaScannerConnection.scanFile(app, new String[]{path}, null, null);   // put it back in the list
        return false;
    }

    private static final class Cell extends FrameLayout {
        final ImageView img, check;
        final TextView video;
        final View ring;
        Uri bound;

        Cell(Context c) {
            super(c);
            setBackgroundColor(Color.rgb(20, 20, 30));
            img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(img, new LayoutParams(-1, -1));
            video = Ui.label(c, "\u25B6 VIDEO", 9, Color.BLACK, 0.1f);
            video.setTypeface(Ui.HEAVY);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.CYAN, Ui.LIME});
            bg.setCornerRadius(Ui.dp(c, 8));
            video.setBackground(bg);
            video.setPadding(Ui.dp(c, 7), Ui.dp(c, 2), Ui.dp(c, 7), Ui.dp(c, 2));
            LayoutParams vl = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            vl.leftMargin = vl.bottomMargin = Ui.dp(c, 6);
            addView(video, vl);
            ring = new View(c);
            GradientDrawable r = new GradientDrawable();
            r.setColor(Color.argb(90, 255, 43, 214));
            r.setStroke(Ui.dp(c, 4), Ui.MAGENTA);
            ring.setBackground(r);
            addView(ring, new LayoutParams(-1, -1));
            check = new ImageView(c);
            LayoutParams kl = new LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28), Gravity.TOP | Gravity.END);
            kl.topMargin = kl.rightMargin = Ui.dp(c, 6);
            int p = Ui.dp(c, 4);
            check.setPadding(p, p, p, p);
            addView(check, kl);
        }

        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY));
        }

        void mark(boolean selecting, boolean on) {
            ring.setVisibility(on ? VISIBLE : GONE);
            check.setVisibility(selecting ? VISIBLE : GONE);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(on ? Ui.MAGENTA : Color.argb(120, 0, 0, 0));
            dot.setStroke(Ui.dp(getContext(), 2), Color.WHITE);
            check.setBackground(dot);
            if (on) check.setImageResource(R.drawable.ic_check); else check.setImageDrawable(null);
        }
    }

    private final class Grid extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int p) { return items.get(p); }
        @Override public long getItemId(int p) { return items.get(p).id; }

        @Override public View getView(int pos, View reuse, ViewGroup parent) {
            Cell cell = reuse instanceof Cell ? (Cell) reuse : new Cell(GalleryActivity.this);
            ViewerActivity.Item it = items.get(pos);
            boolean on = selected.contains(it);
            cell.video.setVisibility(it.video ? View.VISIBLE : View.GONE);
            cell.mark(selecting, on);
            cell.setContentDescription((it.video ? "Video " : "Photo ") + (pos + 1) + (on ? ", selected" : ""));
            if (!it.uri.equals(cell.bound)) {
                cell.bound = it.uri;
                Bitmap hit = cache.get(it.uri);
                cell.img.setImageBitmap(hit);
                if (hit == null) loadThumb(cell, it.uri);
            }
            return cell;
        }
    }

    private void loadThumb(final Cell cell, final Uri uri) {
        if (pool.isShutdown()) return;
        pool.execute(new Runnable() { public void run() {
            final boolean[] wanted = {true};
            if (cache.get(uri) == null) {
                // Reading bound off the UI thread is only a hint to skip work; the UI thread re-checks below.
                wanted[0] = uri.equals(cell.bound);
                if (wanted[0]) try {
                    Bitmap bm = getContentResolver().loadThumbnail(uri, new Size(thumbPx, thumbPx), null);
                    if (bm != null) cache.put(uri, bm);
                } catch (Throwable ignored) { }   // unreadable file or low memory: keep the placeholder
            }
            final Bitmap bm = cache.get(uri);
            runOnUiThread(new Runnable() { public void run() {
                if (isDestroyed() || !uri.equals(cell.bound)) return;   // recycled for another item
                if (bm != null) cell.img.setImageBitmap(bm);
                else if (!wanted[0]) loadThumb(cell, uri);              // scrolled away and back meanwhile
            } });
        } });
    }
}
