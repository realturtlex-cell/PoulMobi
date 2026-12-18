package com.poulx.tools;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.os.IBinder;
import android.view.*;
import java.util.HashSet;

public class OverlayService extends Service {
    static OverlayService instance;
    static final HashSet<String> DOWN = new HashSet<>();
    private static final String[][] ROWS = {{"ESC","1","2","3","4","5"},{"TAB","Q","W","E","R","T"},
            {"CAPS","A","S","D","F","G"},{"SHIFT","Z","X","C","V","B"},{"CTRL","ALT","SPACE"}};
    private WindowManager wm;
    private Board board;
    private WindowManager.LayoutParams lp;

    static void press(String key, boolean down) {
        if (down) DOWN.add(key); else DOWN.remove(key);
        if (instance != null && instance.board != null) instance.board.invalidate();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("ov", "Overlay", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "ov")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("PoulXTools overlay aktif").build());
    }

    @Override public int onStartCommand(Intent in, int flags, int id) {
        if (in == null) { stopSelf(); return START_NOT_STICKY; }
        int size = in.getIntExtra("size", 34), x = in.getIntExtra("x", 2), y = in.getIntExtra("y", 94);
        int op = in.getIntExtra("op", 90);
        boolean lock = in.getBooleanExtra("lock", false);
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        int w = Math.round(611 * size / 100f * m.density), h = w * 294 / 611;
        // Saat HP masih tegak, anggap layar game landscape
        int sw = Math.max(m.widthPixels, m.heightPixels), sh = Math.min(m.widthPixels, m.heightPixels);
        int f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if (lock) f |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        lp = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, f, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = (sw - w) * x / 100;
        lp.y = (sh - h) * y / 100;
        // Android 12+: overlay tembus sentuh harus maksimal 80% agar game tetap menerima sentuhan
        lp.alpha = Math.min(op / 100f, lock ? 0.8f : 1f);
        if (board != null) wm.removeView(board);
        board = new Board();
        if (!lock) drag(sw - w, sh - h);
        wm.addView(board, lp);
        return START_NOT_STICKY;
    }

    private void drag(int maxX, int maxY) {
        board.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y; }
                else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    lp.x = Math.max(0, Math.min(maxX, ox + (int) (e.getRawX() - sx)));
                    lp.y = Math.max(0, Math.min(maxY, oy + (int) (e.getRawY() - sy)));
                    wm.updateViewLayout(board, lp);
                } else if (e.getAction() == MotionEvent.ACTION_UP && maxX > 0 && maxY > 0) {
                    getSharedPreferences("ov", MODE_PRIVATE).edit()
                            .putString("pos", (lp.x * 100 / maxX) + "," + (lp.y * 100 / maxY)).apply();
                }
                return true;
            }
        });
    }

    @Override public void onDestroy() {
        if (board != null) wm.removeView(board);
        board = null;
        instance = null;
        super.onDestroy();
    }

    class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Board() { super(OverlayService.this); }

        private void box(Canvas c, float x, float y, float w, float h, float r, boolean on) {
            RectF b = new RectF(x, y, x + w, y + h);
            p.setStyle(Paint.Style.FILL); p.setColor(on ? 0xFF22C55E : 0xE6151A1B); c.drawRoundRect(b, r, r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f); p.setColor(on ? 0xFF86EFAC : 0xFFD5DBDD); c.drawRoundRect(b, r, r, p);
        }

        @Override protected void onDraw(Canvas c) {
            c.scale(getWidth() / 611f, getHeight() / 294f);
            float y = 10;
            for (String[] row : ROWS) {
                float x = 10;
                for (String k : row) {
                    float w = k.equals("TAB") ? 76 : k.equals("CAPS") ? 90 : k.equals("SHIFT") ? 118
                            : k.equals("CTRL") ? 62 : k.equals("ALT") ? 68 : k.equals("SPACE") ? 262 : 50;
                    box(c, x, y, w, 50, 10, DOWN.contains(k));
                    p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE); p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(15); p.setFakeBoldText(true);
                    c.drawText(k, x + w / 2, y + 31, p);
                    x += w + 6;
                }
                y += 56;
            }
            box(c, 463, 37, 128, 220, 62, false);
            p.setStyle(Paint.Style.STROKE); p.setColor(0xFFD5DBDD);
            c.drawLine(463, 110, 591, 110, p); c.drawLine(527, 37, 527, 110, p);
            c.drawRoundRect(new RectF(520, 56, 534, 88), 7, 7, p);
            p.setStyle(Paint.Style.FILL); c.drawCircle(527, 185, 11, p);
        }
    }
}
