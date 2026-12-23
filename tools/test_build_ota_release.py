#!/usr/bin/env python3
"""Smoke tests for the OTA release Gradle invocation."""

from __future__ import annotations

import argparse
import json
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import build_ota_release as ota


class GradleJvmArgsTest(unittest.TestCase):
    def test_release_heap_is_large_enough_for_r8(self) -> None:
        self.assertIn("-Xmx8192m", ota.DEFAULT_GRADLE_JVM_ARGS)
        self.assertNotIn("-Xmx4096m", ota.DEFAULT_GRADLE_JVM_ARGS)
        self.assertNotIn("-Xmx6144m", ota.DEFAULT_GRADLE_JVM_ARGS)

    def test_kotlin_daemon_heap_matches_gradle_properties(self) -> None:
        properties = (Path(__file__).resolve().parents[1] / "gradle.properties").read_text(
            encoding="utf-8"
        )
        self.assertIn(
            f"kotlin.daemon.jvmargs={ota.DEFAULT_KOTLIN_DAEMON_JVM_ARGS}", properties
        )

    def test_jvm_args_stay_one_gradle_argument(self) -> None:
        with mock.patch("build_ota_release.subprocess.run") as run, mock.patch(
            "build_ota_release.gradle_wrapper", return_value=Path("gradlew")
        ):
            ota.run_gradle(
                Path("."),
                ("assembleRuRelease", "assembleEnRelease"),
                ota.DEFAULT_GRADLE_JVM_ARGS,
                ota.DEFAULT_KOTLIN_DAEMON_JVM_ARGS,
            )
        # First call is --stop so custom -Xmx values are not ignored by a stale daemon.
        self.assertEqual(run.call_count, 2)
        stop_command = run.call_args_list[0].args[0]
        self.assertEqual(stop_command[1:], ["--stop"])
        command = run.call_args_list[1].args[0]
        self.assertEqual(
            command[1],
            "-Dorg.gradle.jvmargs=-Xmx8192m -Dfile.encoding=UTF-8",
        )
        self.assertEqual(
            command[2],
            "-Pkotlin.daemon.jvmargs=-Xmx4096m",
        )
        self.assertEqual(
            command[3:],
            ["assembleRuRelease", "assembleEnRelease"],
        )

    def test_empty_jvm_args_skip_stop_and_overrides(self) -> None:
        with mock.patch("build_ota_release.subprocess.run") as run, mock.patch(
            "build_ota_release.gradle_wrapper", return_value=Path("gradlew")
        ):
            ota.run_gradle(Path("."), ("assembleRuDebug",), "", "")
        self.assertEqual(run.call_count, 1)
        command = run.call_args.args[0]
        self.assertEqual(command[1:], ["assembleRuDebug"])


