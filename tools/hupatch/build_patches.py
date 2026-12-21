#!/usr/bin/env python3
"""Build per-firmware launcher and SystemUI patches for :hupatch."""

from __future__ import annotations

import hashlib
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
STOCK = Path(os.environ.get("HUPATCH_STOCK", r"C:\Users\volgu\AppData\Local\Temp\hu-stock"))
WORK = Path(os.environ.get("HUPATCH_WORK", r"D:\Dashing\Android10-VHAL\hu_stock_extract\patch-work"))
APKTOOL = Path(os.environ.get("HUPATCH_APKTOOL", r"D:\Dashing\Android10-VHAL\hu_stock_extract\apktool_2.11.1.jar"))
SDK = Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk"
ANDROID_JAR = SDK / "platforms" / "android-28" / "android.jar"
CERT_KEY = ROOT / "tools" / "winpatch" / "certs" / "platform.pk8"
CERT_PEM = ROOT / "tools" / "winpatch" / "certs" / "aosp_platform_cert.pem"
PACKS = ROOT / "hupatch" / "build" / "packs"

FIRMWARES = ("v0307", "v0316", "v0509", "v0712")


def run(cmd: list[str]) -> None:
    subprocess.check_call(cmd)


def newest_build_tools() -> Path:
    tools = SDK / "build-tools"
    versions = sorted((p for p in tools.iterdir() if p.is_dir()), key=lambda p: p.name)
    if not versions:
        raise SystemExit("no build-tools")
    return versions[-1]


def compile_helper(src_dir: Path, out_dir: Path, stubs: set[str]) -> Path:
    out_dir.mkdir(parents=True, exist_ok=True)
    classes = out_dir / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    sources = [str(p) for p in src_dir.rglob("*.java")]
    run(["javac", "-encoding", "UTF-8", "-source", "8", "-target", "8", "-bootclasspath", str(ANDROID_JAR), "-d", str(classes), *sources])
    dex_dir = out_dir / "dex"
    if dex_dir.exists():
        shutil.rmtree(dex_dir)
    dex_dir.mkdir()
    class_files = []
    for path in classes.rglob("*.class"):
        if path.name.split("$")[0].replace(".class", "") in stubs or path.stem.split("$")[0] in stubs:
            continue
        class_files.append(str(path))
    d8 = newest_build_tools() / ("d8.bat" if os.name == "nt" else "d8")
    run([str(d8), "--min-api", "28", "--output", str(dex_dir), *class_files])
    helper_apk = out_dir / "helpers.apk"
    with zipfile.ZipFile(helper_apk, "w") as archive:
        archive.write(dex_dir / "classes.dex", "classes.dex")
    smali_dir = out_dir / "smali"
    if smali_dir.exists():
        shutil.rmtree(smali_dir)
    run(["java", "-jar", str(APKTOOL), "d", "-f", "-o", str(smali_dir), str(helper_apk)])
    return smali_dir / "smali"


def copy_smali(src: Path, dest_root: Path) -> None:
    for path in src.rglob("*.smali"):
        rel = path.relative_to(src)
        target = dest_root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, target)


def patch_launcher(dec: Path) -> None:
    manager = dec / "smali" / "com" / "adayo" / "launcher" / "allapp" / "AppManager.smali"
    text = manager.read_text(encoding="utf-8")
    old = """.method public getDefaultAppList()Ljava/util/List;
    .locals 1
"""
    if old not in text:
        raise SystemExit(f"getDefaultAppList locals not found in {manager}")
    text = text.replace(old, """.method public getDefaultAppList()Ljava/util/List;
    .locals 2
""", 1)
    old_ret = """    invoke-virtual {p0}, Lcom/adayo/launcher/allapp/AppManager;->getDefaultQuickAppList()Ljava/util/List;

    move-result-object v0

    return-object v0
.end method
"""
    new_ret = """    invoke-virtual {p0}, Lcom/adayo/launcher/allapp/AppManager;->getDefaultQuickAppList()Ljava/util/List;

    move-result-object v0

    iget-object v1, p0, Lcom/adayo/launcher/allapp/AppManager;->mContext:Landroid/content/Context;

    invoke-static {v1, v0}, Lcom/adayo/launcher/hupatch/HuMenu;->append(Landroid/content/Context;Ljava/util/List;)V

    return-object v0
.end method
"""
    if old_ret not in text:
        raise SystemExit(f"getDefaultAppList body not found in {manager}")
    manager.write_text(text.replace(old_ret, new_ret, 1), encoding="utf-8")

    fragment = dec / "smali" / "com" / "adayo" / "launcher" / "allapp" / "AllAppFragment.smali"
    frag = fragment.read_text(encoding="utf-8")
    needle = """    invoke-static {v0, v1, v2, v3}, Lcom/adayo/launcher/utils/AppUtil;->launchApp(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
"""
    insert = """    invoke-virtual {p0}, Lcom/adayo/launcher/allapp/AllAppFragment;->getAttachedContext()Landroid/content/Context;

    move-result-object v0

    invoke-static {v0, p1}, Lcom/adayo/launcher/hupatch/HuMenu;->openInWindow(Landroid/content/Context;Lcom/adayo/launcher/allapp/AppInfo;)Z

    move-result v0

    if-nez v0, :hupatch_opened

    invoke-virtual {p0}, Lcom/adayo/launcher/allapp/AllAppFragment;->getAttachedActivity()Landroid/app/Activity;

    move-result-object v0

    iget-object v1, p1, Lcom/adayo/launcher/allapp/AppInfo;->pkg:Ljava/lang/String;

    iget-object v2, p1, Lcom/adayo/launcher/allapp/AppInfo;->cls:Ljava/lang/String;

    iget-object v3, p1, Lcom/adayo/launcher/allapp/AppInfo;->action:Ljava/lang/String;

    invoke-static {v0, v1, v2, v3}, Lcom/adayo/launcher/utils/AppUtil;->launchApp(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V

    :hupatch_opened
"""
    if needle not in frag:
        raise SystemExit(f"launchApp call not found in {fragment}")
    # The original already loads activity into v0 and fields into v1..v3 just before the invoke.
    # Replace from the activity load through the invoke so we do not launch twice.
    block = """    invoke-virtual {p0}, Lcom/adayo/launcher/allapp/AllAppFragment;->getAttachedActivity()Landroid/app/Activity;

    move-result-object v0

    iget-object v1, p1, Lcom/adayo/launcher/allapp/AppInfo;->pkg:Ljava/lang/String;

    iget-object v2, p1, Lcom/adayo/launcher/allapp/AppInfo;->cls:Ljava/lang/String;

    iget-object v3, p1, Lcom/adayo/launcher/allapp/AppInfo;->action:Ljava/lang/String;

    invoke-static {v0, v1, v2, v3}, Lcom/adayo/launcher/utils/AppUtil;->launchApp(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
"""
    if block not in frag:
        raise SystemExit(f"launch block not found in {fragment}")
    fragment.write_text(frag.replace(block, insert, 1), encoding="utf-8")


