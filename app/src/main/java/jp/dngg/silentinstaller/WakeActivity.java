package jp.dngg.silentinstaller;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CountDownLatch;

/**
 * 画面をつけてロック画面を外すだけの透明な画面。Command の wake から開く。
 * 何も表示せず、ロック画面が外れたら（または外せなかったら）すぐ閉じる。
 * PIN などのロックがかかっているときは外せない（そのときは result=keyguard-...）。
 */
public class WakeActivity extends Activity {
    static volatile CountDownLatch latch;
    static volatile String dismiss;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (!km.isKeyguardLocked()) {
            done("not-locked");
            return;
        }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { done("dismissed"); }
            @Override public void onDismissError() { done("error"); }
            @Override public void onDismissCancelled() { done("cancelled"); }
        });
        // 応答がないときも閉じる（画面がついたまま残らないように）
        new Handler(Looper.getMainLooper()).postDelayed(() -> done("timeout"), 5000);
    }

    private void done(String result) {
        if (isFinishing()) return;
        dismiss = result;
        CountDownLatch l = latch;
        if (l != null) l.countDown();
        finish();
        overridePendingTransition(0, 0);
    }
}
