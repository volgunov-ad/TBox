#!/usr/bin/env python3
"""Unit tests for tools/appstore_manager/appstore_catalog.py (stdlib)."""

from __future__ import annotations

import json
import os
import re
import sys
import tempfile
import time
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools" / "appstore_manager"))

from apk_manifest import extract_apk_icon, read_apk_info  # noqa: E402
from appstore_sync import (  # noqa: E402
    ManagerSettings,
    apply_appstore_root,
    apply_catalog_to_roots,
    classify_dest_files,
    default_settings_path,
    load_manager_settings,
    mirror_apps_tree,
    resolve_channel_apps_dir,
    save_manager_settings,
)
from grant_permissions import (  # noqa: E402
    classify_manifest_permissions,
    parse_grant_permissions,
    parse_grant_permissions_text,
)
from appstore_catalog import (  # noqa: E402
    AppMeta,
    CertPinMismatchError,
    _meta_from_dict,
    add_app,
    add_download_files,
    add_section,
    build_catalog,
    fill_grant_permissions_from_apk,
    copy_channel_apks,
    copy_channel_changelogs,
    delete_app,
    delete_section,
    detect_flavor_from_filename,
    find_changelog_file,
    hu_from_label,
    hu_label,
    install_mode_from_label,
    install_mode_label,
    load_meta_map,
    load_sections,
    migrate_legacy_catalog,
    migrate_locale_fields,
    migrate_store_channels,
    move_section,
    normalize_flavor,
    normalize_hu,
    parse_all_releases,
    read_changelog,
    remove_download_files,
    resolve_apps_dir,
    save_meta_map,
    scan_apps,
    scan_dual_apps,
    set_apk,
    set_icon,
    update_section,
    upsert_meta,
    validate_download_file_name,
    validate_downloads_folder,
    write_catalog,
    write_changelog,
    write_dual_catalogs,
)

DCL_APK = ROOT / "tools" / "dcl_install" / "DclInstall.apk"
_DCL_MANIFEST = (ROOT / "tools" / "dcl_install" / "AndroidManifest.xml").read_text(encoding="utf-8")
DCL_CODE = int(re.search(r'android:versionCode="(\d+)"', _DCL_MANIFEST).group(1))
DCL_NAME = re.search(r'android:versionName="([^"]+)"', _DCL_MANIFEST).group(1)

REMOVED_KEYS = (
    "origin",
    "verified",
    "reviewNotes",
    "category",
    "copyApkToDownloadsAppId",
    "downloadsSidecarAppId",
    "changelog",
)


