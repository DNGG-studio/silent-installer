"""初期化後の「ようこそ」画面で読ませる、管理者アプリ登録用の QR コードを作る。

使い方: python make-qr.py <APK の URL>
  出力: provisioning-qr.png と provisioning.json（このフォルダ）
必要: pip install "qrcode[pil]"

APK の照合には署名の証明書（SHA-256）を使う。APK を作り直しても、同じ鍵で署名していれば QR は作り直さなくてよい。
"""
import json
import sys
from pathlib import Path

import qrcode

# silent-installer.jks の証明書の SHA-256（apksigner verify --print-certs の値を URL 安全な Base64 にしたもの）
SIGNATURE_CHECKSUM = "UfmMon2kSBaV3Hhh0SuGoAE4IyJRW2IFd-qeXzZiY5I"


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit("使い方: python make-qr.py <APK の URL>")
    url = sys.argv[1]
    payload = {
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME":
            "jp.dngg.silentinstaller/jp.dngg.silentinstaller.AdminReceiver",
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": url,
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM": SIGNATURE_CHECKSUM,
        # これがないと、Chrome や Play ストアなどのシステムのアプリが止められてしまう
        "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED": True,
        "android.app.extra.PROVISIONING_SKIP_ENCRYPTION": True,
        "android.app.extra.PROVISIONING_LOCALE": "ja_JP",
        "android.app.extra.PROVISIONING_TIME_ZONE": "Asia/Tokyo",
    }
    here = Path(__file__).resolve().parent
    text = json.dumps(payload, ensure_ascii=False)
    (here / "provisioning.json").write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    img = qrcode.make(text, error_correction=qrcode.constants.ERROR_CORRECT_M, box_size=8, border=4)
    img.save(here / "provisioning-qr.png")
    print("provisioning-qr.png と provisioning.json を作りました")


if __name__ == "__main__":
    main()
