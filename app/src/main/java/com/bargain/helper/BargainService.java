package com.bargain.helper;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class BargainService extends AccessibilityService {
    public static final String TAG = "BargainHelper";
    private static final String CHANNEL = "bargain";
    private static BargainService instance;

    private WindowManager wm;
    private View ball;
    private WindowManager.LayoutParams ballParams;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private volatile boolean running = false;
    private String[] steps;
    private int stepIndex = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createChannel();
        addBall();
        log("服务已启动");
    }

    @Override
    public void onDestroy() {
        instance = null;
        running = false;
        removeBall();
        super.onDestroy();
    }

    public static BargainService get() {
        return instance;
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("cfg", Context.MODE_PRIVATE);
    }

    // ---------- 悬浮球 ----------
    private void addBall() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        ball = new TextView(this);
        TextView tv = (TextView) ball;
        tv.setText("▶");
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(18);
        tv.setBackgroundColor(0xCC2E7D32);
        tv.setPadding(24, 20, 24, 20);

        int type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        ballParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        ballParams.gravity = Gravity.TOP | Gravity.START;
        int[] pos = loadPos();
        ballParams.x = pos[0];
        ballParams.y = pos[1];

        final int[] down = new int[2];
        final float[] raw = new float[2];
        final boolean[] moved = {false};
        final Runnable longPress = new Runnable() {
            @Override
            public void run() {
                if (!moved[0]) {
                    toast("抓屏中…");
                    dumpScreen();
                }
            }
        };

        ball.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = ballParams.x;
                    down[1] = ballParams.y;
                    raw[0] = event.getRawX();
                    raw[1] = event.getRawY();
                    moved[0] = false;
                    handler.postDelayed(longPress, 650);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = (int) (event.getRawX() - raw[0]);
                    int dy = (int) (event.getRawY() - raw[1]);
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved[0] = true;
                    if (moved[0]) {
                        handler.removeCallbacks(longPress);
                        ballParams.x = down[0] + dx;
                        ballParams.y = down[1] + dy;
                        try { wm.updateViewLayout(ball, ballParams); } catch (Exception ignored) {}
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(longPress);
                    if (!moved[0]) {
                        savePos(ballParams.x, ballParams.y);
                        startRun();
                    }
                    return true;
                default:
                    return true;
            }
        });
        try { wm.addView(ball, ballParams); } catch (Exception e) { log("悬浮球添加失败:" + e.getMessage()); }
    }

    private void removeBall() {
        if (ball != null && wm != null) {
            try { wm.removeView(ball); } catch (Exception ignored) {}
        }
    }

    private int[] loadPos() {
        return new int[]{prefs().getInt("bx", 60), prefs().getInt("by", 360)};
    }

    private void savePos(int x, int y) {
        prefs().edit().putInt("bx", x).putInt("by", y).apply();
    }

    // ---------- 执行规则 ----------
    public void startRun() {
        if (running) {
            running = false;
            handler.removeCallbacksAndMessages(null);
            toast("已停止");
            return;
        }
        String raw = prefs().getString("steps", "");
        if (raw == null || raw.trim().isEmpty()) {
            toast("规则为空，请先在应用里填");
            return;
        }
        steps = raw.split("\\n");
        stepIndex = 0;
        running = true;
        toast("开始执行");
        handler.post(this::doNextStep);
    }

    private void doNextStep() {
        if (!running) return;
        if (stepIndex >= steps.length) {
            running = false;
            toast("执行完毕");
            log("执行完毕");
            return;
        }
        String line = steps[stepIndex].trim();
        stepIndex++;
        if (line.isEmpty() || line.startsWith("#")) {
            handler.post(this::doNextStep);
            return;
        }
        long delay = 450;
        try {
            if (line.startsWith("点:")) {
                String kw = line.substring(2).trim();
                boolean ok = clickByText(kw);
                toast((ok ? "OK " : "未找到 ") + kw);
                log((ok ? "点中 " : "未找到 ") + kw);
            } else if (line.startsWith("等:")) {
                delay = Long.parseLong(line.substring(2).trim());
            } else if (line.equals("返回")) {
                performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            } else if (line.startsWith("备注:")) {
                log("备注 " + line.substring(3).trim());
            } else {
                log("未知指令 " + line);
            }
        } catch (Exception e) {
            log("步骤异常 " + line + " " + e.getMessage());
        }
        handler.postDelayed(this::doNextStep, delay);
    }

    private boolean clickByText(String kw) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || kw == null || kw.isEmpty()) return false;
        List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByText(kw);
        if (found == null) return false;
        for (AccessibilityNodeInfo n : found) {
            AccessibilityNodeInfo cur = n;
            while (cur != null) {
                if (cur.isClickable() && cur.isEnabled()) {
                    Bundle b = new Bundle();
                    return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK, b);
                }
                cur = cur.getParent();
            }
        }
        return false;
    }

    // ---------- 抓屏 ----------
    public void dumpScreen() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            toast("读不到当前页面");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("=== 抓屏 ").append(new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(new Date())).append(" ===\n");
        dumpTree(root, 0, sb);
        String text = sb.toString();
        try {
            File dir = getExternalFilesDir(null);
            File f = new File(dir, "screen_dump.txt");
            FileWriter fw = new FileWriter(f, false);
            fw.write(text);
            fw.close();
            toast("抓屏已保存 screen_dump.txt");
            notify("抓屏完成", "共 " + text.length() + " 字符，可在应用里查看");
        } catch (Exception e) {
            log("抓屏写文件失败 " + e.getMessage());
            toast("抓屏失败");
        }
    }

    private void dumpTree(AccessibilityNodeInfo n, int depth, StringBuilder sb) {
        if (n == null || depth > 40) return;
        try {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            CharSequence t = n.getText();
            CharSequence d = n.getContentDescription();
            String id = n.getViewIdResourceName();
            for (int i = 0; i < depth; i++) sb.append(' ');
            sb.append("cls=").append(n.getClassName())
                    .append(" | id=").append(id)
                    .append(" | text=").append(t)
                    .append(" | desc=").append(d)
                    .append(" | click=").append(n.isClickable())
                    .append(" | edit=").append(n.isEditable())
                    .append(" | rect=").append(r.toShortString())
                    .append('\n');
            int cnt = n.getChildCount();
            for (int i = 0; i < cnt; i++) {
                dumpTree(n.getChild(i), depth + 1, sb);
            }
        } catch (Exception ignored) {}
    }

    // ---------- 微信支付检测：立刻交还控制权 ----------
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        try {
            int type = event.getEventType();
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
                CharSequence pkg = event.getPackageName();
                if (pkg != null) {
                    String p = pkg.toString();
                    if (p.contains("com.tencent.mm") || p.contains("com.tencent.mobileqq")) {
                        yieldToUser(p);
                        return;
                    }
                }
                // 兜底：按文字识别微信支付页
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null) {
                    List<AccessibilityNodeInfo> hit = root.findAccessibilityNodeInfosByText("微信支付");
                    if (hit != null && !hit.isEmpty()) {
                        yieldToUser("微信支付页");
                    }
                }
            }
        } catch (Exception e) {
            log("事件异常 " + e.getMessage());
        }
    }

    private void yieldToUser(String why) {
        running = false;
        handler.removeCallbacksAndMessages(null);
        log("交还控制权: " + why);
        notify("该你付款了", "检测到 " + why + "，已停止，密码由你输入");
        toast("已停止，交还给你");
        // 彻底关闭无障碍，微信看不到任何自动化痕迹
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            disableSelf();
        }
    }

    @Override
    public void onInterrupt() {}

    // ---------- 工具 ----------
    private void toast(String msg) {
        handler.post(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
    }

    private void log(String msg) {
        Log.i(TAG, msg);
        prefs().edit().putString("lastlog", msg).apply();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "定金助手", NotificationManager.IMPORTANCE_HIGH);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private void notify(String title, String body) {
        try {
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                b = new Notification.Builder(this, CHANNEL);
            } else {
                b = new Notification.Builder(this);
            }
            b.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setAutoCancel(true);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(1, b.build());
        } catch (Exception e) {
            log("通知失败 " + e.getMessage());
        }
    }
}