class AppStoreCatalogTest(unittest.TestCase):
    def test_resolve_and_add_replace_apk(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            (root / "release").mkdir(parents=True)
            (root / "dev").mkdir(parents=True)
            apps = resolve_apps_dir(root)
            self.assertTrue(str(apps).endswith(str(Path("release") / "apps")))

            apk = Path(tmp) / "demo.apk"
            apk.write_bytes(b"apk-bytes-1")

            meta = AppMeta(
                id="demo",
                packageName="vad.dashing.demo",
                title="Demo",
                summary="test",
                hu=["a9"],
            )
            add_app(
                apps,
                meta,
                apk_source=apk,
                version_code=1,
                version_name="0.1.0",
            )

            records = scan_apps(apps)
            self.assertEqual(1, len(records))
            self.assertEqual("demo", records[0].meta.id)
            self.assertIsNotNone(records[0].release)
            assert records[0].release is not None
            self.assertEqual(1, records[0].release.versionCode)
            self.assertTrue((apps / "demo" / "demo.apk").is_file())

            catalog = build_catalog(apps)
            self.assertEqual(1, len(catalog["apps"]))
            self.assertEqual(
                "yandex-disk:/apps/demo/version.json",
                catalog["apps"][0]["manifest"],
            )

            apk2 = Path(tmp) / "demo-v2.apk"
            apk2.write_bytes(b"apk-bytes-2-longer")
            release = set_apk(
                apps,
                "demo",
                apk2,
                version_code=2,
                version_name="0.2.0",
            )
            self.assertEqual("demo-v2.apk", release.apkFileName)
            self.assertFalse((apps / "demo" / "demo.apk").exists())
            self.assertTrue((apps / "demo" / "demo-v2.apk").is_file())

            out = write_catalog(apps)
            data = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual(1, len(data["apps"]))

            upsert_meta(
                apps,
                AppMeta(
                    id="demo",
                    packageName="vad.dashing.demo",
                    title="Demo Renamed",
                    hu=["a9", "a10"],
                ),
            )
            write_catalog(apps)
            self.assertEqual(
                "Demo Renamed",
                json.loads((apps / "catalog.json").read_text(encoding="utf-8"))["apps"][0]["title"],
            )

            icon = Path(tmp) / "logo.png"
            icon.write_bytes(b"\x89PNG\r\n\x1a\nfake")
            set_icon(apps, "demo", icon)
            catalog2 = json.loads((apps / "catalog.json").read_text(encoding="utf-8"))
            self.assertEqual(
                "yandex-disk:/apps/demo/icon.png",
                catalog2["apps"][0]["icon"],
            )
            self.assertTrue((apps / "demo" / "icon.png").is_file())

            delete_app(apps, "demo")
            self.assertEqual([], scan_apps(apps))
            self.assertFalse((apps / "demo").exists())

    def test_detect_flavor_from_filename(self) -> None:
        self.assertEqual("ru", detect_flavor_from_filename("tbox-monitor-1.0-ru-release.apk"))
        self.assertEqual("ru", detect_flavor_from_filename("store-0.1.1-ru-release.apk"))
        self.assertEqual("en", detect_flavor_from_filename("app-en.apk"))
        self.assertEqual("ru", detect_flavor_from_filename("store_0.1.0_ru_debug.apk"))
        self.assertIsNone(detect_flavor_from_filename("camd.apk"))

    def test_set_apk_keeps_other_flavor(self) -> None:
        if not DCL_APK.is_file():
            self.skipTest("DclInstall.apk missing")
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            upsert_meta(
                apps,
                AppMeta(
                    id="demo",
                    packageName="vad.dashing.dclinstall",
                    title="Demo",
                    hu=["a9"],
                ),
            )
            ru_src = Path(tmp) / "demo-ru.apk"
            en_src = Path(tmp) / "demo-en.apk"
            ru_src.write_bytes(DCL_APK.read_bytes())
            en_src.write_bytes(DCL_APK.read_bytes())
            set_apk(apps, "demo", ru_src, flavor="ru", allow_cert_change=True)
            set_apk(apps, "demo", en_src, flavor="en", allow_cert_change=True)
            releases = parse_all_releases(apps / "demo" / "version.json")
            flavors = sorted(r.flavor for r in releases)
            self.assertEqual(["en", "ru"], flavors)
            self.assertTrue((apps / "demo" / "demo-ru.apk").is_file())
            self.assertTrue((apps / "demo" / "demo-en.apk").is_file())

    def test_read_apk_info_from_manifest(self) -> None:
        if not DCL_APK.is_file():
            self.skipTest("DclInstall.apk missing")
        info = read_apk_info(DCL_APK)
        self.assertEqual("vad.dashing.dclinstall", info.packageName)
        self.assertEqual(DCL_CODE, info.versionCode)
        self.assertEqual(DCL_NAME, info.versionName)
        self.assertTrue(info.source in ("aapt", "axml"))
        self.assertIn("android.permission.READ_EXTERNAL_STORAGE", info.usesPermissions)
        self.assertIn("android.permission.WRITE_EXTERNAL_STORAGE", info.usesPermissions)

    def test_grant_permissions_classify_and_catalog_round_trip(self) -> None:
        classified = classify_manifest_permissions(
            [
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.SYSTEM_ALERT_WINDOW",
                "android.permission.RECEIVE_BOOT_COMPLETED",
                "android.permission.GET_APP_OPS_STATS",
                "android.permission.BLUETOOTH_PRIVILEGED",
                "android.permission.MANAGE_ACTIVITY_STACKS",
                "android.permission.ACTIVITY_EMBEDDING",
            ],
        )
        self.assertEqual(
            [
                {"kind": "pm", "name": "android.permission.READ_EXTERNAL_STORAGE"},
                {"kind": "appops", "name": "SYSTEM_ALERT_WINDOW"},
                {"kind": "pm", "name": "android.permission.MANAGE_ACTIVITY_STACKS"},
                {"kind": "pm", "name": "android.permission.ACTIVITY_EMBEDDING"},
            ],
            classified,
        )
        parsed = parse_grant_permissions_text(
            "pm android.permission.ACCESS_FINE_LOCATION\n"
            "appops WRITE_SETTINGS\n"
            "android.permission.BLUETOOTH_PRIVILEGED\n"
            "pm android.permission.MANAGE_ACTIVITY_STACKS\n"
            "pm android.permission.GET_APP_OPS_STATS\n",
        )
        self.assertEqual(
            [
                {"kind": "pm", "name": "android.permission.ACCESS_FINE_LOCATION"},
                {"kind": "appops", "name": "WRITE_SETTINGS"},
                {"kind": "pm", "name": "android.permission.MANAGE_ACTIVITY_STACKS"},
            ],
            parsed,
        )
        self.assertEqual(
            classified,
            parse_grant_permissions(classified),
        )

    def test_set_apk_fills_grant_permissions_when_empty(self) -> None:
        if not DCL_APK.is_file():
            self.skipTest("DclInstall.apk missing")
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            upsert_meta(
                apps,
                AppMeta(
                    id="dclinstall",
                    packageName="vad.dashing.dclinstall",
                    title="DCL Install",
                    hu=["a9"],
                ),
            )
            set_apk(apps, "dclinstall", DCL_APK)
            meta = load_meta_map(apps)["dclinstall"]
            names = {(item["kind"], item["name"]) for item in meta.grantPermissions}
            self.assertIn(("pm", "android.permission.READ_EXTERNAL_STORAGE"), names)
            self.assertIn(("pm", "android.permission.WRITE_EXTERNAL_STORAGE"), names)
            self.assertNotIn(("pm", "android.permission.GET_APP_OPS_STATS"), names)
            catalog = build_catalog(apps)
            self.assertEqual(meta.grantPermissions, catalog["apps"][0]["grantPermissions"])
            kept = [{"kind": "pm", "name": "android.permission.CAMERA"}]
            meta.grantPermissions = kept
            upsert_meta(apps, meta)
            set_apk(apps, "dclinstall", DCL_APK, allow_cert_change=True)
            self.assertEqual(kept, load_meta_map(apps)["dclinstall"].grantPermissions)
            filled = fill_grant_permissions_from_apk(apps, "dclinstall")
            filled_names = {(item["kind"], item["name"]) for item in filled}
            self.assertIn(("pm", "android.permission.READ_EXTERNAL_STORAGE"), filled_names)

    def test_set_apk_reads_version_from_apk(self) -> None:
        if not DCL_APK.is_file():
            self.skipTest("DclInstall.apk missing")
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            meta = AppMeta(
                id="dclinstall",
                packageName="vad.dashing.dclinstall",
                title="DCL Install",
                hu=["a9"],
            )
            upsert_meta(apps, meta)
            release = set_apk(apps, "dclinstall", DCL_APK)
            self.assertEqual(DCL_CODE, release.versionCode)
            self.assertEqual(DCL_NAME, release.versionName)
            self.assertTrue((apps / "dclinstall" / DCL_APK.name).is_file())

    def test_extract_icon_and_cert_pin(self) -> None:
        factory = ROOT / "mbcan" / "MB_FactoryMode.apk"
        if not factory.is_file():
            self.skipTest("MB_FactoryMode.apk missing")
        info = read_apk_info(factory)
        self.assertEqual(64, len(info.signingCertSha256))
        with tempfile.TemporaryDirectory() as tmp:
            icon = extract_apk_icon(factory, tmp)
            self.assertIsNotNone(icon)
            assert icon is not None
            self.assertTrue(icon.is_file())
            self.assertGreater(icon.stat().st_size, 0)

            apps = Path(tmp) / "apps"
            apps.mkdir()
            upsert_meta(
                apps,
                AppMeta(
                    id="factory",
                    packageName="com.mengbo.factory",
                    title="Factory",
                    hu=["a9"],
                ),
            )
            set_apk(apps, "factory", factory)
            meta = scan_apps(apps)[0].meta
            self.assertEqual([info.signingCertSha256], meta.signingCertSha256)
            self.assertTrue((apps / "factory" / "icon.png").is_file())

    def test_cert_pin_mismatch_requires_allow(self) -> None:
        if not DCL_APK.is_file():
            self.skipTest("DclInstall.apk missing")
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            upsert_meta(
                apps,
                AppMeta(
                    id="dclinstall",
                    packageName="vad.dashing.dclinstall",
                    title="DCL Install",
                    hu=["a9"],
                    signingCertSha256=["a" * 64],
                ),
            )
            with self.assertRaises(CertPinMismatchError):
                set_apk(apps, "dclinstall", DCL_APK)
            release = set_apk(
                apps,
                "dclinstall",
                DCL_APK,
                allow_cert_change=True,
            )
            self.assertEqual(DCL_CODE, release.versionCode)
            meta = scan_apps(apps)[0].meta
            self.assertEqual(64, len(meta.signingCertSha256[0]))

    def test_set_apk_rejects_package_mismatch(self) -> None:
        if not DCL_APK.is_file():
            self.skipTest("DclInstall.apk missing")
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            upsert_meta(
                apps,
                AppMeta(
                    id="dclinstall",
                    packageName="com.example.other",
                    title="Wrong",
                    hu=["a9"],
                ),
            )
            with self.assertRaises(ValueError):
                set_apk(apps, "dclinstall", DCL_APK)

    def test_changelog_ru_en_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp) / "mqtt"
            folder.mkdir()
            write_changelog(folder, "ru", "0.1.0\n1. Первая версия\n")
            write_changelog(folder, "en", "0.1.0\n1. First release\n")
            self.assertEqual(
                "0.1.0\n1. Первая версия",
                read_changelog(folder, "ru").rstrip(),
            )
            self.assertEqual(
                "0.1.0\n1. First release",
                read_changelog(folder, "en").rstrip(),
            )
            self.assertIsNotNone(find_changelog_file(folder, "ru"))
            self.assertTrue(find_changelog_file(folder, "en").name.endswith("en.txt"))

    def test_missing_package_excluded_from_catalog(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            folder = apps / "orphan"
            folder.mkdir()
            (folder / "version.json").write_text(
                json.dumps(
                    {
                        "schemaVersion": 1,
                        "releases": [
                            {
                                "versionCode": 1,
                                "versionName": "1",
                                "flavor": "ru",
                                "apkFileName": "x.apk",
                                "sha256": "abc",
                            }
                        ],
                    }
                ),
                encoding="utf-8",
            )
            (folder / "x.apk").write_bytes(b"x")
            catalog = build_catalog(apps)
            self.assertEqual([], catalog["apps"])

    def test_removed_keys_absent_from_written_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            apk = Path(tmp) / "demo.apk"
            apk.write_bytes(b"apk")
            add_app(
                apps,
                AppMeta(id="demo", packageName="vad.dashing.demo", title="Demo", hu=["a9"]),
                apk_source=apk,
                version_code=1,
                version_name="0.1.0",
            )
            meta_raw = json.loads((apps / "catalog.meta.json").read_text(encoding="utf-8"))
            catalog = build_catalog(apps)
            version = json.loads((apps / "demo" / "version.json").read_text(encoding="utf-8"))
            for blob in (meta_raw["apps"][0], catalog["apps"][0], version["releases"][0]):
                for key in REMOVED_KEYS:
                    self.assertNotIn(key, blob)

    def test_meta_from_dict_ignores_legacy_and_normalize_hu(self) -> None:
        meta = _meta_from_dict(
            {
                "id": "x",
                "packageName": "p",
                "title": "T",
                "origin": "third-party",
                "verified": False,
                "reviewNotes": "n",
                "category": "tool",
                "copyApkToDownloadsAppId": "other",
                "hu": "A10, junk, a9",
            },
            "x",
        )
        self.assertEqual(["a9", "a10"], meta.hu)
        self.assertEqual([], meta.sections)
        self.assertEqual("", meta.downloadsFolder)
        self.assertEqual(normalize_hu(""), ["a9", "a10"])
        self.assertEqual(normalize_hu(["A9"]), ["a9"])
        self.assertEqual(normalize_hu("a10"), ["a10"])
        self.assertEqual(normalize_hu(["x", "a10", "a9", "a9"]), ["a9", "a10"])

    def test_hu_and_install_mode_labels(self) -> None:
        self.assertEqual("A9 и A10", hu_label(["a9", "a10"]))
        self.assertEqual("Только A9", hu_label(["a9"]))
        self.assertEqual("Только A10", hu_label(["a10"]))
        self.assertEqual(["a9", "a10"], hu_from_label("A9 и A10"))
        self.assertEqual(["a9"], hu_from_label("Только A9"))
        self.assertEqual(["a10"], hu_from_label("Только A10"))
        self.assertEqual(["a9", "a10"], hu_from_label("неизвестно"))
        self.assertEqual("На ГУ", install_mode_label("hu"))
        self.assertEqual("На телефон (QR и Загрузки)", install_mode_label("phone"))
        self.assertEqual("hu", install_mode_from_label("На ГУ"))
        self.assertEqual("phone", install_mode_from_label("На телефон (QR и Загрузки)"))
        self.assertEqual("hu", install_mode_from_label("???") )

        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            apk = Path(tmp) / "p.apk"
            apk.write_bytes(b"p")
            add_app(
                apps,
                AppMeta(
                    id="phone-app",
                    packageName="vad.dashing.phone",
                    title="Phone",
                    installMode="phone",
                ),
                apk_source=apk,
                version_code=1,
                version_name="1",
            )
            add_app(
                apps,
                AppMeta(
                    id="hu-app",
                    packageName="vad.dashing.hu",
                    title="HU",
                    installMode="hu",
                ),
                apk_source=apk,
                version_code=1,
                version_name="1",
            )
            catalog = build_catalog(apps)
            by_id = {a["id"]: a for a in catalog["apps"]}
            self.assertEqual("phone", by_id["phone-app"]["installMode"])
            self.assertNotIn("installMode", by_id["hu-app"])

    def test_sections_crud_and_catalog(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            s1 = add_section(apps, "Приложения", "Apps")
            self.assertEqual("s1", s1.id)
            s2 = add_section(apps, "Инструменты", "Tools")
            self.assertEqual("s2", s2.id)
            update_section(apps, s1.id, "Apps RU", "Apps")
            move_section(apps, s2.id, -1)
            sections = load_sections(apps)
            self.assertEqual(["s2", "s1"], [s.id for s in sections])

            apk = Path(tmp) / "a.apk"
            apk.write_bytes(b"a")
            meta = AppMeta(
                id="demo",
                packageName="vad.dashing.demo",
                title="Demo",
                sections=["s1", "missing", "s2"],
            )
            add_app(apps, meta, apk_source=apk, version_code=1, version_name="1")
            # upsert drops unknown section ids
            loaded = load_meta_map(apps)["demo"]
            self.assertEqual(["s1", "s2"], loaded.sections)

            catalog = build_catalog(apps)
            self.assertEqual(
                ["schemaVersion", "publishedAt", "sections", "apps"],
                list(catalog.keys()),
            )
            meta_raw = json.loads((apps / "catalog.meta.json").read_text(encoding="utf-8"))
            self.assertEqual(["sections", "apps"], list(meta_raw.keys()))
            self.assertEqual(["s2", "s1"], [s["id"] for s in catalog["sections"]])
            self.assertEqual(["s1", "s2"], catalog["apps"][0]["sections"])

            # save_meta_map(None) keeps sections
            metas = load_meta_map(apps)
            save_meta_map(apps, metas)
            self.assertEqual(2, len(load_sections(apps)))

            detached = delete_section(apps, "s1")
            self.assertEqual(1, detached)
            self.assertEqual(["s2"], load_meta_map(apps)["demo"].sections)
            self.assertEqual(["s2"], [s.id for s in load_sections(apps)])

    def test_card_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            apk = Path(tmp) / "demo.apk"
            apk.write_bytes(b"apk")
            add_app(
                apps,
                AppMeta(id="demo", packageName="vad.dashing.demo", title="Demo App"),
                apk_source=apk,
                version_code=1,
                version_name="1",
            )
            f1 = Path(tmp) / "readme.txt"
            f1.write_text("hello", encoding="utf-8")
            f2 = Path(tmp) / "extra.bin"
            f2.write_bytes(b"\x00\x01")
            added = add_download_files(apps, "demo", [f1, f2])
            self.assertEqual(2, len(added))
            self.assertTrue((apps / "demo" / "files" / "readme.txt").is_file())
            meta = load_meta_map(apps)["demo"]
            self.assertEqual("Demo App", meta.downloadsFolder)
            self.assertEqual(2, len(meta.downloadFiles))

            with self.assertRaises(FileExistsError):
                add_download_files(apps, "demo", [f1], replace=False)
            upper_dir = Path(tmp) / "upper"
            upper_dir.mkdir()
            f1_upper = upper_dir / "README.TXT"
            f1_upper.write_text("other", encoding="utf-8")
            with self.assertRaises(FileExistsError) as clash:
                add_download_files(apps, "demo", [f1_upper], replace=False)
            self.assertIn("README.TXT", str(clash.exception))
            old_sha = next(f.sha256 for f in meta.downloadFiles if f.name == "readme.txt")
            f1.write_text("hello2", encoding="utf-8")
            replaced = add_download_files(apps, "demo", [f1], replace=True)
            self.assertEqual(1, len(replaced))
            meta = load_meta_map(apps)["demo"]
            self.assertEqual(2, len(meta.downloadFiles))
            readme_entry = next(f for f in meta.downloadFiles if f.name == "readme.txt")
            self.assertNotEqual(old_sha, readme_entry.sha256)
            self.assertEqual(6, readme_entry.sizeBytes)
            with self.assertRaises(ValueError):
                validate_downloads_folder("a:b")
            with self.assertRaises(ValueError):
                validate_downloads_folder("name.")

            with self.assertRaises(ValueError):
                validate_download_file_name("../x")
            with self.assertRaises(ValueError):
                validate_download_file_name(".hidden")
            with self.assertRaises(ValueError):
                validate_download_file_name("x.part")
            with self.assertRaises(ValueError):
                validate_downloads_folder("../bad")
            with self.assertRaises(ValueError):
                validate_downloads_folder(".")

            # Missing / size-changed → excluded from catalog + download_problems
            (apps / "demo" / "files" / "extra.bin").unlink()
            readme = apps / "demo" / "files" / "readme.txt"
            readme.write_text("changed-size!!!!", encoding="utf-8")
            records = scan_apps(apps)
            problems = records[0].download_problems
            self.assertTrue(any("нет файла extra.bin" in p for p in problems))
            self.assertTrue(any("readme.txt" in p and "изменён" in p for p in problems))
            catalog = build_catalog(apps)
            self.assertNotIn("downloads", catalog["apps"][0])

            # Restore and remove
            add_download_files(apps, "demo", [f1, f2], replace=True)
            remove_download_files(apps, "demo", ["readme.txt"])
            meta = load_meta_map(apps)["demo"]
            self.assertEqual(["extra.bin"], [f.name for f in meta.downloadFiles])
            self.assertFalse((apps / "demo" / "files" / "readme.txt").exists())

            # Folder required when files exist
            meta.downloadsFolder = ""
            with self.assertRaises(ValueError):
                upsert_meta(apps, meta)

    def test_migration_legacy_fixture(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            # Build a legacy meta from the old shape (reintroduce legacy keys).
            legacy_apps = [
                {
                    "id": "demo-app",
                    "packageName": "vad.dashing.demo",
                    "title": "Demo",
                    "publisher": "TBox",
                    "origin": "first-party",
                    "hu": ["a9"],
                    "category": "app",
                    "verified": True,
                },
                {
                    "id": "dclinstall",
                    "packageName": "vad.dashing.dclinstall",
                    "title": "DCL Install",
                    "publisher": "TBox",
                    "origin": "first-party",
                    "hu": ["a9"],
                    "category": "tool",
                    "verified": True,
                    "copyApkToDownloadsAppId": "dcl-launcher",
                },
                {
                    "id": "hidden",
                    "packageName": "vad.dashing.hidden",
                    "title": "Hidden",
                    "publisher": "TBox",
                    "origin": "third-party",
                    "hu": ["a9"],
                    "category": "app",
                    "verified": False,
                    "reviewNotes": "skip",
                },
                {
                    "id": "dcl-launcher",
                    "packageName": "ras.dashing.tbox.launcher",
                    "title": "DCL Launcher",
                    "publisher": "DCL",
                    "origin": "third-party",
                    "hu": ["a9"],
                    "category": "app",
                    "verified": True,
                },
            ]
            (apps / "catalog.meta.json").write_text(
                json.dumps({"apps": legacy_apps}, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            # Target APKs for sidecar
            launcher = apps / "dcl-launcher"
            launcher.mkdir()
            ru = launcher / "dcl-launcher-0.0.1-ru.apk"
            en = launcher / "dcl-launcher-0.0.1-en.apk"
            ru.write_bytes(b"ru-apk")
            en.write_bytes(b"en-apk")
            (launcher / "version.json").write_text(
                json.dumps(
                    {
                        "schemaVersion": 1,
                        "releases": [
                            {
                                "versionCode": 1,
                                "versionName": "0.0.1",
                                "flavor": "ru",
                                "apkFileName": ru.name,
                                "sha256": "a" * 64,
                                "changelog": "старый текст ru",
                            },
                            {
                                "versionCode": 1,
                                "versionName": "0.0.1",
                                "flavor": "en",
                                "apkFileName": en.name,
                                "sha256": "b" * 64,
                                "changelog": "old en text",
                            },
                        ],
                    },
                    ensure_ascii=False,
                    indent=2,
                )
                + "\n",
                encoding="utf-8",
            )
            # Stub version.json for other apps so they appear in catalog
            for app_id in ("demo-app", "dclinstall", "hidden"):
                folder = apps / app_id
                folder.mkdir(exist_ok=True)
                apk = folder / f"{app_id}.apk"
                apk.write_bytes(b"x")
                (folder / "version.json").write_text(
                    json.dumps(
                        {
                            "schemaVersion": 1,
                            "releases": [
                                {
                                    "versionCode": 1,
                                    "versionName": "1",
                                    "flavor": "ru",
                                    "apkFileName": apk.name,
                                    "sha256": "c" * 64,
                                }
                            ],
                        }
                    ),
                    encoding="utf-8",
                )

            report = migrate_legacy_catalog(apps)
            self.assertTrue(report.changed)
            self.assertIn("hidden", report.unverified_ids)
            self.assertIn("app", report.category_sections)
            self.assertIn("tool", report.category_sections)
            self.assertIn("dclinstall", report.sidecar_files)
            self.assertTrue(any("changelog.ru.txt" in p for p in report.changelog_files))
            self.assertIn("dcl-launcher", report.version_json_stripped)
            summary = report.summary_lines()
            self.assertTrue(summary[0].startswith("Были скрыты (Проверено = нет)"))
            self.assertIn("hidden", summary[0])
            self.assertTrue(any("после обновления dcl-launcher" in line for line in summary))
            self.assertTrue((apps / "dcl-launcher" / "changelog.en.txt").is_file())

            meta_raw = json.loads((apps / "catalog.meta.json").read_text(encoding="utf-8"))
            self.assertEqual(
                ["app", "tool"],
                [s["id"] for s in meta_raw["sections"]],
            )
            for app in meta_raw["apps"]:
                for key in REMOVED_KEYS:
                    self.assertNotIn(key, app)
            dcl = next(a for a in meta_raw["apps"] if a["id"] == "dclinstall")
            self.assertEqual(["tool"], dcl["sections"])
            self.assertEqual("DCL Launcher", dcl["downloads"]["folder"])
            self.assertEqual(2, len(dcl["downloads"]["files"]))
            self.assertTrue((apps / "dclinstall" / "files" / ru.name).is_file())
            self.assertTrue((apps / "dclinstall" / "files" / en.name).is_file())

            changelog_ru = (apps / "dcl-launcher" / "changelog.ru.txt").read_text(encoding="utf-8")
            self.assertIn("старый текст", changelog_ru)
            version = json.loads((apps / "dcl-launcher" / "version.json").read_text(encoding="utf-8"))
            for rel in version["releases"]:
                self.assertNotIn("changelog", rel)

            # Existing changelog file is not overwritten
            write_changelog(apps / "dcl-launcher", "ru", "keep me")
            # Re-add changelog key to force strip path again — migration should not overwrite file
            version["releases"][0]["changelog"] = "ignored"
            (apps / "dcl-launcher" / "version.json").write_text(
                json.dumps(version, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            # Second full run on already-migrated meta (no legacy keys) → changed may be True
            # only due to the re-added changelog key strip; then third run is clean.
            report2 = migrate_legacy_catalog(apps)
            self.assertIn("dcl-launcher", report2.version_json_stripped)
            self.assertEqual("keep me", read_changelog(apps / "dcl-launcher", "ru").strip())

            meta_before = (apps / "catalog.meta.json").read_bytes()
            report3 = migrate_legacy_catalog(apps)
            self.assertFalse(report3.changed)
            self.assertEqual(meta_before, (apps / "catalog.meta.json").read_bytes())

    def test_upsert_meta_keeps_download_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            apk = Path(tmp) / "demo.apk"
            apk.write_bytes(b"apk")
            add_app(
                apps,
                AppMeta(id="demo", packageName="vad.dashing.demo", title="Demo"),
                apk_source=apk,
                version_code=1,
                version_name="1",
            )
            f1 = Path(tmp) / "a.txt"
            f1.write_text("a", encoding="utf-8")
            add_download_files(apps, "demo", [f1])
            meta = load_meta_map(apps)["demo"]
            self.assertEqual(1, len(meta.downloadFiles))
            # Simulate form save that deepcopy's and only overrides form fields.
            meta.title = "Demo 2"
            upsert_meta(apps, meta)
            again = load_meta_map(apps)["demo"]
            self.assertEqual("Demo 2", again.title)
            self.assertEqual(1, len(again.downloadFiles))
            self.assertEqual("a.txt", again.downloadFiles[0].name)


class AppStoreDualRootTest(unittest.TestCase):
    def test_settings_persist_both_paths(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "cfg" / "appstore_manager.json"
            yandex = r"D:\YandexDisk\AppStore каталог"
            mail = r"E:\Mail.ru Cloud\AppStore"
            save_manager_settings(
                ManagerSettings(yandex_root=yandex, mail_root=mail),
                path,
            )
            loaded = load_manager_settings(path)
            self.assertEqual(yandex, loaded.yandex_root)
            self.assertEqual(mail, loaded.mail_root)
            raw = json.loads(path.read_text(encoding="utf-8"))
            self.assertEqual(["mailHold", "mailRoot", "yandexRoot"], sorted(raw))
            self.assertEqual([], loaded.mail_hold)
            self.assertIn("каталог", path.read_text(encoding="utf-8"))

            save_manager_settings(
                ManagerSettings(yandex_root=yandex, mail_root=r"F:\Другой\AppStore"),
                path,
            )
            again = load_manager_settings(path)
            self.assertEqual(yandex, again.yandex_root)
            self.assertEqual(r"F:\Другой\AppStore", again.mail_root)

            missing = load_manager_settings(Path(tmp) / "no-such.json")
            self.assertEqual("", missing.yandex_root)
            self.assertEqual("", missing.mail_root)

            path.write_text("{not json", encoding="utf-8")
            broken = load_manager_settings(path)
            self.assertEqual("", broken.yandex_root)
            self.assertEqual("", broken.mail_root)

            path.write_text(
                json.dumps({"yandexRoot": 12, "mailRoot": None}),
                encoding="utf-8",
            )
            coerced = load_manager_settings(path)
            self.assertEqual("", coerced.yandex_root)
            self.assertEqual("", coerced.mail_root)
            self.assertEqual([], coerced.mail_hold)

    def test_settings_round_trip_mail_hold(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "appstore_manager.json"
            save_manager_settings(
                ManagerSettings(
                    yandex_root=r"D:\Yandex",
                    mail_root=r"E:\Mail",
                    mail_hold=["release", "nope", "release", "dev"],
                ),
                path,
            )
            loaded = load_manager_settings(path)
            self.assertEqual(["release", "dev"], loaded.mail_hold)
            raw = json.loads(path.read_text(encoding="utf-8"))
            self.assertEqual(["release", "dev"], raw["mailHold"])

            path.write_text(
                json.dumps({"yandexRoot": r"D:\Yandex", "mailRoot": r"E:\Mail"}),
                encoding="utf-8",
            )
            self.assertEqual([], load_manager_settings(path).mail_hold)
            path.write_text(json.dumps({"mailHold": "release"}), encoding="utf-8")
            self.assertEqual([], load_manager_settings(path).mail_hold)

    def test_default_settings_path_uses_appdata(self) -> None:
        import os

        with tempfile.TemporaryDirectory() as tmp:
            old = os.environ.get("APPDATA")
            os.environ["APPDATA"] = str(Path(tmp) / "AppData")
            try:
                found = default_settings_path()
            finally:
                if old is None:
                    os.environ.pop("APPDATA", None)
                else:
                    os.environ["APPDATA"] = old
            self.assertEqual(
                Path(tmp) / "AppData" / "TBox" / "appstore_manager.json",
                found,
            )

    def test_apply_catalog_copies_tree_and_drops_obsolete(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            yandex = root / "Yandex" / "AppStore"
            mail = root / "Mail" / "AppStore"
            apps = yandex / "release" / "apps"
            demo = apps / "demo"
            demo.mkdir(parents=True)
            (demo / "version.json").write_text('{"schemaVersion": 1}\n', encoding="utf-8")
            (demo / "demo-2.apk").write_bytes(b"new-apk-bytes")
            files = demo / "files"
            files.mkdir()
            (files / "keep.txt").write_text("keep", encoding="utf-8")
            (apps / "catalog.meta.json").write_text('{"apps": []}\n', encoding="utf-8")
            (apps / "catalog.json").write_text('{"publishedAt": "same"}\n', encoding="utf-8")
            (apps / "empty-slot").mkdir()

            dest_apps = mail / "release" / "apps"
            stale_demo = dest_apps / "demo"
            stale_demo.mkdir(parents=True)
            (stale_demo / "demo-1.apk").write_bytes(b"old-apk")
            # Same length as new-apk-bytes so equality is by hash, not size.
            (stale_demo / "demo-2.apk").write_bytes(b"old-apk-bytes")
            now = time.time()
            os.utime(demo / "demo-2.apk", (now, now))
            os.utime(stale_demo / "demo-2.apk", (now - 30, now - 30))
            (stale_demo / "version.json").write_text("old", encoding="utf-8")
            (stale_demo / "files").mkdir()
            (stale_demo / "files" / "keep.txt").write_text("keep", encoding="utf-8")
            (stale_demo / "files" / "stale.txt").write_text("gone", encoding="utf-8")
            retired = dest_apps / "retired"
            retired.mkdir()
            (retired / "old.apk").write_bytes(b"retired")
            (dest_apps / "extra.txt").write_text("extra", encoding="utf-8")
            (mail / "dev" / "apps").mkdir(parents=True)
            dev_keep = mail / "dev" / "apps" / "keep.txt"
            dev_keep.write_text("dev-only", encoding="utf-8")

            source_before = {
                path.relative_to(apps).as_posix(): path.read_bytes()
                for path in apps.rglob("*")
                if path.is_file()
            }
            reports = apply_catalog_to_roots(apps, [yandex, mail])
            self.assertEqual(1, len(reports))
            removed = set(reports[0].removed)
            self.assertIn("demo/demo-1.apk", removed)
            self.assertIn("demo/files/stale.txt", removed)
            self.assertIn("retired/old.apk", removed)
            self.assertIn("extra.txt", removed)
            self.assertIn("demo/demo-2.apk", reports[0].copied)
            self.assertNotIn("demo/files/keep.txt", reports[0].copied)

            self.assertFalse((dest_apps / "demo" / "demo-1.apk").exists())
            self.assertFalse((dest_apps / "retired").exists())
            self.assertFalse((dest_apps / "extra.txt").exists())
            self.assertFalse((dest_apps / "demo" / "files" / "stale.txt").exists())
            self.assertEqual(b"new-apk-bytes", (dest_apps / "demo" / "demo-2.apk").read_bytes())
            self.assertEqual(b"keep", (dest_apps / "demo" / "files" / "keep.txt").read_bytes())
            self.assertEqual(
                (apps / "catalog.json").read_bytes(),
                (dest_apps / "catalog.json").read_bytes(),
            )
            self.assertTrue((dest_apps / "empty-slot").is_dir())
            self.assertEqual("dev-only", dev_keep.read_text(encoding="utf-8"))
            source_after = {
                path.relative_to(apps).as_posix(): path.read_bytes()
                for path in apps.rglob("*")
                if path.is_file()
            }
            self.assertEqual(source_before, source_after)

            again = apply_catalog_to_roots(apps, [yandex, mail])
            self.assertEqual([], again[0].copied)
            self.assertEqual([], again[0].removed)

    def test_set_apk_rewrite_removes_previous_apk_on_second_root(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            yandex_apps = root / "yandex" / "release" / "apps"
            mail_root = root / "mail"
            yandex_apps.mkdir(parents=True)
            upsert_meta(
                yandex_apps,
                AppMeta(id="demo", packageName="vad.dashing.demo", title="Demo", hu=["a9"]),
            )
            first = root / "demo-1.apk"
            second = root / "demo-2.apk"
            first.write_bytes(b"apk-v1")
            second.write_bytes(b"apk-v2-longer")
            set_apk(
                yandex_apps,
                "demo",
                first,
                version_code=1,
                version_name="1",
                flavor="ru",
                extract_icon_from_apk=False,
            )
            apply_catalog_to_roots(yandex_apps, [yandex_apps.parent.parent, mail_root])
            self.assertTrue((mail_root / "release" / "apps" / "demo" / "demo-1.apk").is_file())

            set_apk(
                yandex_apps,
                "demo",
                second,
                version_code=2,
                version_name="2",
                flavor="ru",
                extract_icon_from_apk=False,
            )
            self.assertFalse((yandex_apps / "demo" / "demo-1.apk").exists())
            reports = apply_catalog_to_roots(yandex_apps, [yandex_apps.parent.parent, mail_root])
            dest = mail_root / "release" / "apps"
            self.assertFalse((dest / "demo" / "demo-1.apk").exists())
            self.assertEqual(b"apk-v2-longer", (dest / "demo" / "demo-2.apk").read_bytes())
            self.assertTrue(any(name.endswith("demo-1.apk") for name in reports[0].removed))

            delete_app(yandex_apps, "demo", remove_files=True)
            apply_catalog_to_roots(yandex_apps, [yandex_apps.parent.parent, mail_root])
            self.assertFalse((dest / "demo").exists())
            self.assertFalse((yandex_apps / "demo").exists())

    def test_apply_refuses_to_wipe_when_source_is_empty(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "empty-apps"
            dest = Path(tmp) / "mail-apps"
            source.mkdir()
            dest.mkdir()
            kept = dest / "catalog.json"
            kept.write_text("real", encoding="utf-8")
            with self.assertRaises(RuntimeError):
                mirror_apps_tree(source, dest)
            self.assertEqual("real", kept.read_text(encoding="utf-8"))

    def test_apply_appstore_root_skips_channel_without_catalog(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            yandex = Path(tmp) / "yandex"
            mail = Path(tmp) / "mail"
            release = yandex / "release" / "apps"
            release.mkdir(parents=True)
            (release / "catalog.json").write_text("{}\n", encoding="utf-8")
            (yandex / "dev" / "apps").mkdir(parents=True)
            mail_dev = mail / "dev" / "apps" / "local.txt"
            mail_dev.parent.mkdir(parents=True)
            mail_dev.write_text("leave-me", encoding="utf-8")

            reports = apply_appstore_root(yandex, [yandex, mail])
            self.assertEqual(1, len(reports))
            self.assertTrue((mail / "release" / "apps" / "catalog.json").is_file())
            self.assertEqual("leave-me", mail_dev.read_text(encoding="utf-8"))

    def test_nested_destination_is_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "apps"
            source.mkdir()
            (source / "catalog.json").write_text("{}\n", encoding="utf-8")
            nested = source / "nested"
            nested.mkdir()
            with self.assertRaises(RuntimeError):
                mirror_apps_tree(source, nested)

    def test_flat_root_is_not_treated_as_apps_dir(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            yandex = Path(tmp) / "YandexDisk"
            mail = Path(tmp) / "MailAppStore"
            (yandex / "Docs").mkdir(parents=True)
            (yandex / "Docs" / "taxes.pdf").write_bytes(b"pdf")
            (mail / "photos").mkdir(parents=True)
            (mail / "photos" / "car.jpg").write_bytes(b"jpg")
            apps = mail / "release" / "apps"
            (apps / "monitor").mkdir(parents=True)
            (apps / "catalog.json").write_text("{}\n", encoding="utf-8")
            (apps / "monitor" / "tbox.apk").write_bytes(b"apk")

            with self.assertRaises(RuntimeError) as caught:
                apply_catalog_to_roots(yandex, [yandex, mail])
            self.assertIn("release", str(caught.exception))
            self.assertEqual([], apply_appstore_root(yandex, [yandex, mail]))
            self.assertEqual(b"jpg", (mail / "photos" / "car.jpg").read_bytes())
            self.assertEqual(b"apk", (apps / "monitor" / "tbox.apk").read_bytes())
            self.assertTrue((apps / "catalog.json").is_file())
            self.assertFalse((mail / "Docs").exists())

            with self.assertRaises(RuntimeError) as channel:
                resolve_channel_apps_dir(yandex, "release")
            self.assertEqual(
                "В папке нет release\\ или dev\\ — выберите корень AppStore",
                str(channel.exception),
            )
            self.assertTrue((yandex / "Docs" / "taxes.pdf").is_file())

    def test_channel_mirror_leaves_files_outside_apps(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            yandex = Path(tmp) / "Yandex" / "AppStore"
            mail = Path(tmp) / "Mail" / "AppStore"
            apps = yandex / "release" / "apps"
            apps.mkdir(parents=True)
            (apps / "catalog.json").write_text('{"n":1}\n', encoding="utf-8")
            (mail / "photos").mkdir(parents=True)
            (mail / "photos" / "car.jpg").write_bytes(b"jpg")
            stale = mail / "release" / "apps"
            stale.mkdir(parents=True)
            (stale / "old.txt").write_text("old", encoding="utf-8")

            apply_catalog_to_roots(apps, [yandex, mail])
            self.assertEqual(b"jpg", (mail / "photos" / "car.jpg").read_bytes())
            self.assertFalse((stale / "old.txt").exists())
            self.assertEqual('{"n":1}\n', (stale / "catalog.json").read_text(encoding="utf-8"))

    def test_empty_root_creates_both_channels(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            root.mkdir()
            apps = resolve_channel_apps_dir(root, "dev")
            self.assertEqual((root / "dev" / "apps").resolve(), apps)
            self.assertTrue((root / "release" / "apps").is_dir())

    def test_same_size_and_mtime_skips_hash(self) -> None:
        def touch(path: Path, mtime_ns: int) -> None:
            os.utime(path, ns=(mtime_ns, mtime_ns))

        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "src"
            dest = Path(tmp) / "dst"
            source.mkdir()
            dest.mkdir()
            src_file = source / "catalog.json"
            dst_file = dest / "catalog.json"
            fine = 1_700_000_000_500_000_000
            src_file.write_bytes(b"new-apk-bytes")
            dst_file.write_bytes(b"old-apk-bytes")
            touch(src_file, fine)
            touch(dst_file, fine)
            report = mirror_apps_tree(source, dest)
            self.assertEqual([], report.copied)
            self.assertEqual(b"old-apk-bytes", dst_file.read_bytes())

            touch(dst_file, fine - 1_000_000_000)
            report = mirror_apps_tree(source, dest)
            self.assertEqual(["catalog.json"], report.copied)
            self.assertEqual(b"new-apk-bytes", dst_file.read_bytes())

            dst_file.write_bytes(b"old-apk-bytes")
            whole = 1_700_000_000_000_000_000
            touch(src_file, whole)
            touch(dst_file, whole - 1_000_000_000)
            report = mirror_apps_tree(source, dest)
            self.assertEqual([], report.copied)
            self.assertEqual(b"old-apk-bytes", dst_file.read_bytes())

            touch(dst_file, whole - 30_000_000_000)
            report = mirror_apps_tree(source, dest)
            self.assertEqual(["catalog.json"], report.copied)
            self.assertEqual(b"new-apk-bytes", dst_file.read_bytes())

    def test_partial_files_are_not_copied_and_dest_leftovers_are_removed(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "src"
            dest = Path(tmp) / "dst"
            source.mkdir()
            dest.mkdir()
            (source / "catalog.json").write_text("{}\n", encoding="utf-8")
            (source / "crash.apk.tboxpart").write_bytes(b"crash")
            (dest / "leftover.apk.tboxpart").write_bytes(b"leftover")
            (dest / "gone.txt").write_text("x", encoding="utf-8")
            report = mirror_apps_tree(source, dest)
            self.assertFalse((dest / "leftover.apk.tboxpart").exists())
            self.assertFalse((dest / "crash.apk.tboxpart").exists())
            self.assertFalse((dest / "gone.txt").exists())
            self.assertTrue((dest / "catalog.json").is_file())
            self.assertNotIn("crash.apk.tboxpart", report.copied)
            self.assertIn("leftover.apk.tboxpart", report.removed)

    def test_classify_dest_files_treats_case_rename_separately(self) -> None:
        original = os.path.normcase
        os.path.normcase = str.casefold
        try:
            renames, obsolete = classify_dest_files(
                {"demo/foo.apk"},
                {"demo/Foo.apk", "extra.txt"},
            )
        finally:
            os.path.normcase = original
        self.assertEqual(["demo/Foo.apk"], renames)
        self.assertEqual(["extra.txt"], obsolete)

    def test_case_rename_is_unlinked_before_copy(self) -> None:
        original = os.path.normcase
        os.path.normcase = str.casefold
        try:
            with tempfile.TemporaryDirectory() as tmp:
                source = Path(tmp) / "src"
                dest = Path(tmp) / "dst"
                (source / "demo").mkdir(parents=True)
                (source / "demo" / "foo.apk").write_bytes(b"new-name")
                (dest / "demo").mkdir(parents=True)
                (dest / "demo" / "Foo.apk").write_bytes(b"OLD-NAME")
                (dest / "extra.txt").write_bytes(b"x")
                report = mirror_apps_tree(source, dest)
                self.assertEqual(b"new-name", (dest / "demo" / "foo.apk").read_bytes())
                self.assertFalse((dest / "demo" / "Foo.apk").exists())
                self.assertFalse((dest / "extra.txt").exists())
                self.assertNotIn("demo/Foo.apk", report.removed)
                self.assertIn("extra.txt", report.removed)
        finally:
            os.path.normcase = original

    def _published_mail(self, root: Path) -> Path:
        apps = root / "release" / "apps"
        (apps / "monitor").mkdir(parents=True)
        (apps / "catalog.json").write_text('{"real":1}\n', encoding="utf-8")
        (apps / "monitor" / "version.json").write_text("{}\n", encoding="utf-8")
        (apps / "monitor" / "tbox-1.2.apk").write_bytes(b"apk" * 100)
        return apps

    def test_seed_only_yandex_does_not_wipe_published_mail(self) -> None:
        """Repro E: picking an empty Yandex folder must not replace Mail.ru."""
        with tempfile.TemporaryDirectory() as tmp:
            yandex = Path(tmp) / "Yandex" / "AppStore"
            mail = Path(tmp) / "Mail" / "AppStore"
            apps = yandex / "release" / "apps"
            apps.mkdir(parents=True)
            (apps / "catalog.meta.json").write_text('{"apps":[]}\n', encoding="utf-8")
            published = self._published_mail(mail)
            before = {
                path.relative_to(mail).as_posix(): path.read_bytes()
                for path in mail.rglob("*")
                if path.is_file()
            }

            reports = apply_appstore_root(yandex, [yandex, mail])
            self.assertEqual([], reports)
            after = {
                path.relative_to(mail).as_posix(): path.read_bytes()
                for path in mail.rglob("*")
                if path.is_file()
            }
            self.assertEqual(before, after)

            with self.assertRaises(RuntimeError) as caught:
                apply_catalog_to_roots(apps, [yandex, mail])
            self.assertIn("Mail.ru не тронута", str(caught.exception))
            self.assertEqual(b"apk" * 100, (published / "monitor" / "tbox-1.2.apk").read_bytes())
            self.assertTrue((published / "catalog.json").is_file())

    def test_empty_yandex_channel_does_not_wipe_published_mail(self) -> None:
        """Repro E2: a re-synced empty Yandex folder must not delete Mail.ru."""
        with tempfile.TemporaryDirectory() as tmp:
            yandex = Path(tmp) / "Yandex" / "AppStore"
            mail = Path(tmp) / "Mail" / "AppStore"
            (yandex / "release" / "apps").mkdir(parents=True)
            (yandex / "dev" / "apps").mkdir(parents=True)
            published = self._published_mail(mail)
            before = sorted(
                path.relative_to(mail).as_posix() for path in mail.rglob("*") if path.is_file()
            )

            reports = apply_appstore_root(yandex, [yandex, mail])
            self.assertEqual([], reports)
            after = sorted(
                path.relative_to(mail).as_posix() for path in mail.rglob("*") if path.is_file()
            )
            self.assertEqual(before, after)
            self.assertEqual('{"real":1}\n', (published / "catalog.json").read_text(encoding="utf-8"))

            (yandex / "release" / "apps" / "catalog.meta.json").write_text(
                '{"apps":[{"id":"tbox-store"}]}\n',
                encoding="utf-8",
            )
            reports = apply_appstore_root(yandex, [yandex, mail])
            self.assertEqual([], reports)
            again = sorted(
                path.relative_to(mail).as_posix() for path in mail.rglob("*") if path.is_file()
            )
            self.assertEqual(before, again)
            self.assertTrue((published / "monitor" / "version.json").is_file())

    def test_published_channel_still_copies_out_of_band_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            yandex = Path(tmp) / "Yandex" / "AppStore"
            mail = Path(tmp) / "Mail" / "AppStore"
            apps = yandex / "release" / "apps"
            apps.mkdir(parents=True)
            (apps / "catalog.json").write_text('{"n":1}\n', encoding="utf-8")
            (apps / "extra.txt").write_text("new on yandex", encoding="utf-8")
            dest = mail / "release" / "apps"
            dest.mkdir(parents=True)
            (dest / "catalog.json").write_text('{"n":1}\n', encoding="utf-8")

            apply_appstore_root(yandex, [yandex, mail])
            self.assertEqual(
                "new on yandex",
                (dest / "extra.txt").read_text(encoding="utf-8"),
            )

    def test_skip_channels_leaves_published_mail_intact(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            yandex = Path(tmp) / "Yandex" / "AppStore"
            mail = Path(tmp) / "Mail" / "AppStore"
            apps = yandex / "release" / "apps"
            apps.mkdir(parents=True)
            (apps / "catalog.json").write_text('{"n":1}\n', encoding="utf-8")
            (apps / "catalog.meta.json").write_text('{"apps":[]}\n', encoding="utf-8")
            published = mail / "release" / "apps"
            (published / "monitor").mkdir(parents=True)
            (published / "catalog.json").write_text('{"real":1}\n', encoding="utf-8")
            (published / "monitor" / "version.json").write_text("{}\n", encoding="utf-8")
            (published / "monitor" / "tbox-1.2.apk").write_bytes(b"apk" * 100)

            reports = apply_appstore_root(yandex, [yandex, mail], skip_channels=["release"])
            self.assertEqual([], reports)
            self.assertEqual(b"apk" * 100, (published / "monitor" / "tbox-1.2.apk").read_bytes())
            self.assertTrue((published / "monitor" / "version.json").is_file())
            self.assertEqual(
                '{"real":1}\n',
                (published / "catalog.json").read_text(encoding="utf-8"),
            )

            apply_appstore_root(yandex, [yandex, mail])
            self.assertFalse((published / "monitor" / "version.json").exists())
            self.assertEqual('{"n":1}\n', (published / "catalog.json").read_text(encoding="utf-8"))



class AppStoreChannelsRestructureTest(unittest.TestCase):
    def test_normalize_flavor(self) -> None:
        self.assertEqual("ru", normalize_flavor("default"))
        self.assertEqual("ru", normalize_flavor("all"))
        self.assertEqual("ru", normalize_flavor(""))
        self.assertEqual("ru", normalize_flavor("ru"))
        self.assertEqual("en", normalize_flavor("EN"))
        with self.assertRaises(ValueError):
            normalize_flavor("zh")

    def test_migrate_default_flavor_and_dual_write(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            dev = root / "dev" / "apps"
            release.mkdir(parents=True)
            dev.mkdir(parents=True)
            meta = {
                "apps": [
                    {
                        "id": "demo",
                        "packageName": "vad.dashing.demo",
                        "title": "Demo",
                        "hu": ["a9", "a10"],
                    }
                ]
            }
            (release / "catalog.meta.json").write_text(
                json.dumps(meta, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            folder = release / "demo"
            folder.mkdir()
            (folder / "version.json").write_text(
                json.dumps(
                    {
                        "schemaVersion": 1,
                        "releases": [
                            {
                                "versionCode": 1,
                                "versionName": "1.0",
                                "flavor": "default",
                                "apkFileName": "demo.apk",
                                "sha256": "abcd",
                            }
                        ],
                    },
                    indent=2,
                )
                + "\n",
                encoding="utf-8",
            )
            (folder / "demo.apk").write_bytes(b"apk")
            (folder / "icon.png").write_bytes(b"png")
            report = migrate_store_channels(root)
            self.assertTrue(report.changed)
            releases = parse_all_releases(folder / "version.json")
            self.assertEqual(["ru"], [r.flavor for r in releases])
            self.assertTrue((dev / "catalog.json").is_file())
            self.assertTrue((release / "catalog.json").is_file())
            self.assertTrue((dev / "demo" / "version.json").is_file())
            self.assertTrue((dev / "demo" / "icon.png").is_file())
            dual = scan_dual_apps(root)
            demo = next(r for r in dual if r.meta.id == "demo")
            self.assertTrue(demo.has_release_version)
            self.assertTrue(demo.has_dev_version)
            demo_meta = load_meta_map(release)["demo"]
            self.assertEqual("Demo", demo_meta.titleEn)
            self.assertIn("demo", report.locale_fields_filled)
            catalog_apps = json.loads(
                (release / "catalog.json").read_text(encoding="utf-8"),
            )["apps"]
            self.assertEqual("Demo", catalog_apps[0]["titleEn"])
            report2 = migrate_store_channels(root)
            self.assertFalse(report2.changed)

    def test_migrate_locale_fields_copies_ru_to_en(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apps = Path(tmp) / "apps"
            apps.mkdir()
            save_meta_map(
                apps,
                {
                    "demo": AppMeta(
                        id="demo",
                        packageName="vad.dashing.demo",
                        title="Демо",
                        summary="Описание",
                    ),
                    "done": AppMeta(
                        id="done",
                        packageName="vad.dashing.done",
                        title="Готово",
                        titleEn="Done",
                        summary="Текст",
                        summaryEn="Text",
                    ),
                },
            )
            preview = migrate_locale_fields(apps, dry_run=True)
            self.assertEqual(["demo"], preview)
            still = load_meta_map(apps)["demo"]
            self.assertEqual("", still.titleEn)
            self.assertEqual("", still.summaryEn)
            filled = migrate_locale_fields(apps, dry_run=False)
            self.assertEqual(["demo"], filled)
            demo = load_meta_map(apps)["demo"]
            self.assertEqual("Демо", demo.titleEn)
            self.assertEqual("Описание", demo.summaryEn)
            done = load_meta_map(apps)["done"]
            self.assertEqual("Done", done.titleEn)
            self.assertEqual("Text", done.summaryEn)
            self.assertEqual([], migrate_locale_fields(apps, dry_run=False))

    def test_migrate_dry_run_does_not_mutate(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            dev = root / "dev" / "apps"
            release.mkdir(parents=True)
            dev.mkdir(parents=True)
            meta = {
                "apps": [
                    {
                        "id": "demo",
                        "packageName": "vad.dashing.demo",
                        "title": "Demo",
                        "hu": ["a9", "a10"],
                    }
                ]
            }
            (release / "catalog.meta.json").write_text(
                json.dumps(meta, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            folder = release / "demo"
            folder.mkdir()
            version_payload = {
                "schemaVersion": 1,
                "releases": [
                    {
                        "versionCode": 1,
                        "versionName": "1.0",
                        "flavor": "default",
                        "apkFileName": "demo.apk",
                        "sha256": "abcd",
                    }
                ],
            }
            (folder / "version.json").write_text(
                json.dumps(version_payload, indent=2) + "\n",
                encoding="utf-8",
            )
            (folder / "demo.apk").write_bytes(b"apk")
            (folder / "icon.png").write_bytes(b"png")

            def snapshot() -> dict[str, bytes]:
                out: dict[str, bytes] = {}
                for path in sorted(root.rglob("*")):
                    if path.is_file():
                        out[str(path.relative_to(root))] = path.read_bytes()
                return out

            before = snapshot()
            preview = migrate_store_channels(root, dry_run=True)
            self.assertTrue(preview.dry_run)
            self.assertTrue(preview.changed)
            self.assertIn("release/demo", preview.flavors_renamed)
            self.assertEqual(before, snapshot())
            self.assertFalse((dev / "catalog.json").exists())
            self.assertEqual(
                "default",
                json.loads((folder / "version.json").read_text(encoding="utf-8"))[
                    "releases"
                ][0]["flavor"],
            )

            applied = migrate_store_channels(root, dry_run=False)
            self.assertFalse(applied.dry_run)
            self.assertTrue(applied.changed)
            self.assertNotEqual(before, snapshot())
            self.assertEqual(
                ["ru"],
                [r.flavor for r in parse_all_releases(folder / "version.json")],
            )

    def test_migrate_flavor_dedupes_duplicate_ru(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            (root / "dev" / "apps").mkdir(parents=True)
            release.mkdir(parents=True)
            (release / "catalog.meta.json").write_text(
                json.dumps(
                    {
                        "apps": [
                            {
                                "id": "demo",
                                "packageName": "vad.demo",
                                "title": "Demo",
                            }
                        ]
                    }
                ),
                encoding="utf-8",
            )
            folder = release / "demo"
            folder.mkdir()
            (folder / "version.json").write_text(
                json.dumps(
                    {
                        "schemaVersion": 1,
                        "releases": [
                            {
                                "versionCode": 1,
                                "versionName": "1.0",
                                "flavor": "default",
                                "apkFileName": "demo-old.apk",
                                "sha256": "a" * 64,
                            },
                            {
                                "versionCode": 2,
                                "versionName": "2.0",
                                "flavor": "ru",
                                "apkFileName": "demo-ru.apk",
                                "sha256": "b" * 64,
                            },
                            {
                                "versionCode": 3,
                                "versionName": "3.0",
                                "flavor": "zh",
                                "apkFileName": "demo-zh.apk",
                                "sha256": "c" * 64,
                            },
                        ],
                    },
                    indent=2,
                )
                + "\n",
                encoding="utf-8",
            )
            (folder / "demo-old.apk").write_bytes(b"old")
            (folder / "demo-ru.apk").write_bytes(b"ru")
            (folder / "demo-zh.apk").write_bytes(b"zh")
            report = migrate_store_channels(root)
            self.assertTrue(report.changed)
            self.assertTrue(
                any(x.endswith("/demo") for x in report.flavors_deduped)
                or any(x.endswith("/demo") for x in report.flavors_renamed),
            )
            releases = parse_all_releases(folder / "version.json")
            flavors = [r.flavor for r in releases]
            self.assertEqual(1, flavors.count("ru"))
            self.assertNotIn("default", flavors)
            self.assertNotIn("zh", flavors)
            # Highest versionCode among colliding ru rows wins (zh→ru vc=3).
            self.assertEqual(3, releases[0].versionCode)

    def test_migrate_merges_dev_only_meta_apps(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            dev = root / "dev" / "apps"
            release.mkdir(parents=True)
            dev.mkdir(parents=True)
            (release / "catalog.meta.json").write_text(
                json.dumps(
                    {
                        "apps": [
                            {
                                "id": "keep",
                                "packageName": "vad.keep",
                                "title": "Keep",
                            }
                        ]
                    }
                ),
                encoding="utf-8",
            )
            (dev / "catalog.meta.json").write_text(
                json.dumps(
                    {
                        "apps": [
                            {
                                "id": "keep",
                                "packageName": "vad.keep",
                                "title": "Keep",
                            },
                            {
                                "id": "tob-only",
                                "packageName": "vad.tob",
                                "title": "Tob Only",
                            },
                        ]
                    }
                ),
                encoding="utf-8",
            )
            for apps, app_id, pkg in (
                (release, "keep", "vad.keep"),
                (dev, "keep", "vad.keep"),
                (dev, "tob-only", "vad.tob"),
            ):
                folder = apps / app_id
                folder.mkdir(parents=True, exist_ok=True)
                apk = folder / f"{app_id}.apk"
                apk.write_bytes(b"apk")
                (folder / "version.json").write_text(
                    json.dumps(
                        {
                            "schemaVersion": 1,
                            "releases": [
                                {
                                    "versionCode": 1,
                                    "versionName": "1.0",
                                    "flavor": "ru",
                                    "apkFileName": apk.name,
                                    "sha256": "d" * 64,
                                }
                            ],
                        }
                    ),
                    encoding="utf-8",
                )
                (folder / "icon.png").write_bytes(b"png")

            preview = migrate_store_channels(root, dry_run=True)
            self.assertIn("tob-only", preview.meta_merged_from_dev)
            self.assertNotIn(
                "tob-only",
                {m.id for m in load_meta_map(release).values()},
            )

            report = migrate_store_channels(root, dry_run=False)
            self.assertIn("tob-only", report.meta_merged_from_dev)
            release_ids = {m.id for m in load_meta_map(release).values()}
            self.assertIn("keep", release_ids)
            self.assertIn("tob-only", release_ids)
            self.assertTrue((release / "tob-only" / "version.json").is_file())
            catalog = json.loads((release / "catalog.json").read_text(encoding="utf-8"))
            catalog_ids = {a["id"] for a in catalog["apps"]}
            self.assertIn("tob-only", catalog_ids)
            # Dual-write must keep tob-only in the shared catalog (not drop it).
            self.assertEqual(
                catalog,
                json.loads((dev / "catalog.json").read_text(encoding="utf-8")),
            )

    def test_cli_migrate_without_write_is_dry_run(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            (root / "dev" / "apps").mkdir(parents=True)
            release.mkdir(parents=True)
            (release / "catalog.meta.json").write_text(
                json.dumps(
                    {
                        "apps": [
                            {
                                "id": "demo",
                                "packageName": "vad.demo",
                                "title": "Demo",
                            }
                        ]
                    }
                ),
                encoding="utf-8",
            )
            folder = release / "demo"
            folder.mkdir()
            (folder / "version.json").write_text(
                json.dumps(
                    {
                        "schemaVersion": 1,
                        "releases": [
                            {
                                "versionCode": 1,
                                "versionName": "1.0",
                                "flavor": "default",
                                "apkFileName": "demo.apk",
                                "sha256": "abcd",
                            }
                        ],
                    }
                ),
                encoding="utf-8",
            )
            (folder / "demo.apk").write_bytes(b"apk")

            before = {
                str(p.relative_to(root)): p.read_bytes()
                for p in root.rglob("*")
                if p.is_file()
            }
            import subprocess

            proc = subprocess.run(
                [
                    sys.executable,
                    str(ROOT / "tools" / "build_apps_catalog.py"),
                    "--root",
                    str(root),
                    "--migrate",
                ],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(0, proc.returncode, proc.stderr)
            self.assertIn("dry-run", proc.stderr)
            self.assertIn("--migrate --write", proc.stderr)
            after = {
                str(p.relative_to(root)): p.read_bytes()
                for p in root.rglob("*")
                if p.is_file()
            }
            self.assertEqual(before, after)
            self.assertEqual(
                "default",
                json.loads((folder / "version.json").read_text(encoding="utf-8"))[
                    "releases"
                ][0]["flavor"],
            )

            proc2 = subprocess.run(
                [
                    sys.executable,
                    str(ROOT / "tools" / "build_apps_catalog.py"),
                    "--root",
                    str(root),
                    "--migrate",
                    "--write",
                ],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(0, proc2.returncode, proc2.stderr)
            self.assertNotIn("dry-run: файлы не записываются", proc2.stderr)
            self.assertEqual(
                "ru",
                json.loads((folder / "version.json").read_text(encoding="utf-8"))[
                    "releases"
                ][0]["flavor"],
            )

    def test_set_apk_dev_keeps_release_meta(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            dev = root / "dev" / "apps"
            release.mkdir(parents=True)
            dev.mkdir(parents=True)
            add_app(
                release,
                AppMeta(id="demo", packageName="vad.demo", title="Demo"),
                apk_source=None,
            )
            apk = Path(tmp) / "demo-ru.apk"
            apk.write_bytes(b"apk-bytes")
            set_apk(
                release,
                "demo",
                apk,
                version_code=2,
                version_name="2.0",
                flavor="ru",
                dual_write=True,
                meta_apps_dir=release,
            )
            apk2 = Path(tmp) / "demo-dev-ru.apk"
            apk2.write_bytes(b"apk-dev")
            set_apk(
                dev,
                "demo",
                apk2,
                version_code=3,
                version_name="3.0-dev",
                flavor="ru",
                dual_write=True,
                meta_apps_dir=release,
                extract_icon_from_apk=False,
            )
            rel = parse_all_releases(release / "demo" / "version.json")
            dev_rel = parse_all_releases(dev / "demo" / "version.json")
            self.assertEqual(2, rel[0].versionCode)
            self.assertEqual(3, dev_rel[0].versionCode)
            catalog = json.loads((release / "catalog.json").read_text(encoding="utf-8"))
            self.assertEqual(
                catalog,
                json.loads((dev / "catalog.json").read_text(encoding="utf-8")),
            )

    def test_copy_channel_apks_all_flavors_and_stale_cleanup(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            dev = root / "dev" / "apps"
            release.mkdir(parents=True)
            dev.mkdir(parents=True)
            add_app(
                release,
                AppMeta(
                    id="demo",
                    packageName="vad.demo",
                    title="Demo",
                    signingCertSha256=["aabb"],
                ),
                apk_source=None,
            )
            for flavor, code, name, payload in (
                ("ru", 10, "demo-1.0-ru-release.apk", b"rel-ru"),
                ("en", 10, "demo-1.0-en-release.apk", b"rel-en"),
            ):
                apk = Path(tmp) / name
                apk.write_bytes(payload)
                set_apk(
                    release,
                    "demo",
                    apk,
                    version_code=code,
                    version_name="1.0",
                    flavor=flavor,
                    dual_write=False,
                    meta_apps_dir=release,
                    extract_icon_from_apk=False,
                    sync_cert_from_apk=False,
                )
            # Stale single-flavor APK already on dest.
            stale = Path(tmp) / "demo-old-ru-dev.apk"
            stale.write_bytes(b"stale-dev")
            set_apk(
                dev,
                "demo",
                stale,
                version_code=1,
                version_name="0.1-dev",
                flavor="ru",
                dual_write=False,
                meta_apps_dir=release,
                extract_icon_from_apk=False,
                sync_cert_from_apk=False,
            )
            meta_before = load_meta_map(release)["demo"]
            report = copy_channel_apks(
                root,
                "demo",
                source_channel="release",
                dest_channel="dev",
                refresh=True,
            )
            self.assertIn("version.json", report.copied_files)
            self.assertIn("demo-1.0-ru-release.apk", report.copied_files)
            self.assertIn("demo-1.0-en-release.apk", report.copied_files)
            self.assertIn("demo-old-ru-dev.apk", report.removed_files)
            self.assertFalse((dev / "demo" / "demo-old-ru-dev.apk").exists())
            self.assertEqual(
                b"rel-ru",
                (dev / "demo" / "demo-1.0-ru-release.apk").read_bytes(),
            )
            self.assertEqual(
                b"rel-en",
                (dev / "demo" / "demo-1.0-en-release.apk").read_bytes(),
            )
            self.assertEqual(
                [r.flavor for r in parse_all_releases(dev / "demo" / "version.json")],
                ["ru", "en"],
            )
            # Card meta (incl. cert pin) stays release-only — copy does not rewrite it.
            meta_after = load_meta_map(release)["demo"]
            self.assertEqual(meta_before.signingCertSha256, meta_after.signingCertSha256)
            self.assertEqual(meta_before.title, meta_after.title)
            catalog = json.loads((release / "catalog.json").read_text(encoding="utf-8"))
            self.assertEqual(
                catalog,
                json.loads((dev / "catalog.json").read_text(encoding="utf-8")),
            )

            # Reverse: overwrite release APKs from a newer single-flavor dev set.
            new_dev = Path(tmp) / "demo-2.0-ru-dev.apk"
            new_dev.write_bytes(b"new-dev-ru")
            set_apk(
                dev,
                "demo",
                new_dev,
                version_code=20,
                version_name="2.0-dev",
                flavor="ru",
                dual_write=False,
                meta_apps_dir=release,
                extract_icon_from_apk=False,
                sync_cert_from_apk=False,
            )
            # Keep en on release until reverse copy replaces with only ru from this
            # simplified fixture: set_apk keeps other flavors, so drop en in version
            # by rewriting via a one-flavor copy of the current release folder state
            # after deleting en from the destination version manually is overkill —
            # copy_channel_apks copies whatever is on source; source now has ru+en.
            # Remove en from source first to assert stale cleanup on release.
            en_apk = dev / "demo" / "demo-1.0-en-release.apk"
            if en_apk.is_file():
                en_apk.unlink()
            version = json.loads(
                (dev / "demo" / "version.json").read_text(encoding="utf-8"),
            )
            version["releases"] = [
                item
                for item in version["releases"]
                if item.get("flavor") == "ru"
            ]
            (dev / "demo" / "version.json").write_text(
                json.dumps(version, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            back = copy_channel_apks(
                root,
                "demo",
                source_channel="dev",
                dest_channel="release",
                refresh=True,
            )
            self.assertIn("demo-2.0-ru-dev.apk", back.copied_files)
            self.assertIn("demo-1.0-en-release.apk", back.removed_files)
            self.assertEqual(
                b"new-dev-ru",
                (release / "demo" / "demo-2.0-ru-dev.apk").read_bytes(),
            )
            self.assertFalse((release / "demo" / "demo-1.0-en-release.apk").exists())
            self.assertEqual(
                ["ru"],
                [r.flavor for r in parse_all_releases(release / "demo" / "version.json")],
            )

    def test_copy_channel_changelogs_both_langs(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "AppStore"
            release = root / "release" / "apps"
            dev = root / "dev" / "apps"
            release.mkdir(parents=True)
            dev.mkdir(parents=True)
            add_app(
                release,
                AppMeta(id="demo", packageName="vad.demo", title="Demo"),
                apk_source=None,
            )
            write_changelog(release / "demo", "ru", "release ru")
            write_changelog(release / "demo", "en", "release en")
            write_changelog(dev / "demo", "ru", "old dev ru")
            write_changelog(dev / "demo", "en", "old dev en")
            report = copy_channel_changelogs(
                root,
                "demo",
                source_channel="release",
                dest_channel="dev",
                refresh=True,
            )
            self.assertEqual(
                {"changelog.ru.txt", "changelog.en.txt"},
                set(report.copied_files),
            )
            self.assertEqual("release ru", read_changelog(dev / "demo", "ru").strip())
            self.assertEqual("release en", read_changelog(dev / "demo", "en").strip())

            # Missing source lang removes dest file.
            (release / "demo" / "changelog.en.txt").unlink()
            back = copy_channel_changelogs(
                root,
                "demo",
                source_channel="release",
                dest_channel="dev",
                refresh=True,
            )
            self.assertIn("changelog.ru.txt", back.copied_files)
            self.assertIn("changelog.en.txt", back.removed_files)
            self.assertIsNone(find_changelog_file(dev / "demo", "en"))
            self.assertEqual("release ru", read_changelog(dev / "demo", "ru").strip())


if __name__ == "__main__":
    unittest.main()
