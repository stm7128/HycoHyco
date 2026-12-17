"""生成済み APK の情報をタグと Gradle の出力メタデータに照らして検証する。"""

import json
from pathlib import Path
import re
import sys

PACKAGE = "com.github.stm7128.hycohyco"


def validate_release(tag: str, badging: str, metadata: dict) -> None:
    match = re.search(
        r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",
        badging, re.MULTILINE,
    )
    if match is None:
        raise ValueError("APK からパッケージ情報を取得できません")
    name, code, version = match.groups()
    if name != PACKAGE or metadata.get("applicationId") != PACKAGE or metadata.get("variantName") != "release":
        raise ValueError("配布対象の Release APK ではありません")
    if tag != f"v{version}":
        raise ValueError("タグと APK の versionName が一致しません")
    outputs = [e for e in metadata["elements"] if e.get("outputFile") == "app-release.apk"]
    if len(outputs) != 1 or outputs[0]["versionName"] != version or not 0 < int(code) == outputs[0]["versionCode"]:
        raise ValueError("APK と Gradle のバージョン情報が一致しません")


if __name__ == "__main__":
    info = Path("app/build/outputs/apk/release/output-metadata.json")
    validate_release(sys.argv[1], Path(sys.argv[2]).read_text("utf-8"), json.loads(info.read_text("utf-8")))
