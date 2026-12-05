package com.abixlab.audioplayer;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;

public class OverlayService extends Service {

    private WindowManager wm;
    private View overlayView;
    private MediaPlayer player;
    private WindowManager.LayoutParams params;
    private boolean surfaceReady = false;
    private boolean started = false;
    private boolean mediaPrepared = false;
    private boolean playWhenPrepared = true;
    private float sizeScale = 0.62f;
    private SurfaceView surfaceView;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String uriStr = intent != null ? intent.getStringExtra("uri") : null;
        if (uriStr == null) { stopSelf(); return START_NOT_STICKY; }
        if (overlayView != null) return START_STICKY;
        buildOverlay(Uri.parse(uriStr));
        return START_STICKY;
    }

    private void buildOverlay(final Uri uri) {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        int width = (int) (getResources().getDisplayMetrics().widthPixels * sizeScale);
        int height = (int) (width * 9f / 16f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(4, 4, 4, 4);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xF0222924, 0xEE171D19});
        bg.setCornerRadius(22);
        bg.setStroke(1, 0x667E9A84);
        box.setBackground(bg);
        if (Build.VERSION.SDK_INT >= 21) box.setElevation(14f);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        final Button playBtn = new Button(this);
        playBtn.setText("Pause");
        styleOverlayButton(playBtn, true);
        final Button sizeBtn = new Button(this);
        sizeBtn.setText("Size");
        styleOverlayButton(sizeBtn, false);
        final Button closeBtn = new Button(this);
        closeBtn.setText("Close");
        styleOverlayButton(closeBtn, false);
        bar.addView(playBtn);
        bar.addView(sizeBtn);
        bar.addView(closeBtn);
        box.addView(bar);

        final SurfaceView surface = new SurfaceView(this);
        surfaceView = surface;
        surface.setLayoutParams(new LinearLayout.LayoutParams(width, height));
        box.addView(surface);

        int type = Build.VERSION.SDK_INT >= 26
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;
        params = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = 16;
        params.y = 120;

        player = new MediaPlayer();
        player.setOnErrorListener((mp, what, extra) -> {
            stopSelf();
            return true;
        });
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                surfaceReady = true;
                try {
                    player.setDisplay(holder);
                    if (!started) {
                        started = true;
                        player.setDataSource(OverlayService.this, uri);
                        player.setLooping(true);
                        player.setOnPreparedListener(mp -> {
                            mediaPrepared = true;
                            try {
                                if (playWhenPrepared) {
                                    mp.start();
                                    playBtn.setText("Pause");
                                } else {
                                    playBtn.setText("Play");
                                }
                            } catch (IllegalStateException ignored) { stopSelf(); }
                        });
                        player.prepareAsync();
                    }
                } catch (Exception ignored) {}
            }
            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {}
            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                surfaceReady = false;
                try { if (player != null) player.setDisplay(null); } catch (Exception ignored) {}
            }
        });

        playBtn.setOnClickListener(v -> {
            if (!mediaPrepared) {
                playWhenPrepared = !playWhenPrepared;
                playBtn.setText(playWhenPrepared ? "Pause" : "Play");
                return;
            }
            try {
                if (player.isPlaying()) {
                    player.pause();
                    playWhenPrepared = false;
                    playBtn.setText("Play");
                } else {
                    player.start();
                    playWhenPrepared = true;
                    playBtn.setText("Pause");
                }
            } catch (Exception ignored) {}
        });
        sizeBtn.setOnClickListener(v -> {
            // cycle small -> medium -> large
            if (sizeScale < 0.5f) sizeScale = 0.62f;
            else if (sizeScale < 0.75f) sizeScale = 0.85f;
            else sizeScale = 0.45f;
            int w = (int) (getResources().getDisplayMetrics().widthPixels * sizeScale);
            int h = (int) (w * 9f / 16f);
            if (surfaceView != null) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
                surfaceView.setLayoutParams(lp);
            }
            try { wm.updateViewLayout(overlayView, params); } catch (Exception ignored) {}
        });
        closeBtn.setOnClickListener(v -> stopSelf());

        // drag to move by touching the bar
        bar.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = params.x; startY = params.y;
                        touchX = e.getRawX(); touchY = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = startX - (int) (e.getRawX() - touchX);
                        params.y = startY + (int) (e.getRawY() - touchY);
                        try { wm.updateViewLayout(overlayView, params); } catch (Exception ignored) {}
                        return true;
                }
                return false;
            }
        });

        overlayView = box;
        try { wm.addView(overlayView, params); } catch (Exception e) { stopSelf(); }
    }

    private void styleOverlayButton(Button button, boolean primary) {
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setTextColor(primary ? Color.WHITE : 0xFFE4EAE3);
        button.setMinHeight(38);
        button.setMinimumHeight(38);
        button.setPadding(14, 4, 14, 4);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(primary ? 0xFF647F69 : 0x553C493F);
        shape.setCornerRadius(14);
        shape.setStroke(1, 0x557D9B83);
        button.setBackground(shape);
    }

    @Override
    public void onDestroy() {
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) {}
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
        try {
            if (overlayView != null && wm != null) wm.removeView(overlayView);
        } catch (Exception ignored) {}
        overlayView = null;
        surfaceView = null;
        super.onDestroy();
    }
}
