#!/usr/bin/env python3
"""
Dashing Store — менеджер каталога (Windows / любой Python с tkinter).

Открывает две локальные sync-папки AppStore (Яндекс.Диск и Mail.ru).
Яндекс.Диск — источник правок. Каждая запись приводит Mail.ru к тому же
дереву и удаляет там файлы, которых в источнике уже нет. Пути помнятся
между запусками.
"""

from __future__ import annotations

import copy
import os
import subprocess
import sys
import traceback
from pathlib import Path
from tkinter import (
    BOTH,
    DISABLED,
    END,
    LEFT,
    MULTIPLE,
    Listbox,
    NORMAL,
    PhotoImage,
    RIGHT,
    StringVar,
    Tk,
    Toplevel,
    W,
    X,
    Y,
    filedialog,
    messagebox,
    ttk,
)
from tkinter.scrolledtext import ScrolledText

try:
    from PIL import Image, ImageTk
except ImportError:
    Image = None
    ImageTk = None

# Allow `python appstore_manager.py` from this folder or repo root.
_HERE = Path(__file__).resolve().parent
if str(_HERE) not in sys.path:
    sys.path.insert(0, str(_HERE))

from appstore_catalog import (  # noqa: E402
    AppMeta,
    CertPinMismatchError,
    DualAppRecord,
    HU_CHOICES,
    INSTALL_MODE_CHOICES,
    add_app,
    add_download_files,
    add_section,
    copy_channel_apks,
    copy_channel_changelogs,
    delete_app,
    delete_section,
    detect_flavor_from_filename,
    files_dir,
    find_changelog_file,
    fill_grant_permissions_from_apk,
    find_icon_file,
    hu_from_label,
    hu_label,
    install_mode_from_label,
    install_mode_label,
    load_sections,
    migrate_store_channels,
    move_section,
    normalize_flavor,
    read_changelog,
    refresh_published_catalogs,
    release_apps_of,
    remove_download_files,
    resolve_appstore_root,
    scan_apps,
    scan_dual_apps,
    set_apk,
    set_icon,
    update_section,
    upsert_meta,
    validate_downloads_folder,
    write_dual_catalogs,
    write_changelog,
    META_NAME,
)
from grant_permissions import (  # noqa: E402
    format_grant_permissions_text,
    parse_grant_permissions_text,
)
from appstore_sync import (  # noqa: E402
    ApplyReport,
    ManagerSettings,
    apply_appstore_root,
    apply_catalog_to_roots,
    channel_is_published,
    channel_of_apps_dir,
    default_settings_path,
    resolve_channel_apps_dir,
    load_manager_settings,
    save_manager_settings,
)
from icon_preview import needs_pillow, preview_note, subsample_factor  # noqa: E402


def _format_versions(releases) -> str:
    if not releases:
        return "—"
    return ", ".join(f"{r.flavor}:{r.versionName}({r.versionCode})" for r in releases)


