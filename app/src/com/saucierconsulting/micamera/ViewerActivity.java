package com.saucierconsulting.micamera;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.MediaStore;
import android.util.Size;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** Full-bleed photo + video gallery. Built-in playback, so nothing ever leaves the lock. */
public class ViewerActivity extends Activity {
    static final String EXTRA_SEND_MODE = "send_mode";

    static final class Item {
        final Uri uri; final boolean video; final long date; final long id;
        Item(Uri u, boolean v, long d, long i) { uri = u; video = v; date = d; id = i; }
        @Override public boolean equals(Object o) { return o instanceof Item && ((Item) o).uri.equals(uri); }
        @Override public int hashCode() { return uri.hashCode(); }
    }

    private final List<Item> items = new ArrayList<Item>();
    private final LinkedHashSet<Item> selected = new LinkedHashSet<Item>();
    private int idx = 0;
    private int gen = 0;

    private ImageView iv, editBtn, bigPlay, playPause;
    private VideoView vv;
    private TextView label, empty, sendBtn, hint, badge, time;
    private SeekBar scrub;
    private LinearLayout controls;
    private GestureDetector gd;
    private final Handler h = new Handler();
    private boolean videoPrepared = false, userScrubbing = false;
    private static final float[] SPEEDS = {1f, 0.5f, 0.25f};
    private static final String[] SPEED_LABELS = {"1\u00D7", "\u00BD\u00D7", "\u00BC\u00D7"};
    private int speedIdx = 0;
    private TextView speedChip;
    private MediaPlayer player;
    private boolean sendEnabled;

    private final Runnable tick = new Runnable() { public void run() {
        if (videoPrepared && !userScrubbing) {
            int d = Math.max(1, vv.getDuration()), pos = vv.getCurrentPosition();
            scrub.setMax(d);
            scrub.setProgress(pos);
            time.setText(fmt(pos) + " / " + fmt(d));
        }
        h.postDelayed(this, 200);
    } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sendEnabled = Kiosk.localSendInstalled(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        vv = new VideoView(this);
        vv.setVisibility(View.GONE);
        root.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(iv, new FrameLayout.LayoutParams(-1, -1));

        // gesture layer above media
        View touch = new View(this);
        root.addView(touch, new FrameLayout.LayoutParams(-1, -1));

        View fade = new View(this);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{Color.argb(190, 0, 0, 0), Color.TRANSPARENT}));
        root.addView(fade, new FrameLayout.LayoutParams(-1, Ui.dp(this, 200), Gravity.BOTTOM));

