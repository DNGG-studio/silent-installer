package jp.dngg.silentinstaller;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

import java.util.concurrent.CountDownLatch;

/** PackageInstaller の結果を受け取り、待っている Command に渡す。 */
public class InstallResultReceiver extends BroadcastReceiver {
    static volatile CountDownLatch latch;
    static volatile int status;
    static volatile String message;

    @Override
    public void onReceive(Context context, Intent intent) {
        int s = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // 管理者でないときは確認の画面が要る。そのまま出して、結果は次の通知で受け取る
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(confirm);
            }
            return;
        }
        status = s;
        message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        CountDownLatch l = latch;
        if (l != null) l.countDown();
    }
}
