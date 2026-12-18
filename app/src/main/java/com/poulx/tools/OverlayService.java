package com.poulx.tools;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.IBinder;
import android.view.*;
import java.util.HashSet;

/** Overlay keyboard/mouse visual. Input eksternal memerlukan pemetaan/izin tambahan. */
public class OverlayService extends Service {
    static OverlayService instance;
    static final HashSet<String> DOWN = new HashSet<>();
    private static final String[][] ROWS = {{"ESC","1","2","3","4","5"},{"TAB","Q","W","E","R","T"},
            {"CAPS","A","S","D","F","G"},{"SHIFT","Z","X","C","V","B"},{"CTRL","ALT","SPACE"}};
    private WindowManager wm;
    private Board board;
    private WindowManager.LayoutParams lp;
    private ToneGenerator tone;
    private int screenW, screenH;

    static void press(String key, boolean down) {
        if (down) DOWN.add(key); else DOWN.remove(key);
        if (instance != null && instance.board != null) instance.board.postInvalidate();
    }
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate(); instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 55);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("ov", "Overlay", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "ov")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("PoulXTools overlay aktif")
                .setContentText("Overlay keyboard/mouse berjalan")
                .build());
    }

    @Override public int onStartCommand(Intent in, int flags, int id) {
        android.content.SharedPreferences cfg = getSharedPreferences("ov_cfg", MODE_PRIVATE);
        if (in != null) cfg.edit().putInt("size",in.getIntExtra("size",34)).putInt("x",in.getIntExtra("x",2))
                .putInt("y",in.getIntExtra("y",94)).putInt("op",in.getIntExtra("op",90))
                .putBoolean("lock",in.getBooleanExtra("lock",false)).apply();
        int size = in == null ? cfg.getInt("size",34) : in.getIntExtra("size",34);
        int x = in == null ? cfg.getInt("x",2) : in.getIntExtra("x",2);
        int y = in == null ? cfg.getInt("y",94) : in.getIntExtra("y",94);
        int op = in == null ? cfg.getInt("op",90) : in.getIntExtra("op",90);
        boolean lock = in == null ? cfg.getBoolean("lock",false) : in.getBooleanExtra("lock",false);
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        int w = Math.round(611 * size / 100f * m.density), h = w * 294 / 611;
        screenW = Math.max(m.widthPixels, m.heightPixels); screenH = Math.min(m.widthPixels, m.heightPixels);
        // Tetap menerima sentuhan saat posisi dikunci; lock hanya mematikan drag.
        int f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        lp = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, f, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = (screenW - w) * x / 100; lp.y = (screenH - h) * y / 100;
        lp.alpha = Math.min(op / 100f, 1f);
        if (board != null) { try { wm.removeView(board); } catch (Exception ignored) {} }
        board = new Board();
        board.setOnTouchListener(new BoardTouch(lock));
        wm.addView(board, lp);
        return START_STICKY;
    }

    private final class BoardTouch implements View.OnTouchListener {
        final boolean locked; float sx, sy; int ox, oy; String active;
        BoardTouch(boolean locked) { this.locked = locked; }
        @Override public boolean onTouch(View v, MotionEvent e) {
            float scaleX = v.getWidth() / 611f, scaleY = v.getHeight() / 294f;
            float x = e.getX() / scaleX, y = e.getY() / scaleY;
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                sx=e.getRawX(); sy=e.getRawY(); ox=lp.x; oy=lp.y;
                active = keyAt(x,y);
                if (active == null) active = mouseAt(x,y);
                if (active != null) {
                    press(active,true);
                    if (!active.startsWith("MOUSE_")) sendRootKey(active);
                    if (tone != null) tone.startTone(ToneGenerator.TONE_PROP_BEEP, 35);
                }
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_MOVE && !locked && active == null) {
                lp.x=Math.max(0,Math.min(screenW-v.getWidth(),ox+(int)(e.getRawX()-sx)));
                lp.y=Math.max(0,Math.min(screenH-v.getHeight(),oy+(int)(e.getRawY()-sy)));
                wm.updateViewLayout(board,lp); return true;
            }
            if (e.getAction()==MotionEvent.ACTION_UP || e.getAction()==MotionEvent.ACTION_CANCEL) {
                if(active!=null) press(active,false);
                if(!locked && active==null && screenW>v.getWidth() && screenH>v.getHeight())
                    getSharedPreferences("ov",MODE_PRIVATE).edit().putString("pos",
                            (lp.x*100/(screenW-v.getWidth()))+","+(lp.y*100/(screenH-v.getHeight()))).apply();
                active=null; return true;
            }
            return true;
        }
    }

    // Android tidak mengizinkan aplikasi biasa menyuntikkan KeyEvent ke aplikasi lain.
    // Pada perangkat yang memang sudah root, kirim tap-key melalui perintah input Android.
    private void sendRootKey(String key) {
        String code = key.equals("ESC") ? "KEYCODE_ESCAPE" : key.equals("CAPS") ? "KEYCODE_CAPS_LOCK"
                : key.equals("CTRL") ? "KEYCODE_CTRL_LEFT" : key.equals("ALT") ? "KEYCODE_ALT_LEFT"
                : key.equals("SHIFT") ? "KEYCODE_SHIFT_LEFT" : key.equals("TAB") ? "KEYCODE_TAB"
                : key.equals("SPACE") ? "KEYCODE_SPACE" : key.length()==1 && key.charAt(0)>='A' && key.charAt(0)<='Z'
                ? "KEYCODE_"+key : key.length()==1 && key.charAt(0)>='1' && key.charAt(0)<='5'
                ? "KEYCODE_"+key : null;
        if (code == null) return;
        new Thread(() -> {
            try { new ProcessBuilder("su","-c","input keyevent "+code).redirectErrorStream(true).start().waitFor(); }
            catch (Exception ignored) { }
        }, "PoulX-root-key").start();
    }

    // Area mouse virtual: klik kiri, klik kanan, roda, dan bidang gerak.
    private String mouseAt(float x, float y) {
        if (x >= 463 && x < 527 && y >= 37 && y < 110) return "MOUSE_LEFT";
        if (x >= 527 && x <= 591 && y >= 37 && y < 110) return "MOUSE_RIGHT";
        if (x >= 463 && x <= 591 && y >= 110 && y < 155) return "MOUSE_WHEEL";
        if (x >= 463 && x <= 591 && y >= 155 && y <= 257) return "MOUSE_MOVE";
        return null;
    }

    private String keyAt(float x,float y) {
        float yy=10;
        for(String[] row:ROWS){
            float xx=10;
            for(String k:row){
                float w=k.equals("TAB")?76:k.equals("CAPS")?90:k.equals("SHIFT")?118:k.equals("CTRL")?62:k.equals("ALT")?68:k.equals("SPACE")?262:50;
                if(x>=xx && x<=xx+w && y>=yy && y<=yy+50)return k;
                xx+=w+6;
            }
            yy+=56;
        }
        return null;
    }

    @Override public void onDestroy() {
        if (board != null) { try { wm.removeView(board); } catch (Exception ignored) {} }
        if(tone!=null)tone.release(); board=null; instance=null; super.onDestroy();
    }

    class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Board() { super(OverlayService.this); setLayerType(View.LAYER_TYPE_SOFTWARE,null); }
        private void box(Canvas c,float x,float y,float w,float h,float r,boolean on){
            RectF b=new RectF(x,y,x+w,y+h);p.setStyle(Paint.Style.FILL);p.setColor(on?0xFF22C55E:0xE6151A1B);c.drawRoundRect(b,r,r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f);p.setColor(on?0xFF86EFAC:0xFFD5DBDD);c.drawRoundRect(b,r,r,p);
        }
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/611f,getHeight()/294f);float y=10;
            for(String[] row:ROWS){float x=10;for(String k:row){float w=k.equals("TAB")?76:k.equals("CAPS")?90:k.equals("SHIFT")?118:k.equals("CTRL")?62:k.equals("ALT")?68:k.equals("SPACE")?262:50;
                box(c,x,y,w,50,10,DOWN.contains(k));p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(15);p.setFakeBoldText(true);c.drawText(k,x+w/2,y+31,p);x+=w+6;}y+=56;}
            // Setiap bagian mouse menyala hijau hanya saat area tersebut disentuh.
            box(c,463,37,64,73,24,DOWN.contains("MOUSE_LEFT"));
            box(c,527,37,64,73,24,DOWN.contains("MOUSE_RIGHT"));
            box(c,463,110,128,45,12,DOWN.contains("MOUSE_WHEEL"));
            box(c,463,155,128,102,32,DOWN.contains("MOUSE_MOVE"));
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f);p.setColor(0xFFD5DBDD);
            c.drawLine(527,37,527,110,p);
            p.setStyle(Paint.Style.FILL);p.setColor(DOWN.contains("MOUSE_WHEEL")?Color.WHITE:0xFFD5DBDD);
            c.drawRoundRect(new RectF(520,56,534,88),7,7,p);
            p.setColor(DOWN.contains("MOUSE_MOVE")?Color.WHITE:0xFFD5DBDD);
            c.drawCircle(527,185,11,p);
        }
    }
}