class AppStoreManagerApp:
    def __init__(self, root: Tk) -> None:
        self.root = root
        self.root.title("Dashing Store — менеджер каталога")
        self.root.geometry("1100x820")
        self.root.minsize(900, 660)

        self.yandex_root: Path | None = None
        self.mail_root: Path | None = None
        self.apps_dir: Path | None = None
        self.status = StringVar(value="Укажите папки Яндекс.Диска и Mail.ru")
        self.yandex_path_var = StringVar(value="Яндекс.Диск: не выбрана")
        self.mail_path_var = StringVar(value="Mail.ru: не выбрана")
        self.records: list[DualAppRecord] = []
        self.selected_id: str | None = None
        self._loaded_snapshot: tuple | None = None
        self._section_ids_order: list[str] = []
        self._settings_path = default_settings_path()
        self._pending_publish = False
        self._mail_stale = False
        self._seed_only_channels: set[str] = set()
        self._mail_hold: set[str] = set()
        self._write_actions: list = []
        # Tk drops a PhotoImage that Python no longer references, so the cache owns them.
        self._icon_photos: dict[tuple, PhotoImage | None] = {}
        self._card_icon_px = round(72 * float(self.root.tk.call("tk", "scaling")))
        row_px = int(ttk.Style(self.root).lookup("Treeview", "rowheight") or 20)
        self._list_icon_px = max(16, row_px - 4)

        self._build_ui()
        self._set_form_enabled(False)
        self.root.bind_all("<Control-s>", lambda _e: self.save_meta())
        self.root.bind_all("<Control-S>", lambda _e: self.save_meta())
        self.root.protocol("WM_DELETE_WINDOW", self.on_close)
        self._restore_settings()

    def _write_button(self, parent, **kwargs):
        button = ttk.Button(parent, **kwargs)
        self._write_actions.append(button)
        return button

    def _set_write_actions_enabled(self, enabled: bool) -> None:
        state = NORMAL if enabled else DISABLED
        for widget in self._write_actions:
            widget.configure(state=state)

    def _show_status(self, text: str) -> None:
        marker = "Mail.ru не обновлена"
        text = text.replace(f" · {marker}", "").replace(marker, "").strip(" ·")
        if (self._mail_stale or self._mail_hold) and text:
            text = f"{text} · {marker}"
        elif self._mail_stale or self._mail_hold:
            text = marker
        self.status.set(text)

    def _build_ui(self) -> None:
        top = ttk.Frame(self.root, padding=8)
        top.pack(fill=X)

        ttk.Button(top, text="Яндекс.Диск…", command=lambda: self.choose_root("yandex")).pack(side=LEFT)
        ttk.Button(top, text="Mail.ru…", command=lambda: self.choose_root("mail")).pack(
            side=LEFT,
            padx=(8, 0),
        )
        ttk.Button(top, text="Обновить", command=self.user_reload).pack(side=LEFT, padx=8)
        self._write_button(top, text="Добавить…", command=self.add_dialog).pack(side=LEFT)
        self._write_button(top, text="Разделы…", command=self.sections_dialog).pack(side=LEFT, padx=8)
        self._write_button(top, text="Пересобрать catalog.json", command=self.rebuild_catalog).pack(
            side=LEFT,
            padx=8,
        )

        paths = ttk.Frame(self.root, padding=(8, 0))
        paths.pack(fill=X)
        ttk.Label(paths, textvariable=self.yandex_path_var, wraplength=1060).pack(anchor=W, fill=X)
        ttk.Label(paths, textvariable=self.mail_path_var, wraplength=1060).pack(anchor=W, fill=X)

        self.path_label = ttk.Label(
            self.root,
            text="Карточки: release · APK/changelog: release + dev",
            padding=(8, 0),
        )
        self.path_label.pack(fill=X)

        body = ttk.Panedwindow(self.root, orient="horizontal")
        body.pack(fill=BOTH, expand=True, padx=8, pady=8)

        left = ttk.Frame(body)
        right = ttk.Frame(body)
        body.add(left, weight=1)
        body.add(right, weight=2)

        cols = ("id", "title", "version", "state")
        self.tree = ttk.Treeview(left, columns=cols, show="tree headings", selectmode="browse")
        self.tree.column("#0", width=self._list_icon_px + 16, stretch=False, anchor="center")
        self.tree.heading("id", text="id")
        self.tree.heading("title", text="Название")
        self.tree.heading("version", text="Версии release / dev")
        self.tree.heading("state", text="Состояние")
        self.tree.column("id", width=120, stretch=False)
        self.tree.column("title", width=160)
        self.tree.column("version", width=180, stretch=False)
        self.tree.column("state", width=140, stretch=False)
        self.tree.tag_configure("problem", foreground="#B3261E")
        scroll = ttk.Scrollbar(left, orient="vertical", command=self.tree.yview)
        self.tree.configure(yscrollcommand=scroll.set)
        self.tree.pack(side=LEFT, fill=BOTH, expand=True)
        scroll.pack(side=RIGHT, fill=Y)
        self.tree.bind("<<TreeviewSelect>>", self.on_select)

        notebook = ttk.Notebook(right)
        notebook.pack(fill=BOTH, expand=True)
        form = ttk.Frame(notebook, padding=4)
        files_tab = ttk.Frame(notebook, padding=4)
        changelog_rel_tab = ttk.Frame(notebook, padding=4)
        changelog_dev_tab = ttk.Frame(notebook, padding=4)
        apks_tab = ttk.Frame(notebook, padding=4)
        notebook.add(form, text="Описание")
        notebook.add(files_tab, text="Файлы в Загрузки")
        notebook.add(changelog_rel_tab, text="Changelog release")
        notebook.add(changelog_dev_tab, text="Changelog dev")
        notebook.add(apks_tab, text="APKs")

        self.fields: dict[str, StringVar] = {}
        self._editable_widgets: list = []
        rows = [
            ("id", "id"),
            ("packageName", "packageName"),
            ("title", "Название (ru)"),
            ("titleEn", "Название (en)"),
            ("publisher", "Издатель"),
            ("hu", "ГУ"),
            ("installMode", "Куда ставится"),
            ("versionRelease", "Версия release"),
            ("versionDev", "Версия dev"),
            ("iconInfo", "Иконка"),
        ]
        readonly = {"id", "versionRelease", "versionDev", "iconInfo"}
        hu_labels = [label for _, label in HU_CHOICES]
        install_labels = [label for _, label in INSTALL_MODE_CHOICES]
        header = ttk.Frame(form)
        header.pack(fill=X)
        self.icon_preview = ttk.Label(header)
        self.icon_preview.pack(side=RIGHT, anchor="n", padx=(8, 0), pady=2)
        header_rows = ttk.Frame(header)
        header_rows.pack(side=LEFT, fill=X, expand=True)
        header_keys = {"id", "packageName", "title", "titleEn", "publisher"}
        for key, label in rows:
            row = ttk.Frame(header_rows if key in header_keys else form)
            row.pack(fill=X, pady=2)
            ttk.Label(row, text=label, width=36).pack(side=LEFT)
            var = StringVar()
            self.fields[key] = var
            if key == "hu":
                entry = ttk.Combobox(row, textvariable=var, values=hu_labels, state="readonly")
            elif key == "installMode":
                entry = ttk.Combobox(
                    row,
                    textvariable=var,
                    values=install_labels,
                    state="readonly",
                )
            else:
                entry = ttk.Entry(row, textvariable=var, state=DISABLED if key in readonly else NORMAL)
            entry.pack(side=LEFT, fill=X, expand=True)
            if key not in readonly:
                self._editable_widgets.append(entry)

        self.fields["sections"] = StringVar()
        self.fields["downloadsFolder"] = StringVar()

        sections_row = ttk.Frame(form)
        sections_row.pack(fill=X, pady=4)
        ttk.Label(sections_row, text="Разделы магазина", width=36).pack(side=LEFT, anchor="n")
        sections_col = ttk.Frame(sections_row)
        sections_col.pack(side=LEFT, fill=X, expand=True)
        self.sections_list = Listbox(
            sections_col,
            selectmode=MULTIPLE,
            exportselection=False,
            height=3,
            activestyle="dotbox",
        )
        self.sections_list.pack(side=LEFT, fill=X, expand=True)
        self.sections_list.bind("<<ListboxSelect>>", self._on_sections_select)
        self._write_button(sections_col, text="Разделы…", command=self.sections_dialog).pack(
            side=LEFT,
            padx=6,
            anchor="n",
        )
        self.sections_hint = ttk.Label(form, text="", foreground="#666")
        self.sections_hint.pack(fill=X)

        summary_box = ttk.LabelFrame(
            form,
            text="Описание ru (блок «О приложении» в магазине)",
            padding=4,
        )
        summary_box.pack(fill=BOTH, expand=True, pady=(6, 2))
        self.summary_text = ScrolledText(summary_box, height=4, wrap="word", state=DISABLED)
        self.summary_text.pack(fill=BOTH, expand=True)
        summary_en_box = ttk.LabelFrame(form, text="Описание en", padding=4)
        summary_en_box.pack(fill=BOTH, expand=True, pady=(2, 2))
        self.summary_en_text = ScrolledText(summary_en_box, height=4, wrap="word", state=DISABLED)
        self.summary_en_text.pack(fill=BOTH, expand=True)

        grant_box = ttk.LabelFrame(
            form,
            text="Разрешения для кнопки «Выдать все разрешения» (grantPermissions)",
            padding=4,
        )
        grant_box.pack(fill=BOTH, expand=True, pady=(2, 2))
        ttk.Label(
            grant_box,
            text=(
                "По одной строке: pm <permission> или appops <OP>. "
                "Пустой список — кнопки в Store нет. "
                "«Заменить APK» заполняет список из манифеста, только если он ещё пуст. "
                "Signature/privileged сюда не попадают."
            ),
            wraplength=720,
            foreground="#666",
        ).pack(fill=X)
        self.grant_permissions_text = ScrolledText(grant_box, height=5, wrap="word", state=DISABLED)
        self.grant_permissions_text.pack(fill=BOTH, expand=True)
        self._write_button(
            grant_box,
            text="Заполнить из APK",
            command=self.fill_grant_permissions,
        ).pack(anchor="w", pady=(4, 0))

        btns = ttk.Frame(form)
        btns.pack(fill=X, pady=10)
        self._write_button(btns, text="Сохранить (Ctrl+S)", command=self.save_meta).pack(side=LEFT)
        self._write_button(btns, text="Заменить APK…", command=lambda: self.replace_apk("release")).pack(
            side=LEFT,
            padx=8,
        )
        self._write_button(
            btns,
            text="Загрузка APK dev",
            command=lambda: self.replace_apk("dev"),
        ).pack(side=LEFT)
        self._write_button(btns, text="Иконка…", command=self.replace_icon).pack(side=LEFT, padx=8)
        ttk.Button(btns, text="Открыть папку", command=self.open_folder).pack(side=LEFT)
        self._write_button(btns, text="Удалить приложение…", command=self.delete_selected).pack(side=RIGHT)

        # --- Files tab ---
        ttk.Label(
            files_tab,
            text=(
                "Файлы карточки берутся только из release. Store сохраняет их в "
                "«Загрузки/<папка>/». Лежат в release\\apps\\<id>\\files\\."
            ),
            wraplength=520,
        ).pack(fill=X, pady=(0, 8))
        folder_row = ttk.Frame(files_tab)
        folder_row.pack(fill=X, pady=2)
        ttk.Label(folder_row, text="Папка в Загрузках", width=24).pack(side=LEFT)
        folder_entry = ttk.Entry(folder_row, textvariable=self.fields["downloadsFolder"])
        folder_entry.pack(side=LEFT, fill=X, expand=True)
        self._editable_widgets.append(folder_entry)

        files_cols = ("name", "size", "sha", "state")
        self.files_tree = ttk.Treeview(
            files_tab,
            columns=files_cols,
            show="headings",
            selectmode="extended",
            height=10,
        )
        self.files_tree.heading("name", text="Файл")
        self.files_tree.heading("size", text="Размер")
        self.files_tree.heading("sha", text="SHA-256 (12 симв.)")
        self.files_tree.heading("state", text="Состояние")
        self.files_tree.column("name", width=220)
        self.files_tree.column("size", width=90, stretch=False)
        self.files_tree.column("sha", width=120, stretch=False)
        self.files_tree.column("state", width=120, stretch=False)
        self.files_tree.tag_configure("problem", foreground="#B3261E")
        self.files_tree.pack(fill=BOTH, expand=True, pady=4)

        files_btns = ttk.Frame(files_tab)
        files_btns.pack(fill=X, pady=6)
        self._write_button(files_btns, text="Добавить файлы…", command=self.add_download_files_ui).pack(
            side=LEFT,
        )
        self._write_button(
            files_btns,
            text="Удалить выбранные…",
            command=self.remove_download_files_ui,
        ).pack(side=LEFT, padx=8)
        ttk.Button(
            files_btns,
            text="Открыть папку файлов",
            command=self.open_files_folder,
        ).pack(side=LEFT)

        # --- Changelog tabs ---
        self.changelog_texts: dict[str, dict[str, ScrolledText]] = {"release": {}, "dev": {}}
        for channel, tab, title in (
            ("release", changelog_rel_tab, "release"),
            ("dev", changelog_dev_tab, "dev"),
        ):
            ttk.Label(
                tab,
                text=(
                    f"changelog.ru.txt / changelog.en.txt в {title}\\apps\\<id>\\. "
                    "Версии release и development независимы."
                ),
                wraplength=520,
            ).pack(fill=X, pady=(0, 8))
            for lang, file_title in (("ru", "changelog.ru.txt"), ("en", "changelog.en.txt")):
                box = ttk.LabelFrame(tab, text=file_title, padding=4)
                box.pack(fill=BOTH, expand=True, pady=4)
                text_w = ScrolledText(box, height=10, wrap="word", state=DISABLED)
                text_w.pack(fill=BOTH, expand=True)
                self.changelog_texts[channel][lang] = text_w
            ch_btns = ttk.Frame(tab)
            ch_btns.pack(fill=X, pady=8)
            self._write_button(
                ch_btns,
                text=f"Сохранить changelog {title}",
                command=lambda ch=channel: self.save_changelogs(ch),
            ).pack(side=LEFT)
            self._write_button(
                ch_btns,
                text="Сохранить всё (описание + оба changelog)",
                command=self.save_meta,
            ).pack(side=LEFT, padx=8)
            other = "dev" if channel == "release" else "release"
            self._write_button(
                ch_btns,
                text=f"Changelog → {other}",
                command=lambda src=channel, dst=other: self.copy_changelogs_between(
                    src,
                    dst,
                ),
            ).pack(side=LEFT, padx=8)

        # --- APKs tab ---
        ttk.Label(
            apks_tab,
            text=(
                "APK release и APKs. Cert SHA-256 — pin в каталоге и отпечаток каждого APK. "
                "Кнопки «APK → …» копируют все flavor (ru/en) без подтверждения."
            ),
            wraplength=520,
        ).pack(fill=X, pady=(0, 8))
        apk_cols = ("channel", "flavor", "version", "file", "cert", "sha")
        self.apks_tree = ttk.Treeview(
            apks_tab,
            columns=apk_cols,
            show="headings",
            selectmode="browse",
            height=12,
        )
        self.apks_tree.heading("channel", text="Канал")
        self.apks_tree.heading("flavor", text="flavor")
        self.apks_tree.heading("version", text="Версия")
        self.apks_tree.heading("file", text="Файл")
        self.apks_tree.heading("cert", text="cert SHA-256")
        self.apks_tree.heading("sha", text="APK sha256")
        self.apks_tree.column("channel", width=70, stretch=False)
        self.apks_tree.column("flavor", width=50, stretch=False)
        self.apks_tree.column("version", width=120, stretch=False)
        self.apks_tree.column("file", width=180)
        self.apks_tree.column("cert", width=140)
        self.apks_tree.column("sha", width=110, stretch=False)
        self.apks_tree.pack(fill=BOTH, expand=True, pady=4)
        apk_btns = ttk.Frame(apks_tab)
        apk_btns.pack(fill=X, pady=6)
        self._write_button(
            apk_btns,
            text="Заменить APK…",
            command=lambda: self.replace_apk("release"),
        ).pack(side=LEFT)
        self._write_button(
            apk_btns,
            text="Загрузка APK dev",
            command=lambda: self.replace_apk("dev"),
        ).pack(side=LEFT, padx=8)
        self._write_button(
            apk_btns,
            text="APK → dev",
            command=lambda: self.copy_apks_between("release", "dev"),
        ).pack(side=LEFT, padx=8)
        self._write_button(
            apk_btns,
            text="APK → release",
            command=lambda: self.copy_apks_between("dev", "release"),
        ).pack(side=LEFT, padx=8)

        status = ttk.Label(self.root, textvariable=self.status, relief="sunken", anchor=W, padding=6)
        status.pack(fill=X, side="bottom")

    def _on_sections_select(self, _event=None) -> None:
        selected = [
            self._section_ids_order[i]
            for i in self.sections_list.curselection()
            if 0 <= i < len(self._section_ids_order)
        ]
        self.fields["sections"].set(",".join(selected))

    def _refresh_sections_listbox(self, selected_ids: list[str] | None = None) -> None:
        selected = set(selected_ids or [])
        self.sections_list.delete(0, END)
        self._section_ids_order = []
        try:
            sections = load_sections(self._current_apps_dir()) if self._primary_root() or self.apps_dir else []
        except Exception:
            sections = []
        if not sections:
            self.sections_list.configure(state=DISABLED)
            self.sections_hint.configure(text="Нет разделов — кнопка «Разделы…»")
            self.fields["sections"].set("")
            return
        self.sections_list.configure(state=NORMAL)
        self.sections_hint.configure(text="")
        height = min(5, max(1, len(sections)))
        self.sections_list.configure(height=height)
        for idx, section in enumerate(sections):
            self.sections_list.insert(END, section.title)
            self._section_ids_order.append(section.id)
            if section.id in selected:
                self.sections_list.selection_set(idx)
        self._on_sections_select()

    def _set_form_enabled(self, enabled: bool) -> None:
        if self._read_only():
            enabled = False
        state = NORMAL if enabled else DISABLED
        for widget in self._editable_widgets:
            if isinstance(widget, ttk.Combobox):
                widget.configure(state="readonly" if enabled else DISABLED)
            else:
                widget.configure(state=state)
        widgets = [self.summary_text, self.summary_en_text, self.grant_permissions_text]
        for channel_map in self.changelog_texts.values():
            widgets.extend(channel_map.values())
        for widget in widgets:
            widget.configure(state=state)
        try:
            if enabled and self._section_ids_order:
                self.sections_list.configure(state=NORMAL)
            else:
                self.sections_list.configure(state=DISABLED)
        except Exception:
            pass
        self._set_write_actions_enabled(not self._read_only())

    @staticmethod
    def _set_text(widget: ScrolledText, body: str) -> None:
        was = str(widget.cget("state"))
        widget.configure(state=NORMAL)
        widget.delete("1.0", END)
        if body:
            widget.insert("1.0", body)
        widget.configure(state=was)
        widget.edit_reset()

    def _set_changelog_text(self, channel: str, lang: str, body: str) -> None:
        self._set_text(self.changelog_texts[channel][lang], body)

    def _get_changelog_text(self, channel: str, lang: str) -> str:
        return self.changelog_texts[channel][lang].get("1.0", "end-1c")

    def _form_snapshot(self) -> tuple:
        return (
            tuple(var.get() for var in self.fields.values()),
            self.summary_text.get("1.0", "end-1c"),
            self.summary_en_text.get("1.0", "end-1c"),
            self.grant_permissions_text.get("1.0", "end-1c"),
            tuple(
                self._get_changelog_text(channel, lang)
                for channel in ("release", "dev")
                for lang in ("ru", "en")
            ),
        )

    def _is_dirty(self) -> bool:
        return self.selected_id is not None and self._form_snapshot() != self._loaded_snapshot

    def _confirm_discard(self) -> bool:
        """True when it is safe to leave the current form (saved, discarded, or clean)."""
        if not self._is_dirty():
            return True
        answer = messagebox.askyesnocancel(
            "Несохранённые изменения",
            f"Сохранить изменения в «{self.selected_id}»?",
        )
        if answer is None:
            return False
        if answer:
            return self.save_meta(reload_after=False)
        return True

    def on_close(self) -> None:
        if self._confirm_discard():
            self.root.destroy()

    def open_folder(self) -> None:
        folder = self._selected_folder()
        if folder is None:
            try:
                folder = self._current_apps_dir()
            except Exception as exc:
                messagebox.showerror("Ошибка", str(exc))
                return
        self._open_path(folder)

    def open_files_folder(self) -> None:
        if not self.selected_id:
            return
        try:
            folder = files_dir(self._current_apps_dir(), self.selected_id)
            folder.mkdir(parents=True, exist_ok=True)
            self._open_path(folder)
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def _open_path(self, folder: Path) -> None:
        try:
            if sys.platform.startswith("win"):
                os.startfile(folder)  # type: ignore[attr-defined]
            elif sys.platform == "darwin":
                subprocess.Popen(["open", str(folder)])
            else:
                subprocess.Popen(["xdg-open", str(folder)])
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def _primary_root(self) -> Path | None:
        """Yandex is the tree the manager reads. Mail.ru is the fallback only if Yandex is missing."""
        if self.yandex_root is not None and self.yandex_root.exists():
            return self.yandex_root
        if self.mail_root is not None and self.mail_root.exists():
            return self.mail_root
        if self.yandex_root is not None:
            return self.yandex_root
        return self.mail_root

    def _mail_is_fallback(self) -> bool:
        return (
            self.yandex_root is not None
            and not self.yandex_root.exists()
            and self.mail_root is not None
            and self.mail_root.exists()
        )

    def _read_only(self) -> bool:
        """Yandex path is saved but missing: Mail.ru can be viewed, not edited."""
        return self._mail_is_fallback()

    def _refuse_if_readonly(self) -> bool:
        if not self._read_only():
            return False
        messagebox.showinfo(
            "Только просмотр",
            "Яндекс.Диск не найден — правки не записываются",
        )
        return True

    def _refresh_path_labels(self) -> None:
        self.yandex_path_var.set(self._root_label("Яндекс.Диск", self.yandex_root))
        self.mail_path_var.set(self._root_label("Mail.ru", self.mail_root))

    @staticmethod
    def _root_label(title: str, root: Path | None) -> str:
        if root is None:
            return f"{title}: не выбрана"
        if not root.exists():
            return f"{title}: {root} (не найдена)"
        return f"{title}: {root}"

    def _save_roots(self) -> None:
        save_manager_settings(
            ManagerSettings(
                yandex_root="" if self.yandex_root is None else str(self.yandex_root),
                mail_root="" if self.mail_root is None else str(self.mail_root),
                mail_hold=sorted(self._mail_hold),
            ),
            self._settings_path,
        )

    def _restore_settings(self) -> None:
        settings = load_manager_settings(self._settings_path)
        self.yandex_root = Path(settings.yandex_root) if settings.yandex_root else None
        self.mail_root = Path(settings.mail_root) if settings.mail_root else None
        self._mail_hold = set(settings.mail_hold)
        self._mail_stale = bool(self._mail_hold)
        self._refresh_path_labels()
        primary = self._primary_root()
        if primary is None:
            self._show_status("Укажите папки Яндекс.Диска и Mail.ru")
            return
        if not primary.exists():
            self._show_status(f"Сохранённая папка не найдена: {primary}")
            return
        if self.reload(report_errors=False):
            self._reconcile_mail()

    def _normalize_picked_root(self, chosen: Path, *, set_channel: bool = False) -> Path:
        # set_channel kept for call-site compat; channel switcher is gone.
        del set_channel
        if chosen.name == "apps" and chosen.parent.name in ("release", "dev"):
            return chosen.parent.parent
        if chosen.name in ("release", "dev"):
            return chosen.parent
        return chosen

    def _format_publish_note(self, reports: list[ApplyReport]) -> str:
        if not reports:
            return ""
        copied = sum(len(item.copied) for item in reports)
        removed = sum(len(item.removed) for item in reports)
        if copied == 0 and removed == 0:
            return "Mail.ru совпадает"
        return f"Mail.ru: записано {copied}, удалено устаревших {removed}"

    def _require_distinct_roots(self) -> None:
        if self.yandex_root is None or self.mail_root is None:
            return
        if not self.yandex_root.exists() or not self.mail_root.exists():
            missing = self.yandex_root if not self.yandex_root.exists() else self.mail_root
            raise RuntimeError(
                f"Изменения записаны в открытую папку. Вторая папка недоступна: {missing}",
            )
        if self.yandex_root.resolve() == self.mail_root.resolve():
            raise RuntimeError("Папки Яндекс.Диска и Mail.ru совпадают — укажите две разные")

    def _remember_if_seed_only(self, apps_dir: Path) -> None:
        """Remember a Yandex channel that has no published catalog yet."""
        channel = channel_of_apps_dir(apps_dir) or "release"
        if channel in ("release", "dev") and not channel_is_published(apps_dir):
            self._seed_only_channels.add(channel)

    def _confirm_overwrite_of_published_mail(self, apps_dir: Path) -> bool | None:
        """
        Ask before a seed-only Yandex channel replaces a published Mail.ru channel.

        ``None`` means the user refused and Mail.ru must be left as it is.
        ``True`` allows mirroring a still-unpublished source.
        """
        channel = channel_of_apps_dir(apps_dir) or "release"
        if channel not in ("release", "dev") or self.mail_root is None:
            return False
        if channel not in self._seed_only_channels and channel not in self._mail_hold:
            return False
        if not channel_is_published(self.mail_root / channel / "apps"):
            self._seed_only_channels.discard(channel)
            if channel in self._mail_hold:
                self._mail_hold.discard(channel)
                self._save_roots()
            return False
        overwrite = messagebox.askyesno(
            "Mail.ru",
            "На Mail.ru есть каталог, на Яндекс.Диске его нет. Перезаписать Mail.ru?",
        )
        if not overwrite:
            self._mail_hold.add(channel)
            self._save_roots()
            return None
        self._seed_only_channels.discard(channel)
        self._mail_hold.discard(channel)
        self._save_roots()
        return True

    def _publish_current(self, apps_dir: Path | None = None) -> str:
        """Publish both channels (release cards + dual-written catalog/dev APKs)."""
        if self.yandex_root is None or self.mail_root is None:
            return ""
        try:
            self._require_distinct_roots()
            return self._publish_all_channels()
        except Exception:
            self._mail_stale = True
            raise

    def _publish_all_channels(self) -> str:
        if self.yandex_root is None or not self.yandex_root.exists():
            return ""
        if self.mail_root is None:
            return ""
        try:
            self._require_distinct_roots()
            reports = apply_appstore_root(
                self.yandex_root,
                [self.yandex_root, self.mail_root],
                skip_channels=self._mail_hold,
            )
        except Exception:
            self._mail_stale = True
            raise
        self._mail_stale = bool(self._mail_hold)
        return self._format_publish_note(reports)

    def _reconcile_mail(self) -> None:
        """Bring every published Yandex channel onto Mail.ru."""
        if (
            self.yandex_root is None
            or self.mail_root is None
            or not self.yandex_root.exists()
            or not self.mail_root.exists()
        ):
            return
        try:
            note = self._publish_all_channels()
        except Exception as exc:
            self._show_status(f"{self.status.get()} · {exc}")
            return
        if note and note not in self.status.get():
            self._show_status(f"{self.status.get()} · {note}")
        else:
            self._show_status(self.status.get())

    def choose_root(self, which: str) -> None:
        if which not in ("yandex", "mail"):
            return
        if not self._confirm_discard():
            return
        title = (
            "Папка AppStore — Яндекс.Диск"
            if which == "yandex"
            else "Папка AppStore — Mail.ru"
        )
        path = filedialog.askdirectory(title=title)
        if not path:
            return
        try:
            root = self._normalize_picked_root(
                Path(path).expanduser().resolve(),
            )
            candidate_yandex = root if which == "yandex" else self.yandex_root
            candidate_mail = root if which == "mail" else self.mail_root
            if (
                candidate_yandex is not None
                and candidate_mail is not None
                and candidate_yandex.exists()
                and candidate_mail.exists()
                and candidate_yandex.resolve() == candidate_mail.resolve()
            ):
                raise RuntimeError("Папки Яндекс.Диска и Mail.ru должны быть разными")
            if which == "yandex":
                self.yandex_root = root
            else:
                if self.mail_root is None or self.mail_root.resolve() != root.resolve():
                    self._mail_hold.clear()
                    self._mail_stale = False
                self.mail_root = root
            self._save_roots()
            self._refresh_path_labels()
            if which == "mail" and self.yandex_root is not None and self.yandex_root.exists():
                note = self._publish_all_channels()
                base = self.status.get()
                self._show_status(f"{base} · {note}" if note else base)
                return
            self.selected_id = None
            self.apps_dir = None
            self.reload()
            if which == "yandex":
                self._reconcile_mail()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))
            if self._mail_stale:
                self._show_status(f"{self.status.get()} · {exc}")

    def _appstore_root(self) -> Path:
        primary = self._primary_root()
        if primary is not None and primary.exists():
            root = resolve_appstore_root(primary)
            if root is not None:
                return root
            # Bare folder without release/dev — treat as AppStore root and create.
            if not self._read_only():
                (primary / "release" / "apps").mkdir(parents=True, exist_ok=True)
                (primary / "dev" / "apps").mkdir(parents=True, exist_ok=True)
                return primary
            raise RuntimeError("В папке нет release\\ или dev\\")
        if self.apps_dir is not None:
            root = resolve_appstore_root(self.apps_dir)
            if root is not None:
                return root
        raise RuntimeError("Сначала выберите папку Яндекс.Диска или Mail.ru")

    def _current_apps_dir(self) -> Path:
        """Release apps dir — source of card meta / icon / files / sections."""
        return release_apps_of(self._appstore_root())

    def _channel_apps_dir(self, channel: str) -> Path:
        root = self._appstore_root()
        apps = root / channel / "apps"
        if not self._read_only():
            apps.mkdir(parents=True, exist_ok=True)
        return apps

    def reload(self, report_errors: bool = True) -> bool:
        try:
            root = self._appstore_root()
            release_apps = root / "release" / "apps"
            readonly = self._read_only()
            if readonly:
                self._pending_publish = False
                if not release_apps.is_dir():
                    raise FileNotFoundError(f"Нет папки release/apps: {release_apps}")
            else:
                self._remember_if_seed_only(release_apps)
                release_apps.mkdir(parents=True, exist_ok=True)
                (root / "dev" / "apps").mkdir(parents=True, exist_ok=True)
                preview = migrate_store_channels(root, dry_run=True)
                if preview.changed:
                    body = "\n".join(preview.summary_lines())
                    apply = messagebox.askyesno(
                        "Миграция каталога",
                        "Обнаружены изменения для формата release+dev.\n"
                        "Записать на диск?\n\n"
                        f"{body}\n\n"
                        "«Нет» — открыть без миграции (файлы не меняются).",
                    )
                    if apply:
                        report = migrate_store_channels(root, dry_run=False)
                        self._pending_publish = True
                        messagebox.showinfo(
                            "Миграция каталога",
                            "Каталог переведён на формат release+dev\n\n"
                            + "\n".join(report.summary_lines()),
                        )
            self.apps_dir = release_apps
            self.path_label.configure(
                text=f"Карточки: {release_apps} · APK/changelog: release + {root / 'dev' / 'apps'}",
            )
            self.records = scan_dual_apps(root)
            self.tree.delete(*self.tree.get_children())
            self.icon_preview.configure(image="")
            self._icon_photos.clear()
            for record in self.records:
                version = (
                    f"rel {_format_versions(record.release_releases)} · "
                    f"dev {_format_versions(record.dev_releases)}"
                )
                problems = []
                if not record.release_apk_path and not record.has_release_version:
                    problems.append("нет release APK")
                if not record.has_release_version:
                    problems.append("нет release version.json")
                if record.missing_package:
                    problems.append("нет packageName")
                problems.extend(record.download_problems)
                if problems:
                    state = ", ".join(problems)
                elif (record.meta.installMode or "hu") == "phone":
                    state = "телефон"
                else:
                    state = "ок"
                list_icon = self._icon_photo(
                    find_icon_file(record.release_folder),
                    self._list_icon_px,
                )
                self.tree.insert(
                    "",
                    END,
                    iid=record.meta.id,
                    image=list_icon or "",
                    values=(record.meta.id, record.meta.title, version, state),
                    tags=("problem",) if problems else (),
                )
            note = ""
            if self._pending_publish:
                note = self._publish_current(release_apps)
                self._pending_publish = False
            status = f"Приложений: {len(self.records)}"
            if readonly:
                status += " · Яндекс.Диск не найден — только просмотр"
            if note:
                status += f" · {note}"
            self._show_status(status)
            self._refresh_path_labels()
            self._set_write_actions_enabled(not readonly)
            if self.selected_id and self.tree.exists(self.selected_id):
                self.tree.selection_set(self.selected_id)
                self.tree.see(self.selected_id)
                self._fill_form(self.selected_id)
            else:
                self.selected_id = None
                self._clear_form()
                self._set_form_enabled(False)
            return True
        except Exception as exc:
            self._pending_publish = False
            self._show_status(str(exc))
            if report_errors:
                messagebox.showerror("Ошибка", str(exc))
            return False

    def user_reload(self) -> None:
        if self._confirm_discard():
            self.reload()

    def _clear_form(self) -> None:
        for var in self.fields.values():
            var.set("")
        self._set_text(self.summary_text, "")
        self._set_text(self.summary_en_text, "")
        for channel in ("release", "dev"):
            for lang in ("ru", "en"):
                self._set_changelog_text(channel, lang, "")
        self.sections_list.delete(0, END)
        self._section_ids_order = []
        self.files_tree.delete(*self.files_tree.get_children())
        self.apks_tree.delete(*self.apks_tree.get_children())
        self.icon_preview.configure(image="")
        self._loaded_snapshot = None

    def on_select(self, _event=None) -> None:
        sel = self.tree.selection()
        if not sel or sel[0] == self.selected_id:
            return
        if not self._confirm_discard():
            if self.selected_id and self.tree.exists(self.selected_id):
                self.tree.selection_set(self.selected_id)
            return
        self._fill_form(sel[0])

    def _icon_photo(self, path: Path | None, max_px: int) -> PhotoImage | None:
        if path is None:
            return None
        try:
            stat = path.stat()
        except OSError:
            return None
        key = (str(path), stat.st_mtime_ns, stat.st_size, max_px)
        if key in self._icon_photos:
            return self._icon_photos[key]
        photo = None
        try:
            if Image is not None:
                with Image.open(path) as source:
                    picture = source.convert("RGBA")
                picture.thumbnail((max_px, max_px), Image.LANCZOS)
                photo = ImageTk.PhotoImage(picture, master=self.root)
            elif not needs_pillow(path):
                full = PhotoImage(master=self.root, file=str(path))
                factor = subsample_factor(full.width(), full.height(), max_px)
                photo = full.subsample(factor) if factor > 1 else full
        except Exception:
            photo = None
        self._icon_photos[key] = photo
        return photo

    def _fill_files_table(self, record: DualAppRecord) -> None:
        self.files_tree.delete(*self.files_tree.get_children())
        problem_by_name = {}
        for msg in record.download_problems:
            if msg.startswith("нет файла "):
                problem_by_name[msg[len("нет файла "):]] = "нет файла"
            elif msg.startswith("файл ") and msg.endswith(" изменён"):
                problem_by_name[msg[len("файл "):-len(" изменён")]] = "изменён"
        for entry in record.meta.downloadFiles:
            state = problem_by_name.get(entry.name, "ок")
            self.files_tree.insert(
                "",
                END,
                iid=entry.name,
                values=(
                    entry.name,
                    str(entry.sizeBytes),
                    entry.sha256[:12],
                    state,
                ),
                tags=("problem",) if state != "ок" else (),
            )

    def _fill_apks_table(self, record: DualAppRecord) -> None:
        self.apks_tree.delete(*self.apks_tree.get_children())
        rows = []
        for channel, releases in (
            ("release", record.release_releases),
            ("dev", record.dev_releases),
        ):
            for rel in releases:
                cert = (rel.signingCertSha256 or "").strip().lower()
                if not cert and channel == "release" and record.meta.signingCertSha256:
                    cert = record.meta.signingCertSha256[0]
                rows.append(
                    (
                        channel,
                        rel.flavor,
                        f"{rel.versionName} ({rel.versionCode})",
                        rel.apkFileName,
                        (cert[:16] + "…") if len(cert) > 16 else (cert or "—"),
                        (rel.sha256[:12] + "…") if rel.sha256 else "—",
                    ),
                )
        for idx, values in enumerate(rows):
            self.apks_tree.insert("", END, iid=str(idx), values=values)

    def _fill_form(self, app_id: str) -> None:
        record = next((r for r in self.records if r.meta.id == app_id), None)
        if record is None:
            return
        self.selected_id = app_id
        self._set_form_enabled(True)
        m = record.meta
        self.fields["id"].set(m.id)
        self.fields["packageName"].set(m.packageName)
        self.fields["title"].set(m.title)
        self.fields["titleEn"].set(m.titleEn)
        self._set_text(self.summary_text, m.summary)
        self._set_text(self.summary_en_text, m.summaryEn)
        self._set_text(self.grant_permissions_text, format_grant_permissions_text(m.grantPermissions))
        self.fields["publisher"].set(m.publisher)
        self.fields["hu"].set(hu_label(m.hu))
        self.fields["installMode"].set(install_mode_label(m.installMode))
        self.fields["downloadsFolder"].set(m.downloadsFolder)
        self._refresh_sections_listbox(m.sections)
        self.fields["versionRelease"].set(_format_versions(record.release_releases))
        self.fields["versionDev"].set(_format_versions(record.dev_releases))
        icon = find_icon_file(record.release_folder)
        card_icon = self._icon_photo(icon, self._card_icon_px)
        self.icon_preview.configure(image=card_icon or "")
        if icon is not None:
            if card_icon is not None:
                self.fields["iconInfo"].set(icon.name)
            else:
                note = preview_note(icon, pillow_available=Image is not None) or "не удалось открыть"
                self.fields["iconInfo"].set(f"{icon.name} ({note})")
        elif record.meta.icon:
            self.fields["iconInfo"].set(record.meta.icon)
        else:
            self.fields["iconInfo"].set("нет (будет буква / иконка установленного APK)")
        self._fill_files_table(record)
        self._fill_apks_table(record)
        for lang in ("ru", "en"):
            self._set_changelog_text(
                "release",
                lang,
                read_changelog(record.release_folder, lang),
            )
            self._set_changelog_text(
                "dev",
                lang,
                read_changelog(record.dev_folder, lang),
            )
        self._loaded_snapshot = self._form_snapshot()

    def _meta_from_form(self) -> AppMeta:
        record = next((r for r in self.records if r.meta.id == self.selected_id), None)
        if record is not None:
            meta = copy.deepcopy(record.meta)
        else:
            meta = AppMeta(id=self.fields["id"].get().strip(), packageName="", title="")
        sections = [
            s.strip() for s in self.fields["sections"].get().split(",") if s.strip()
        ]
        meta.packageName = self.fields["packageName"].get().strip()
        meta.title = self.fields["title"].get().strip()
        meta.titleEn = self.fields["titleEn"].get().strip()
        meta.summary = self.summary_text.get("1.0", "end-1c").strip()
        meta.summaryEn = self.summary_en_text.get("1.0", "end-1c").strip()
        meta.publisher = self.fields["publisher"].get().strip() or "TBox"
        meta.hu = hu_from_label(self.fields["hu"].get())
        meta.installMode = install_mode_from_label(self.fields["installMode"].get())
        # Cert pin stays on meta (union from APKs); edited only via APK upload.
        meta.sections = sections
        meta.downloadsFolder = self.fields["downloadsFolder"].get().strip()
        meta.grantPermissions = parse_grant_permissions_text(
            self.grant_permissions_text.get("1.0", "end-1c"),
        )
        return meta

    def _selected_folder(self) -> Path | None:
        if not self.selected_id:
            return None
        record = next((r for r in self.records if r.meta.id == self.selected_id), None)
        return None if record is None else record.release_folder

    def _selected_channel_folder(self, channel: str) -> Path | None:
        if not self.selected_id:
            return None
        record = next((r for r in self.records if r.meta.id == self.selected_id), None)
        if record is None:
            return None
        return record.release_folder if channel == "release" else record.dev_folder

    def save_changelogs(self, channel: str = "release") -> None:
        if self._refuse_if_readonly():
            return
        folder = self._selected_channel_folder(channel)
        if folder is None:
            return
        try:
            folder.mkdir(parents=True, exist_ok=True)
            for lang in ("ru", "en"):
                write_changelog(folder, lang, self._get_changelog_text(channel, lang))
            flags = []
            for lang in ("ru", "en"):
                path = find_changelog_file(folder, lang)
                if path is not None and path.stat().st_size > 0:
                    flags.append(path.name)
            note = self._publish_current()
            suffix = f" · {note}" if note else ""
            self._show_status(
                f"Changelog {channel} сохранён "
                f"({', '.join(flags) if flags else 'пустые файлы'}): "
                f"{self.selected_id}{suffix}",
            )
            if self._loaded_snapshot is not None:
                self._loaded_snapshot = self._form_snapshot()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def copy_apks_between(self, source_channel: str, dest_channel: str) -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id or not self._confirm_discard():
            return
        try:
            report = copy_channel_apks(
                self._appstore_root(),
                self.selected_id,
                source_channel=source_channel,
                dest_channel=dest_channel,
                refresh=True,
            )
            self._pending_publish = True
            self.reload()
            self._show_status(f"{report.summary()} · {self.status.get()}")
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def copy_changelogs_between(self, source_channel: str, dest_channel: str) -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id or not self._confirm_discard():
            return
        try:
            report = copy_channel_changelogs(
                self._appstore_root(),
                self.selected_id,
                source_channel=source_channel,
                dest_channel=dest_channel,
                refresh=True,
            )
            self._pending_publish = True
            self.reload()
            self._show_status(f"{report.summary()} · {self.status.get()}")
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def save_meta(self, reload_after: bool = True) -> bool:
        if self._refuse_if_readonly():
            return False
        if not self.selected_id:
            return False
        try:
            release_apps = self._current_apps_dir()
            self._remember_if_seed_only(release_apps)
            meta = self._meta_from_form()
            if meta.id != self.selected_id:
                raise ValueError("id менять нельзя (создайте новое приложение)")
            upsert_meta(release_apps, meta)
            record = next((r for r in self.records if r.meta.id == self.selected_id), None)
            if record is not None:
                for channel, folder in (
                    ("release", record.release_folder),
                    ("dev", record.dev_folder),
                ):
                    folder.mkdir(parents=True, exist_ok=True)
                    for lang in ("ru", "en"):
                        write_changelog(
                            folder,
                            lang,
                            self._get_changelog_text(channel, lang),
                        )
            refresh_published_catalogs(release_apps)
            self._loaded_snapshot = self._form_snapshot()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))
            return False
        self._pending_publish = True
        if reload_after:
            self.reload()
            return True
        try:
            note = self._publish_current()
        except Exception as exc:
            self._pending_publish = False
            messagebox.showerror("Ошибка", str(exc))
            self._show_status(
                f"Сохранено: {meta.id} (описание + changelog) · Mail.ru не обновлена",
            )
            return True
        self._pending_publish = False
        suffix = f" · {note}" if note else ""
        self._show_status(f"Сохранено: {meta.id} (описание + changelog){suffix}")
        return True

    def add_download_files_ui(self) -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id or not self._confirm_discard():
            return
        paths = filedialog.askopenfilenames(title="Файлы для Загрузок")
        if not paths:
            return
        if isinstance(paths, str):
            if not paths.strip():
                return
            paths = (paths,)
        try:
            apps_dir = self._current_apps_dir()
            record = next((r for r in self.records if r.meta.id == self.selected_id), None)
            wrote_folder = False
            if record is not None and not record.meta.downloadsFolder.strip():
                title = record.meta.title or self.selected_id
                try:
                    folder = validate_downloads_folder(title)
                except ValueError:
                    folder = self.selected_id
                meta = copy.deepcopy(record.meta)
                meta.downloadsFolder = folder
                upsert_meta(apps_dir, meta)
                wrote_folder = True
            try:
                added = add_download_files(apps_dir, self.selected_id, list(paths), replace=False)
            except FileExistsError as exc:
                names = str(exc)
                if not messagebox.askyesno("Заменить файлы", f"Заменить: {names}?"):
                    if wrote_folder:
                        self._pending_publish = True
                        self.reload()
                    return
                added = add_download_files(apps_dir, self.selected_id, list(paths), replace=True)
            self._pending_publish = True
            self._show_status(f"Файлов добавлено: {len(added)}")
            self.reload()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def remove_download_files_ui(self) -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id:
            return
        selected = list(self.files_tree.selection())
        if not selected:
            messagebox.showinfo("Файлы", "Выберите файлы в таблице")
            return
        if not messagebox.askyesno(
            "Удалить файлы",
            f"Удалить выбранные файлы ({len(selected)}) из карточки и с диска?",
        ):
            return
        try:
            remove_download_files(self._current_apps_dir(), self.selected_id, selected)
            self._pending_publish = True
            self.reload()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def sections_dialog(self) -> None:
        if self._refuse_if_readonly():
            return
        if not self._confirm_discard():
            return
        try:
            apps_dir = self._current_apps_dir()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))
            return

        dlg = Toplevel(self.root)
        dlg.title("Разделы магазина (release)")
        dlg.transient(self.root)
        dlg.grab_set()
        dlg.geometry("560x360")

        cols = ("title", "titleEn", "count")
        tree = ttk.Treeview(dlg, columns=cols, show="headings", selectmode="browse")
        tree.heading("title", text="Название")
        tree.heading("titleEn", text="Название EN")
        tree.heading("count", text="Приложений")
        tree.column("title", width=200)
        tree.column("titleEn", width=160)
        tree.column("count", width=90, stretch=False)
        tree.pack(fill=BOTH, expand=True, padx=8, pady=8)

        def refresh() -> None:
            tree.delete(*tree.get_children())
            metas = {r.meta.id: r.meta for r in scan_apps(apps_dir)}
            for section in load_sections(apps_dir):
                count = sum(1 for m in metas.values() if section.id in m.sections)
                tree.insert(
                    "",
                    END,
                    iid=section.id,
                    values=(section.title, section.titleEn, count),
                )

        def selected_id() -> str | None:
            sel = tree.selection()
            return sel[0] if sel else None

        last_note = {"text": ""}

        def publish() -> None:
            note = self._publish_current(apps_dir)
            if note:
                last_note["text"] = note
                self._show_status(note)

        def add() -> None:
            title, title_en = self._ask_section_fields(dlg)
            if title is None:
                return
            try:
                add_section(apps_dir, title, title_en or "")
                refresh()
                publish()
            except Exception as exc:
                messagebox.showerror("Ошибка", str(exc), parent=dlg)

        def edit() -> None:
            sid = selected_id()
            if not sid:
                return
            section = next((s for s in load_sections(apps_dir) if s.id == sid), None)
            if section is None:
                return
            title, title_en = self._ask_section_fields(
                dlg,
                initial_title=section.title,
                initial_title_en=section.titleEn,
            )
            if title is None:
                return
            try:
                update_section(apps_dir, sid, title, title_en or "")
                refresh()
                publish()
            except Exception as exc:
                messagebox.showerror("Ошибка", str(exc), parent=dlg)

        def delete() -> None:
            sid = selected_id()
            if not sid:
                return
            item = tree.item(sid)
            count = int(item["values"][2]) if item and item.get("values") else 0
            if not messagebox.askyesno(
                "Удалить раздел",
                f"Удалить раздел «{item['values'][0]}»? "
                f"Он будет снят с {count} приложений.",
                parent=dlg,
            ):
                return
            try:
                delete_section(apps_dir, sid)
                refresh()
                publish()
            except Exception as exc:
                messagebox.showerror("Ошибка", str(exc), parent=dlg)

        def move(delta: int) -> None:
            sid = selected_id()
            if not sid:
                return
            try:
                move_section(apps_dir, sid, delta)
                refresh()
                publish()
                if tree.exists(sid):
                    tree.selection_set(sid)
            except Exception as exc:
                messagebox.showerror("Ошибка", str(exc), parent=dlg)

        btns = ttk.Frame(dlg, padding=8)
        btns.pack(fill=X)
        ttk.Button(btns, text="Добавить…", command=add).pack(side=LEFT)
        ttk.Button(btns, text="Изменить…", command=edit).pack(side=LEFT, padx=4)
        ttk.Button(btns, text="Удалить…", command=delete).pack(side=LEFT)
        ttk.Button(btns, text="Выше", command=lambda: move(-1)).pack(side=LEFT, padx=8)
        ttk.Button(btns, text="Ниже", command=lambda: move(1)).pack(side=LEFT)

        def close() -> None:
            dlg.destroy()
            self.reload()
            if last_note["text"]:
                self._show_status(f"{self.status.get()} · {last_note['text']}")

        ttk.Button(btns, text="Закрыть", command=close).pack(side=RIGHT)
        dlg.protocol("WM_DELETE_WINDOW", close)
        refresh()
        dlg.wait_window()

    def _ask_section_fields(
        self,
        parent,
        initial_title: str = "",
        initial_title_en: str = "",
    ) -> tuple[str | None, str | None]:
        dlg = Toplevel(parent)
        dlg.title("Раздел")
        dlg.transient(parent)
        dlg.grab_set()
        title_var = StringVar(value=initial_title)
        title_en_var = StringVar(value=initial_title_en)
        row1 = ttk.Frame(dlg, padding=8)
        row1.pack(fill=X)
        ttk.Label(row1, text="Название", width=16).pack(side=LEFT)
        ttk.Entry(row1, textvariable=title_var, width=40).pack(side=LEFT, fill=X, expand=True)
        row2 = ttk.Frame(dlg, padding=8)
        row2.pack(fill=X)
        ttk.Label(row2, text="Название EN", width=16).pack(side=LEFT)
        ttk.Entry(row2, textvariable=title_en_var, width=40).pack(side=LEFT, fill=X, expand=True)
        result: dict[str, str | None] = {"title": None, "titleEn": None}

        def ok() -> None:
            result["title"] = title_var.get().strip()
            result["titleEn"] = title_en_var.get().strip()
            dlg.destroy()

        def cancel() -> None:
            result["title"] = None
            result["titleEn"] = None
            dlg.destroy()

        row = ttk.Frame(dlg, padding=8)
        row.pack(fill=X)
        ttk.Button(row, text="OK", command=ok).pack(side=LEFT, padx=4)
        ttk.Button(row, text="Отмена", command=cancel).pack(side=LEFT)
        dlg.wait_window()
        return result["title"], result["titleEn"]

    def replace_apk(self, channel: str = "release") -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id or not self._confirm_discard():
            return
        if channel not in ("release", "dev"):
            raise ValueError(channel)
        title = "Выберите APK (release)" if channel == "release" else "Выберите APK (dev)"
        path = filedialog.askopenfilename(
            title=title,
            filetypes=[("APK", "*.apk"), ("Все файлы", "*.*")],
        )
        if not path:
            return
        try:
            from apk_manifest import read_apk_info

            info = read_apk_info(path)
            guessed = detect_flavor_from_filename(Path(path).name) or "ru"
            flavor = self._ask_flavor(guessed)
            if flavor is None:
                return
            form_meta = self._meta_from_form()
            if form_meta.packageName and form_meta.packageName != info.packageName:
                raise ValueError(
                    f"packageName в форме ({form_meta.packageName}) ≠ APK "
                    f"({info.packageName})",
                )
            if not form_meta.packageName:
                form_meta.packageName = info.packageName
            release_apps = self._current_apps_dir()
            target_apps = self._channel_apps_dir(channel)
            upsert_meta(release_apps, form_meta)
            allow_cert_change = False
            while True:
                try:
                    release = set_apk(
                        target_apps,
                        self.selected_id,
                        Path(path),
                        version_code=None,
                        version_name=None,
                        flavor=flavor,
                        remove_other_apks=True,
                        allow_cert_change=allow_cert_change,
                        extract_icon_from_apk=(channel == "release"),
                        meta_apps_dir=release_apps,
                        dual_write=True,
                    )
                    break
                except CertPinMismatchError as exc:
                    if not messagebox.askyesno(
                        "Смена подписи",
                        f"{exc}\n\nЗаменить pin на сертификат этого APK?",
                    ):
                        self._pending_publish = True
                        self.reload()
                        return
                    allow_cert_change = True
            self._pending_publish = True
            self.reload()
            self._show_status(
                f"APK {channel} [{release.flavor}]: {release.apkFileName} — "
                f"{info.summary()} [{info.source}] · {self.status.get()}",
            )
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def fill_grant_permissions(self) -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id or not self._confirm_discard():
            return
        try:
            release_apps = self._current_apps_dir()
            grants = fill_grant_permissions_from_apk(release_apps, self.selected_id)
            self._set_text(self.grant_permissions_text, format_grant_permissions_text(grants))
            self._loaded_snapshot = self._form_snapshot()
            self._pending_publish = True
            self.reload()
            self._show_status(
                f"grantPermissions: {len(grants)} пункт(ов) из APK · {self.selected_id}",
            )
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def _ask_flavor(self, default: str = "ru") -> str | None:
        """Ask ru / en for the APK being added."""
        dlg = Toplevel(self.root)
        dlg.title("Язык APK (flavor)")
        dlg.transient(self.root)
        dlg.grab_set()
        try:
            initial = normalize_flavor(default)
        except ValueError:
            initial = "ru"
        choice = StringVar(value=initial)
        ttk.Label(
            dlg,
            text="Какой flavor записать в version.json?\n"
            "Только ru / en. Если языка нет — Store возьмёт другой.",
            padding=8,
        ).pack(fill=X)
        for value, label in (
            ("ru", "ru — русская сборка"),
            ("en", "en — English build"),
        ):
            ttk.Radiobutton(dlg, text=label, variable=choice, value=value).pack(
                anchor=W,
                padx=12,
            )
        result: dict[str, str | None] = {"value": None}

        def ok() -> None:
            result["value"] = normalize_flavor(choice.get())
            dlg.destroy()

        def cancel() -> None:
            result["value"] = None
            dlg.destroy()

        row = ttk.Frame(dlg, padding=8)
        row.pack(fill=X)
        ttk.Button(row, text="OK", command=ok).pack(side=LEFT, padx=4)
        ttk.Button(row, text="Отмена", command=cancel).pack(side=LEFT)
        dlg.wait_window()
        return result["value"]

    def replace_icon(self) -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id or not self._confirm_discard():
            return
        path = filedialog.askopenfilename(
            title="Иконка (PNG / WebP / JPEG)",
            filetypes=[
                ("Images", "*.png *.webp *.jpg *.jpeg"),
                ("Все файлы", "*.*"),
            ],
        )
        if not path:
            return
        try:
            dest = set_icon(self._current_apps_dir(), self.selected_id, Path(path))
            self._pending_publish = True
            self.reload()
            self._show_status(f"Иконка: {dest.name} · {self.status.get()}")
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def delete_selected(self) -> None:
        if self._refuse_if_readonly():
            return
        if not self.selected_id:
            return
        if not messagebox.askyesno(
            "Удалить",
            f"Удалить {self.selected_id} из каталога и папку с APK?",
        ):
            return
        try:
            delete_app(self._current_apps_dir(), self.selected_id, remove_files=True)
            self.selected_id = None
            self._pending_publish = True
            self.reload()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def rebuild_catalog(self) -> None:
        if self._refuse_if_readonly():
            return
        try:
            root = self._appstore_root()
            out, _dev = write_dual_catalogs(root)
            self._pending_publish = True
            self.reload()
            messagebox.showinfo(
                "catalog.json",
                f"Обновлён (release + dev):\n{out}\n\n{self.status.get()}",
            )
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))

    def add_dialog(self) -> None:
        if self._refuse_if_readonly():
            return
        if not self._confirm_discard():
            return
        try:
            apps_dir = self._current_apps_dir()
        except Exception as exc:
            messagebox.showerror("Ошибка", str(exc))
            return

        dlg = Toplevel(self.root)
        dlg.title("Добавить приложение")
        dlg.transient(self.root)
        dlg.grab_set()
        vars_map: dict[str, StringVar] = {}
        hu_labels = [label for _, label in HU_CHOICES]
        defaults = {
            "id": "",
            "packageName": "",
            "title": "",
            "summary": "",
            "publisher": "TBox",
            "hu": HU_CHOICES[0][1],
            "versionCode": "",
            "versionName": "",
        }
        entries: dict[str, ttk.Entry] = {}
        for key, default in defaults.items():
            row = ttk.Frame(dlg, padding=4)
            row.pack(fill=X)
            label = key
            if key in ("versionCode", "versionName"):
                label = f"{key} (из APK)"
            elif key == "hu":
                label = "ГУ"
            ttk.Label(row, text=label, width=18).pack(side=LEFT)
            var = StringVar(value=default)
            vars_map[key] = var
            if key == "hu":
                entry = ttk.Combobox(row, textvariable=var, values=hu_labels, state="readonly", width=45)
            else:
                state = DISABLED if key in ("versionCode", "versionName") else NORMAL
                entry = ttk.Entry(row, textvariable=var, width=48, state=state)
            entry.pack(side=LEFT, fill=X, expand=True)
            entries[key] = entry

        apk_var = StringVar(value="")
        apk_row = ttk.Frame(dlg, padding=4)
        apk_row.pack(fill=X)
        apk_hint = StringVar(value="Выберите APK — version/package подставятся сами")

        def pick_apk() -> None:
            path = filedialog.askopenfilename(
                parent=dlg,
                title="APK",
                filetypes=[("APK", "*.apk")],
            )
            if not path:
                return
            try:
                from apk_manifest import read_apk_info

                info = read_apk_info(path)
            except Exception as exc:
                messagebox.showerror("APK", str(exc), parent=dlg)
                return
            apk_var.set(path)
            vars_map["packageName"].set(info.packageName)
            vars_map["versionCode"].set(str(info.versionCode))
            vars_map["versionName"].set(info.versionName)
            if not vars_map["title"].get().strip() and info.label:
                vars_map["title"].set(info.label)
            if not vars_map["id"].get().strip():
                # Suggest id from package last segment
                suggested = info.packageName.rsplit(".", 1)[-1].lower()
                vars_map["id"].set(suggested)
            apk_hint.set(info.summary() + f" [{info.source}]")

        ttk.Label(apk_row, text="APK", width=18).pack(side=LEFT)
        ttk.Entry(apk_row, textvariable=apk_var).pack(side=LEFT, fill=X, expand=True)
        ttk.Button(apk_row, text="…", width=3, command=pick_apk).pack(side=LEFT)
        ttk.Label(dlg, textvariable=apk_hint, padding=4).pack(fill=X)

        def submit() -> None:
            try:
                apk = Path(apk_var.get()) if apk_var.get().strip() else None
                package = vars_map["packageName"].get().strip()
                if apk is not None:
                    from apk_manifest import read_apk_info

                    info = read_apk_info(apk)
                    package = info.packageName
                    vars_map["packageName"].set(package)
                    vars_map["versionCode"].set(str(info.versionCode))
                    vars_map["versionName"].set(info.versionName)
                meta = AppMeta(
                    id=vars_map["id"].get().strip(),
                    packageName=package,
                    title=vars_map["title"].get().strip(),
                    summary=vars_map["summary"].get().strip(),
                    publisher=vars_map["publisher"].get().strip() or "TBox",
                    hu=hu_from_label(vars_map["hu"].get()),
                )
                flavor = None
                if apk is not None:
                    from appstore_catalog import detect_flavor_from_filename

                    guessed = detect_flavor_from_filename(apk.name) or "ru"
                    flavor = self._ask_flavor(guessed)
                    if flavor is None:
                        return
                add_app(
                    apps_dir,
                    meta,
                    apk_source=apk,
                    # None → set_apk читает манифест APK
                    version_code=None,
                    version_name=None,
                    flavor=flavor,
                )
                dlg.destroy()
                self.selected_id = meta.id
                self._pending_publish = True
                self.reload()
            except Exception as exc:
                messagebox.showerror("Ошибка", str(exc), parent=dlg)

        ttk.Button(dlg, text="Создать", command=submit).pack(pady=10)


