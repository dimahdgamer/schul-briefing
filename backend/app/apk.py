"""Android-App zum Herunterladen. android/release.sh legt APK und version.json in data/app/.

version.json: {"versionCode": 3, "versionName": "0.2.0", "notes": "...", "size": 123, "sha256": "..."}
Die APK heißt data/app/schule-<versionCode>.apk. Jede Version hat ihre eigene Adresse, damit kein
Cache (Cloudflare, Browser) zu einer neuen Version eine alte Datei liefert.
"""

from __future__ import annotations

import json
import logging
from pathlib import Path
from typing import Any

log = logging.getLogger(__name__)


def folder(data_dir: Path) -> Path:
    return data_dir / "app"


def apk_path(data_dir: Path, code: int) -> Path:
    return folder(data_dir) / f"schule-{code}.apk"


def latest(data_dir: Path) -> dict[str, Any] | None:
    """Die aktuelle Version oder None, wenn keine brauchbare APK da ist."""
    meta = folder(data_dir) / "version.json"
    try:
        info = json.loads(meta.read_text(encoding="utf-8"))
        code = int(info["versionCode"])
    except FileNotFoundError:
        return None
    except (OSError, ValueError, KeyError, TypeError) as exc:
        log.warning("data/app/version.json ist unbrauchbar: %s", exc)
        return None
    if code <= 0 or not apk_path(data_dir, code).is_file():
        return None
    return {
        "versionCode": code,
        "versionName": str(info.get("versionName", "")),
        "notes": str(info.get("notes", "")),
        "size": int(info.get("size") or apk_path(data_dir, code).stat().st_size),
        "sha256": str(info.get("sha256", "")),
        "url": f"/app/schule-{code}.apk",
    }