class FlavorSelectionTest(unittest.TestCase):
    def test_interactive_choices(self) -> None:
        with mock.patch("builtins.input", side_effect=["9", "1"]):
            self.assertEqual(ota.choose_flavors_interactive(), ("ru", "en"))
        with mock.patch("builtins.input", return_value="2"):
            self.assertEqual(ota.choose_flavors_interactive(), ("ru",))
        with mock.patch("builtins.input", return_value="3"):
            self.assertEqual(ota.choose_flavors_interactive(), ("en",))

    def test_cli_flavors(self) -> None:
        self.assertEqual(
            ota.resolve_flavors(argparse.Namespace(flavors="ru")),
            ("ru",),
        )
        self.assertEqual(
            ota.resolve_flavors(argparse.Namespace(flavors="en")),
            ("en",),
        )
        self.assertEqual(
            ota.resolve_flavors(argparse.Namespace(flavors="ru+en")),
            ("ru", "en"),
        )

    def test_gradle_tasks_follow_selected_flavors(self) -> None:
        self.assertEqual(
            ota.gradle_tasks_for("release", ("ru",)),
            ("assembleRuRelease",),
        )
        self.assertEqual(
            ota.gradle_tasks_for("release", ("en",)),
            ("assembleEnRelease",),
        )
        self.assertEqual(
            ota.gradle_tasks_for("debug", ("ru", "en")),
            ("assembleRuDebug", "assembleEnDebug"),
        )

    def test_partial_build_keeps_other_flavor_in_version_json(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            destination = Path(tmp)
            (destination / "version.json").write_text(
                json.dumps(
                    {
                        "schemaVersion": 1,
                        "releases": [
                            {"flavor": "ru", "apkFileName": "old-ru.apk"},
                            {"flavor": "en", "apkFileName": "old-en.apk"},
                        ],
                    }
                ),
                encoding="utf-8",
            )
            merged = ota.merge_version_manifest(
                destination,
                {
                    "schemaVersion": 1,
                    "releases": [{"flavor": "ru", "apkFileName": "new-ru.apk"}],
                },
                ("ru",),
            )
            self.assertEqual(
                [item["apkFileName"] for item in merged["releases"]],
                ["new-ru.apk", "old-en.apk"],
            )


class AppStoreOutputLayoutTest(unittest.TestCase):
    def test_channel_output_dir_uses_store_apps_layout(self) -> None:
        base = Path(r"D:\YandexDisk\AppStore")
        self.assertEqual(
            ota.channel_output_dir(base, ota.CHANNELS["release"]),
            base / "release" / "apps" / "tbox-monitor",
        )
        self.assertEqual(
            ota.channel_output_dir(base, ota.CHANNELS["dev"]),
            base / "dev" / "apps" / "tbox-monitor",
        )
        self.assertEqual(
            ota.channel_output_dir(base, ota.CHANNELS["dev_release"]),
            base / "dev" / "apps" / "tbox-monitor",
        )

    def test_legacy_channel_output_dir_is_share_root(self) -> None:
        base = Path(r"C:\Users\volgu\AndroidStudioProjects\TBM")
        self.assertEqual(
            ota.legacy_channel_output_dir(base, ota.CHANNELS["release"]),
            base / "release",
        )
        self.assertEqual(
            ota.legacy_channel_output_dir(base, ota.CHANNELS["dev"]),
            base / "dev",
        )


class DualWriteTargetsTest(unittest.TestCase):
    def test_default_dual_write_lists_store_then_legacy(self) -> None:
        store = Path(r"D:\YandexDisk\AppStore")
        legacy = Path(r"C:\TBM")
        targets = ota.resolve_publish_targets(
            ota.CHANNELS["release"],
            store_output_base=store,
            legacy_output_base=legacy,
        )
        self.assertEqual(
            [(t.label, t.directory) for t in targets],
            [
                ("AppStore", store / "release" / "apps" / "tbox-monitor"),
                ("legacy OTA", legacy / "release"),
            ],
        )

    def test_no_legacy_is_store_only(self) -> None:
        targets = ota.resolve_publish_targets(
            ota.CHANNELS["dev"],
            store_output_base=Path("/store"),
            legacy_output_base=Path("/legacy"),
            write_legacy=False,
        )
        self.assertEqual([t.label for t in targets], ["AppStore"])
        self.assertEqual(
            targets[0].directory,
            Path("/store") / "dev" / "apps" / "tbox-monitor",
        )

    def test_no_store_is_legacy_only(self) -> None:
        targets = ota.resolve_publish_targets(
            ota.CHANNELS["release"],
            store_output_base=Path("/store"),
            legacy_output_base=Path("/legacy"),
            write_store=False,
        )
        self.assertEqual([t.label for t in targets], ["legacy OTA"])
        self.assertEqual(targets[0].directory, Path("/legacy") / "release")

    def test_reject_empty_targets(self) -> None:
        with self.assertRaises(ValueError):
            ota.resolve_publish_targets(
                ota.CHANNELS["release"],
                store_output_base=Path("/store"),
                legacy_output_base=Path("/legacy"),
                write_store=False,
                write_legacy=False,
            )

    def test_publish_release_bundle_dual_writes_independent_manifests(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            store_dir = root / "store" / "release" / "apps" / "tbox-monitor"
            legacy_dir = root / "legacy" / "release"
            apk_source = root / "built.apk"
            apk_source.write_bytes(b"apk-bytes")
            apk = ota.BuiltApk(
                flavor="ru",
                source_path=apk_source,
                file_name="tbox_monitor-v.1.2.30-ru.apk",
                sha256="abc",
                size_bytes=9,
            )
            version = ota.AppVersion(version_code=10066, version_name="1.2.30")
            for destination in (store_dir, legacy_dir):
                path, kept = ota.publish_release_bundle(
                    destination_dir=destination,
                    apks=[apk],
                    version=version,
                    changelog="dual",
                    flavors=("ru",),
                    min_supported_version_code=0,
                )
                self.assertEqual(kept, [])
                self.assertTrue(path.is_file())
                self.assertTrue((destination / apk.file_name).is_file())
                payload = json.loads(path.read_text(encoding="utf-8"))
                self.assertEqual(payload["releases"][0]["versionName"], "1.2.30")


if __name__ == "__main__":
    unittest.main()