        bigPlay = new ImageView(this);
        bigPlay.setImageResource(R.drawable.ic_play);
        bigPlay.setColorFilter(Color.WHITE);
        bigPlay.setBackground(Ui.glass(this, Ui.CYAN, Ui.MAGENTA, 44));
        bigPlay.setElevation(Ui.dp(this, 12));
        bigPlay.setOutlineSpotShadowColor(Ui.MAGENTA);
        int bp = Ui.dp(this, 22);
        bigPlay.setPadding(bp, bp, bp, bp);
        bigPlay.setClickable(true);
        Ui.pressFx(bigPlay);
        bigPlay.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { togglePlay(); } });
        root.addView(bigPlay, new FrameLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 88), Gravity.CENTER));

        // video controls: play/pause + neon scrub bar + time
        controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 14), 0);
        controls.setBackground(Ui.glass(this, Ui.CYAN, Ui.MAGENTA, 26));
        playPause = new ImageView(this);
        playPause.setImageResource(R.drawable.ic_play);
        playPause.setColorFilter(Ui.CYAN);
        int pp = Ui.dp(this, 10);
        playPause.setPadding(pp, pp, pp, pp);
        playPause.setClickable(true);
        Ui.pressFx(playPause);
        playPause.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { togglePlay(); } });
        controls.addView(playPause, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        scrub = new SeekBar(this);
        scrub.setProgressTintList(ColorStateList.valueOf(Ui.MAGENTA));
        scrub.setThumbTintList(ColorStateList.valueOf(Ui.CYAN));
        scrub.setProgressBackgroundTintList(ColorStateList.valueOf(Color.argb(90, 255, 255, 255)));
        scrub.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser && videoPrepared) { vv.seekTo(p); time.setText(fmt(p) + " / " + fmt(vv.getDuration())); }
            }
            public void onStartTrackingTouch(SeekBar s) { userScrubbing = true; }
            public void onStopTrackingTouch(SeekBar s) { userScrubbing = false; }
        });
        controls.addView(scrub, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f));
        speedChip = new TextView(this);
        speedChip.setText(SPEED_LABELS[0]);
        speedChip.setTextColor(Ui.LIME);
        speedChip.setTextSize(12);
        speedChip.setTypeface(Ui.HEAVY);
        speedChip.setGravity(Gravity.CENTER);
        GradientDrawable sc = new GradientDrawable();
        sc.setCornerRadius(Ui.dp(this, 14));
        sc.setColor(Color.argb(40, 182, 255, 59));
        sc.setStroke(Ui.dp(this, 1), Ui.LIME);
        speedChip.setBackground(sc);
        speedChip.setClickable(true);
        Ui.pressFx(speedChip);
        speedChip.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            speedIdx = (speedIdx + 1) % SPEEDS.length;
            speedChip.setText(SPEED_LABELS[speedIdx]);
            applySpeed();
        } });
        LinearLayout.LayoutParams scl = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 28));
        scl.rightMargin = Ui.dp(this, 8);
        controls.addView(speedChip, scl);
        time = new TextView(this);
        time.setTextColor(Color.WHITE);
        time.setTextSize(11);
        time.setTypeface(Ui.HEAVY);
        time.setLetterSpacing(0.1f);
        controls.addView(time);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-1, Ui.dp(this, 58), Gravity.BOTTOM);
        clp.leftMargin = clp.rightMargin = Ui.dp(this, 18);
        clp.bottomMargin = Ui.dp(this, 84);
        root.addView(controls, clp);

        label = new TextView(this);
        label.setTextColor(Color.WHITE);
        label.setTextSize(13);
        label.setTypeface(Ui.HEAVY);
        label.setLetterSpacing(0.25f);
        label.setGravity(Gravity.CENTER);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(Ui.dp(this, 20));
        pill.setColor(Color.argb(120, 10, 10, 16));
        pill.setStroke(Ui.dp(this, 1), Color.argb(140, 0, 229, 255));
        label.setBackground(pill);
        label.setPadding(Ui.dp(this, 18), Ui.dp(this, 9), Ui.dp(this, 18), Ui.dp(this, 9));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Ui.dp(this, 28);
        root.addView(label, lp);

        // VIDEO badge
        badge = new TextView(this);
        badge.setText("\u25B6 VIDEO");
        badge.setTextColor(Color.BLACK);
        badge.setTextSize(11);
        badge.setTypeface(Ui.HEAVY);
        badge.setLetterSpacing(0.2f);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.CYAN, Ui.LIME});
        bg.setCornerRadius(Ui.dp(this, 12));
        badge.setBackground(bg);
        badge.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        FrameLayout.LayoutParams bdl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bdl.topMargin = Ui.dp(this, 84);
        root.addView(badge, bdl);

        empty = Ui.gradientText(this, "NO SHOTS YET", 34, Ui.CYAN, Ui.MAGENTA);
        empty.setVisibility(View.GONE);
        root.addView(empty, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_close);
        GradientDrawable circ = new GradientDrawable();
        circ.setShape(GradientDrawable.OVAL);
        circ.setColor(Color.argb(110, 0, 0, 0));
        circ.setStroke(Ui.dp(this, 1), Color.argb(90, 255, 255, 255));
        back.setBackground(circ);
        int cp = Ui.dp(this, 12);
        back.setPadding(cp, cp, cp, cp);
        back.setClickable(true);
        Ui.pressFx(back);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48), Gravity.TOP | Gravity.END);
        blp.topMargin = Ui.dp(this, 20); blp.rightMargin = Ui.dp(this, 20);
        root.addView(back, blp);

        editBtn = new ImageView(this);
        editBtn.setImageResource(R.drawable.ic_edit);
        editBtn.setColorFilter(Ui.CYAN);
        editBtn.setBackground(Ui.glass(this, Ui.CYAN, Ui.MAGENTA, 24));
        int ep = Ui.dp(this, 12);
        editBtn.setPadding(ep, ep, ep, ep);
        editBtn.setClickable(true);
        Ui.pressFx(editBtn);
        editBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (items.isEmpty() || items.get(idx).video) return;
            startActivityForResult(new Intent(ViewerActivity.this, EditorActivity.class).setData(items.get(idx).uri), 7);
        } });
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        elp.topMargin = Ui.dp(this, 20);
        root.addView(editBtn, elp);

        sendBtn = new TextView(this);
        sendBtn.setTypeface(Ui.HEAVY);
        sendBtn.setTextSize(15);
        sendBtn.setLetterSpacing(0.2f);
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_send, 0, 0, 0);
        sendBtn.setCompoundDrawablePadding(Ui.dp(this, 8));
        sendBtn.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 20), 0);
        sendBtn.setBackground(Ui.glass(this, Ui.MAGENTA, Ui.LIME, 24));
        sendBtn.setClickable(true);
        Ui.pressFx(sendBtn);
        sendBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { send(); } });
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, Ui.dp(this, 48), Gravity.TOP | Gravity.START);
        slp.topMargin = Ui.dp(this, 20); slp.leftMargin = Ui.dp(this, 20);
        root.addView(sendBtn, slp);

        hint = Ui.label(this, "HOLD A PHOTO OR VIDEO TO SELECT MORE", 11, Ui.LIME, 0.2f);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        hlp.topMargin = Ui.dp(this, 124);
        root.addView(hint, hlp);
        hint.setVisibility(sendEnabled && getIntent().getBooleanExtra(EXTRA_SEND_MODE, false) ? View.VISIBLE : View.GONE);

        setContentView(root);

        gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (Math.abs(vx) < Math.abs(vy)) return false;
                step(vx < 0 ? 1 : -1);
                return true;
            }
            @Override public void onLongPress(MotionEvent e) { if (sendEnabled) toggleSelect(); }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (!items.isEmpty() && items.get(idx).video) togglePlay();
                else step(e.getX() > iv.getWidth() / 2f ? 1 : -1);
                return true;
            }
        });
        touch.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) { return gd.onTouchEvent(e); }
        });

        vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            public void onPrepared(MediaPlayer mp) {
                videoPrepared = true;
                player = mp;
                if (speedIdx != 0) try { mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(SPEEDS[speedIdx])); } catch (Exception ignored) { }
                scrub.setMax(Math.max(1, mp.getDuration()));
                time.setText(fmt(0) + " / " + fmt(mp.getDuration()));
            }
        });
        vv.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            public void onCompletion(MediaPlayer mp) { setPlayingUi(false); bigPlay.setVisibility(View.VISIBLE); }
        });
        vv.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            public boolean onError(MediaPlayer mp, int what, int extra) {
                Toast.makeText(ViewerActivity.this, "Can't play this video", Toast.LENGTH_SHORT).show();
                setPlayingUi(false);
                return true;
            }
        });

        loadList();
        Uri data = getIntent() != null ? getIntent().getData() : null;
        if (data != null) {
            int found = -1;
            try {
                long id = ContentUris.parseId(data);
                for (int i = 0; i < items.size(); i++) if (items.get(i).id == id) { found = i; break; }
            } catch (Exception ignored) { }
            if (found >= 0) idx = found;
            else {
                String t = getIntent().getType();
                if (t == null) try { t = getContentResolver().getType(data); } catch (Exception ignored) { }
                items.add(0, new Item(data, t != null && t.startsWith("video"), 0, -1));
                idx = 0;
            }
        }
        show();
        h.post(tick);
    }

    @Override protected void onPause() { super.onPause(); if (vv.isPlaying()) { vv.pause(); setPlayingUi(false); } }
    @Override protected void onDestroy() { super.onDestroy(); h.removeCallbacksAndMessages(null); vv.stopPlayback(); }

    private void loadList() { items.addAll(loadItems(getContentResolver())); }

    /** Every photo and video, newest first. Shared with GalleryActivity. */
    static List<Item> loadItems(ContentResolver cr) {
        List<Item> items = new ArrayList<Item>();
        query(cr, items, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false);
        query(cr, items, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true);
        Collections.sort(items, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                if (a.date != b.date) return a.date > b.date ? -1 : 1;
                return a.id > b.id ? -1 : (a.id < b.id ? 1 : 0);
            }
        });
        return items;
    }

    private static void query(ContentResolver cr, List<Item> items, Uri base, boolean video) {
        Cursor c = null;
        try {
            c = cr.query(base, new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED},
                    null, null, null);
            while (c != null && c.moveToNext()) {
                long id = c.getLong(0);
                items.add(new Item(ContentUris.withAppendedId(base, id), video, c.getLong(1), id));
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
    }

    private void step(int d) {
        if (items.isEmpty()) return;
        int n = Math.max(0, Math.min(items.size() - 1, idx + d));
        if (n == idx) return;
        idx = n;
        show();
    }

    private void stopVideo() {
        videoPrepared = false;
        player = null;
        vv.stopPlayback();
        vv.setVisibility(View.GONE);
        setPlayingUi(false);
    }

    private void togglePlay() {
        if (items.isEmpty() || !items.get(idx).video) return;
        if (vv.getVisibility() != View.VISIBLE) {
            vv.setVisibility(View.VISIBLE);
            vv.setVideoURI(items.get(idx).uri);
        }
        if (vv.isPlaying()) { vv.pause(); setPlayingUi(false); bigPlay.setVisibility(View.VISIBLE); }
        else {
            vv.start();
            setPlayingUi(true);
            bigPlay.setVisibility(View.GONE);
            iv.animate().alpha(0f).setDuration(250).start();
        }
    }

    private void setPlayingUi(boolean playing) {
        playPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        vv.setKeepScreenOn(playing);          // don't let the screen sleep mid-video
    }

    /** Slow-motion style playback: 1x, 1/2x, 1/4x (the camera itself records at 30 fps max). */
    private void applySpeed() {
        if (player == null || !videoPrepared) return;
        boolean was = vv.isPlaying();
        try { player.setPlaybackParams(player.getPlaybackParams().setSpeed(SPEEDS[speedIdx])); } catch (Exception ignored) { }
        if (!was) { try { player.pause(); } catch (Exception ignored) { } }
    }

    private void show() {
        stopVideo();
        if (items.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            label.setText("GO TAKE SOME");
            sendBtn.setVisibility(View.GONE); editBtn.setVisibility(View.GONE);
            badge.setVisibility(View.GONE); bigPlay.setVisibility(View.GONE); controls.setVisibility(View.GONE);
            return;
        }
        empty.setVisibility(View.GONE);
        final Item it = items.get(idx);
        label.setText(String.format(Locale.US, "%02d / %02d", idx + 1, items.size()) + (selected.contains(it) ? "  \u2713" : ""));
        sendBtn.setVisibility(sendEnabled ? View.VISIBLE : View.GONE);
        sendBtn.setText(selected.isEmpty() ? "SEND" : "SEND " + selected.size());
        editBtn.setVisibility(it.video ? View.GONE : View.VISIBLE);
        badge.setVisibility(it.video ? View.VISIBLE : View.GONE);
        bigPlay.setVisibility(it.video ? View.VISIBLE : View.GONE);
        controls.setVisibility(it.video ? View.VISIBLE : View.GONE);
        if (it.video) { scrub.setProgress(0); time.setText("--:--"); }
        iv.animate().cancel();
        final int my = ++gen;
        new Thread(new Runnable() { public void run() {
            Bitmap bm = null;
            try {
                if (it.video) bm = getContentResolver().loadThumbnail(it.uri, new Size(1280, 1280), null);
                else bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), it.uri),
                    new ImageDecoder.OnHeaderDecodedListener() {
                        public void onHeaderDecoded(ImageDecoder dec, ImageDecoder.ImageInfo info, ImageDecoder.Source s) {
                            int m = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                            dec.setTargetSampleSize(Math.max(1, m / 1600));
                        }
                    });
            } catch (Exception ignored) { }
            final Bitmap fb = bm;
            runOnUiThread(new Runnable() { public void run() {
                if (my != gen) return;
                iv.setAlpha(0f); iv.setImageBitmap(fb); iv.animate().alpha(1f).setDuration(180).start();
            } });
        } }).start();
    }

    private void toggleSelect() {
        if (items.isEmpty()) return;
        Item it = items.get(idx);
        if (!selected.remove(it)) selected.add(it);
        iv.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).withEndAction(new Runnable() { public void run() {
            iv.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
        } }).start();
        label.setText(String.format(Locale.US, "%02d / %02d", idx + 1, items.size()) + (selected.contains(it) ? "  \u2713" : ""));
        sendBtn.setText(selected.isEmpty() ? "SEND" : "SEND " + selected.size());
    }

    /** Hand the current (or selected) photos/videos straight to LocalSend's send flow. */
    private void send() {
        if (items.isEmpty()) return;
        List<Item> list = new ArrayList<Item>(selected.isEmpty() ? Collections.singletonList(items.get(idx)) : selected);
        boolean anyVideo = false, anyImage = false;
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (Item it : list) { uris.add(it.uri); if (it.video) anyVideo = true; else anyImage = true; }
        Intent i;
        if (uris.size() == 1) i = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.get(0));
        else i = new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        ClipData cd = ClipData.newRawUri("media", uris.get(0));
        for (int k = 1; k < uris.size(); k++) cd.addItem(new ClipData.Item(uris.get(k)));
        i.setClipData(cd);
        i.setType(anyVideo && anyImage ? "*/*" : (anyVideo ? "video/*" : "image/*"));
        i.setPackage(Kiosk.LOCALSEND);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); selected.clear(); show(); }
        catch (Exception e) { Toast.makeText(this, "LocalSend not available", Toast.LENGTH_SHORT).show(); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 7 || res != RESULT_OK || data == null || data.getData() == null) return;
        items.clear();
        selected.clear();
        loadList();
        idx = 0;
        long id = ContentUris.parseId(data.getData());
        for (int i = 0; i < items.size(); i++) if (items.get(i).id == id) { idx = i; break; }
        show();
    }

    private static String fmt(int ms) {
        int s = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
