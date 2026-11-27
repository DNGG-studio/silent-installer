package jp.dngg.silentinstaller;

import android.app.Activity;
import android.os.Bundle;

/** QR 登録の最後に呼ばれる。決まりごとは何も設定しないので、そのまま終える。 */
public class PolicyComplianceActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setResult(RESULT_OK);
        finish();
    }
}
