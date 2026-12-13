"""Android-App zum Herunterladen: Version, APK und Download-Seite, alles ohne Anmeldung."""

from __future__ import annotations

import json

from test_friends import FakeSchulmanager, setup  # noqa: F401


def publish(main, code=3, name="0.2.0", payload=b"APK-INHALT"):
    folder = main.cfg.data_dir / "app"
    folder.mkdir(exist_ok=True)
    (folder / f"schule-{code}.apk").write_bytes(payload)
    meta = {"versionCode": code, "versionName": name, "notes": "Neu", "size": len(payload), "sha256": "ab"}
    (folder / "version.json").write_text(json.dumps(meta), encoding="utf-8")


def test_version_404_without_apk(setup):
    _owner, guest, _main = setup
    assert guest.get("/api/app/version").status_code == 404


def test_version_404_when_apk_file_is_missing(setup):
    _owner, guest, main = setup
    publish(main)
    (main.cfg.data_dir / "app" / "schule-3.apk").unlink()
    assert guest.get("/api/app/version").status_code == 404


def test_version_and_download_without_login(setup):
    _owner, guest, main = setup
    publish(main)
    info = guest.get("/api/app/version")
    assert info.status_code == 200
    body = info.json()
    assert body["versionCode"] == 3
    assert body["versionName"] == "0.2.0"
    assert body["url"] == "/app/schule-3.apk"
    assert body["size"] == len(b"APK-INHALT")

    apk = guest.get(body["url"])
    assert apk.status_code == 200
    assert apk.headers["content-type"] == "application/vnd.android.package-archive"
    assert "Schule-0.2.0.apk" in apk.headers["content-disposition"]
    assert "immutable" in apk.headers["cache-control"]
    assert apk.content == b"APK-INHALT"


def test_unknown_apk_is_404(setup):
    _owner, guest, main = setup
    publish(main)
    assert guest.get("/app/schule-9.apk").status_code == 404
    assert guest.get("/app/schule-x.apk").status_code in (404, 422)


def test_broken_version_json(setup):
    _owner, guest, main = setup
    folder = main.cfg.data_dir / "app"
    folder.mkdir(exist_ok=True)
    (folder / "version.json").write_text("{kaputt", encoding="utf-8")
    assert guest.get("/api/app/version").status_code == 404


def test_download_page_is_public(setup):
    _owner, guest, _main = setup
    for path in ("/app", "/app/"):
        page = guest.get(path)
        assert page.status_code == 200
        assert "android.js" in page.text
