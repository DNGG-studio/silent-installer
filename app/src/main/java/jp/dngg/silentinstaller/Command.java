package jp.dngg.silentinstaller;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * PC から呼ぶ入り口。例:
 *   adb shell am instrument -w -e cmd install -e path /sdcard/Android/data/jp.dngg.silentinstaller/files/app.apk jp.dngg.silentinstaller/.Command
 *   adb shell am instrument -w -e cmd uninstall -e pkg jp.example jp.dngg.silentinstaller/.Command
 *   adb shell am instrument -w -e cmd status jp.dngg.silentinstaller/.Command
 *   adb shell am instrument -w -e cmd lock jp.dngg.silentinstaller/.Command     （画面を消してロックする）
 *   adb shell am instrument -w -e cmd wake jp.dngg.silentinstaller/.Command     （画面をつけてロック画面を外す）
 *   adb shell am instrument -w -e cmd release jp.dngg.silentinstaller/.Command   （管理者を外す。初期化は要らない）
 * 結果は INSTRUMENTATION_RESULT: result=... と INSTRUMENTATION_RESULT: ok=true/false で返す。
 */
public class Command extends Instrumentation {
    private Bundle args;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        args = arguments;
        start();
    }

    @Override
    public void onStart() {
        Bundle out = new Bundle();
        boolean ok;
        String result;
        try {
            Context ctx = getTargetContext();
            DevicePolicyManager dpm = ctx.getSystemService(DevicePolicyManager.class);
            boolean owner = dpm.isDeviceOwnerApp(ctx.getPackageName());
            // APK の置き場所（/sdcard/Android/data/<このアプリ>/files）をアプリ自身に作らせる。
            // adb shell が先に作ると、アプリから読めない持ち主になることがある
            File dir = ctx.getExternalFilesDir(null);
            out.putString("dir", dir == null ? "" : dir.getAbsolutePath());
            String cmd = args.getString("cmd", "status");
            switch (cmd) {
                case "status":
                    ok = true;
                    result = owner ? "device-owner" : "not-owner";
                    break;
                case "install": {
                    String path = args.getString("path");
                    if (path == null) throw new IllegalArgumentException("path がありません");
                    String[] r = install(ctx, new File(path), owner);
                    ok = "0".equals(r[0]);
                    result = r[1];
                    break;
                }
                case "uninstall": {
                    String pkg = args.getString("pkg");
                    if (pkg == null) throw new IllegalArgumentException("pkg がありません");
                    String[] r = uninstall(ctx, pkg);
                    ok = "0".equals(r[0]);
                    result = r[1];
                    break;
                }
                case "lock":
                    // 画面を消してロックする。Redmi は input keyevent が拒否され、
                    // USB 給電中は「スリープモードにしない」で時間がたっても消えないため
                    dpm.lockNow();
                    ok = true;
                    result = "locked";
                    break;
                case "wake": {
                    // 画面をつけてロック画面を外す。Redmi は input keyevent が拒否されるため
                    String[] r = wake(ctx);
                    ok = "0".equals(r[0]);
                    result = r[1];
                    break;
                }
                case "grant": {
                    // アプリの実行時の許可（Bluetooth・付近のデバイスなど）を与える。
                    // Redmi は pm grant が拒否され（GRANT_RUNTIME_PERMISSIONS がない）、許可の画面も PC からタップできないため
                    String pkg = args.getString("pkg");
                    String perms = args.getString("perms");
                    if (pkg == null || perms == null) throw new IllegalArgumentException("pkg と perms（コンマ区切り）が要ります");
                    if (!owner) throw new IllegalStateException("デバイスオーナーではありません");
                    android.content.ComponentName admin = new android.content.ComponentName(ctx, AdminReceiver.class);
                    StringBuilder sb = new StringBuilder();
                    ok = true;
                    for (String perm : perms.split(",")) {
                        perm = perm.trim();
                        if (perm.isEmpty()) continue;
                        if (!perm.contains(".")) perm = "android.permission." + perm;
                        boolean g = dpm.setPermissionGrantState(admin, pkg, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED);
                        // 固定のままだと設定の画面から外せないので、与えたあとは「アプリ側で決める」に戻す（与えた状態は残る）
                        if (g) dpm.setPermissionGrantState(admin, pkg, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT);
                        ok &= g;
                        sb.append(sb.length() > 0 ? "," : "").append(perm.replace("android.permission.", "")).append(g ? "=granted" : "=failed");
                    }
                    result = sb.toString();
                    break;
                }
                case "release":
                    if (owner) dpm.clearDeviceOwnerApp(ctx.getPackageName());
                    ok = true;
                    result = owner ? "released" : "not-owner";
                    break;
                default:
                    throw new IllegalArgumentException("知らない cmd: " + cmd);
            }
            out.putString("owner", String.valueOf(owner));
        } catch (Throwable t) {
            ok = false;
            result = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        out.putString("ok", String.valueOf(ok));
        out.putString("result", result);
        finish(ok ? Activity.RESULT_OK : Activity.RESULT_CANCELED, out);
    }

    private static String[] install(Context ctx, File apk, boolean owner) throws Exception {
        if (!apk.isFile()) throw new IllegalArgumentException("APK が見つかりません: " + apk);
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(params);
        try (PackageInstaller.Session session = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream os = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                session.fsync(os);
            }
            return commit(ctx, id, owner ? 120 : 300, s -> session.commit(s));
        }
    }

    /** 透明な WakeActivity を開いて画面をつけ、ロック画面を外す。デバイス オーナーなので裏からでも開ける */
    private static String[] wake(Context ctx) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        WakeActivity.latch = latch;
        WakeActivity.dismiss = null;
        Intent intent = new Intent(ctx, WakeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                        | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        ctx.startActivity(intent);
        boolean answered = latch.await(10, TimeUnit.SECONDS);
        // ロック画面が外れたあとの状態が落ち着くまで少し待つ
        Thread.sleep(300);
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        KeyguardManager km = ctx.getSystemService(KeyguardManager.class);
        boolean on = pm.isInteractive();
        boolean locked = km.isKeyguardLocked();
        String d = answered ? WakeActivity.dismiss : "no-answer";
        if (on && !locked) return new String[]{"0", "awake（" + d + "）"};
        return new String[]{"-1", (on ? "screen-on-but-locked" : "screen-off") + "（" + d
                + (km.isKeyguardSecure() ? "、PIN などのロックあり" : "") + "）"};
    }

    private static String[] uninstall(Context ctx, String pkg) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        return commit(ctx, pkg.hashCode(), 120, s -> pi.uninstall(pkg, s));
    }

    private interface Committer { void run(android.content.IntentSender s) throws Exception; }

    private static String[] commit(Context ctx, int requestCode, int timeoutSec, Committer c) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        InstallResultReceiver.latch = latch;
        InstallResultReceiver.status = PackageInstaller.STATUS_FAILURE;
        InstallResultReceiver.message = null;
        Intent intent = new Intent(ctx, InstallResultReceiver.class);
        PendingIntent pending = PendingIntent.getBroadcast(ctx, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        c.run(pending.getIntentSender());
        if (!latch.await(timeoutSec, TimeUnit.SECONDS)) {
            return new String[]{"-1", "timeout（" + timeoutSec + " 秒）"};
        }
        int s = InstallResultReceiver.status;
        String msg = InstallResultReceiver.message;
        return new String[]{String.valueOf(s), s == PackageInstaller.STATUS_SUCCESS ? "Success" : "Failure(" + s + "): " + msg};
    }
}