def patch_systemui(dec: Path) -> None:
    status = dec / "smali" / "com" / "android" / "systemui" / "statusbar" / "car" / "CarStatusBar.smali"
    text = status.read_text(encoding="utf-8")
    marker = ".method protected makeStatusBarView()V"
    start = text.find(marker)
    if start < 0:
        raise SystemExit(f"makeStatusBarView missing in {status}")
    end = text.find(".end method", start)
    method = text[start:end]
    if "HuBar;->install" in method:
        return
    hook = """
    iget-object v0, p0, Lcom/android/systemui/statusbar/car/CarStatusBar;->mStatusBarWindow:Lcom/android/systemui/statusbar/phone/StatusBarWindowView;

    invoke-static {v0}, Lcom/android/systemui/hupatch/HuBar;->install(Landroid/view/View;)V

    return-void
"""
    if "    return-void\n" not in method:
        raise SystemExit("makeStatusBarView has no return")
    method = method.replace("    return-void\n", hook, 1)
    status.write_text(text[:start] + method + text[end:], encoding="utf-8")


def sign(unsigned: Path, out_apk: Path) -> str:
    bt = newest_build_tools()
    aligned = unsigned.with_suffix(".aligned.apk")
    zipalign = bt / ("zipalign.exe" if os.name == "nt" else "zipalign")
    apksigner = bt / ("apksigner.bat" if os.name == "nt" else "apksigner")
    run([str(zipalign), "-f", "4", str(unsigned), str(aligned)])
    out_apk.parent.mkdir(parents=True, exist_ok=True)
    run([
        str(apksigner), "sign",
        "--key", str(CERT_KEY),
        "--cert", str(CERT_PEM),
        "--out", str(out_apk),
        str(aligned),
    ])
    idsig = Path(str(out_apk) + ".idsig")
    if idsig.is_file():
        idsig.unlink()
    return hashlib.md5(out_apk.read_bytes()).hexdigest()


def build_one(kind: str, fw: str, helper_smali: Path) -> tuple[str, str]:
    stock = STOCK / fw / ("Launcher.apk" if kind == "launcher" else "AtcSystemUI.apk")
    if not stock.is_file():
        raise SystemExit(f"missing {stock}")
    dec = WORK / f"{kind}-{fw}"
    # Keep the original resource table. Rebuilding it fails on private framework ids.
    run(["java", "-jar", str(APKTOOL), "d", "-f", "-r", "-o", str(dec), str(stock)])
    copy_smali(helper_smali, dec / "smali")
    if kind == "launcher":
        patch_launcher(dec)
    else:
        patch_systemui(dec)
    unsigned = WORK / f"{kind}-{fw}-unsigned.apk"
    run(["java", "-jar", str(APKTOOL), "b", str(dec), "-o", str(unsigned)])
    pack = PACKS / f"hupatch-{fw}"
    pack.mkdir(parents=True, exist_ok=True)
    stock_name = "stock-launcher.apk" if kind == "launcher" else "stock-systemui.apk"
    patched_name = "launcher.apk" if kind == "launcher" else "systemui.apk"
    shutil.copy2(stock, pack / stock_name)
    patched_out = pack / patched_name
    md5 = sign(unsigned, patched_out)
    stock_md5 = hashlib.md5(stock.read_bytes()).hexdigest()
    print(f"{fw} {kind}: stock={stock_md5} patched={md5}")
    return stock_md5, md5


def main() -> None:
    WORK.mkdir(parents=True, exist_ok=True)
    launcher_smali = compile_helper(
        ROOT / "tools" / "hupatch" / "src" / "launcher",
        WORK / "helper-launcher",
        {"AppInfo", "LauncherActivity"},
    )
    systemui_smali = compile_helper(
        ROOT / "tools" / "hupatch" / "src" / "systemui",
        WORK / "helper-systemui",
        set(),
    )
    kinds = (("systemui", systemui_smali),) if "--systemui-only" in sys.argv else (
        ("launcher", launcher_smali),
        ("systemui", systemui_smali),
    )
    report = []
    for fw in FIRMWARES:
        for kind, helper in kinds:
            report.append((fw, kind, *build_one(kind, fw, helper)))
    print("REPORT")
    for row in report:
        print(" ".join(row))


if __name__ == "__main__":
    sys.exit(main())