def _enable_windows_dpi_awareness() -> None:
    """Without this Windows bitmap-scales the window on 125–200 % displays (blurry text)."""
    if not sys.platform.startswith("win"):
        return
    try:
        import ctypes

        ctypes.windll.shcore.SetProcessDpiAwareness(1)
    except Exception:
        try:
            ctypes.windll.user32.SetProcessDPIAware()
        except Exception:
            pass


def _apply_style(root: Tk) -> None:
    style = ttk.Style(root)
    if "vista" in style.theme_names():
        style.theme_use("vista")
    from tkinter import font as tkfont

    base = tkfont.nametofont("TkDefaultFont")
    if base.cget("size") < 10:
        for name in ("TkDefaultFont", "TkTextFont", "TkHeadingFont", "TkMenuFont"):
            tkfont.nametofont(name).configure(size=10)
    # Row height follows the font, otherwise rows overlap on HiDPI.
    line = tkfont.nametofont("TkDefaultFont").metrics("linespace")
    style.configure("Treeview", rowheight=int(line * 1.5))


def main() -> int:
    _enable_windows_dpi_awareness()
    try:
        root = Tk()
    except Exception as exc:
        print(
            "Не удалось запустить GUI (нужен Python с tkinter).\n"
            "На Windows ставьте python.org и отметьте tcl/tk.\n"
            f"Детали: {exc}",
            file=sys.stderr,
        )
        return 1
    try:
        _apply_style(root)
        AppStoreManagerApp(root)
        root.mainloop()
        return 0
    except Exception:
        traceback.print_exc()
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
