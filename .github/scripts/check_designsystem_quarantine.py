#!/usr/bin/env python3
"""HycoHyco デザインシステム隔離ルールの静的検査スクリプト。"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import re
import sys

# Stage 1E 完了により常時有効化
ENABLE_STAGE_1_CONTAINER_BAN = True

# Stage 4 (M-Purge) 完了により既定で全 Material 3 / Material Icons 隔離を強制
ENABLE_STAGE_4_FULL_PURGE = True

# Stage 1B 完了により ui/designsystem/ 内の逆依存例外はゼロ化
STAGE_1B_LEGACY_REVERSE_DEP_ALLOWLIST: frozenset[str] = frozenset()

SOURCE_ROOT_REL = Path("app/src/main/java/com/github/stm7128/hycohyco")

IMPORT_RE = re.compile(
    r"^\s*import\s+([A-Za-z_][A-Za-z0-9_.*]*)(?:\s+as\s+([A-Za-z_][A-Za-z0-9_]*))?\s*;?\s*$"
)
INLINE_MIUIX_RE = re.compile(r"\btop\.yukonga\.miuix\.")
INLINE_M3_OR_MIUIX_RE = re.compile(r"\b(?:androidx\.compose\.material3|top\.yukonga\.miuix)\.")
INLINE_REVERSE_DEP_RE = re.compile(
    r"\bcom\.github\.stm7128\.hycohyco\."
    r"(?:data|player|ui\.(?:home|search|library|settings|player|shorts|user|series|setup|main|common|widget))\b"
)
INLINE_BANNED_M3_RE = re.compile(
    r"\bandroidx\.compose\.material3\."
    r"(ModalBottomSheet\w*|rememberModalBottomSheetState|AlertDialog|TabRow|ScrollableTabRow|"
    r"Tab|Slider\w*|Button|ButtonDefaults|OutlinedButton|TextButton|"
    r"CircularProgressIndicator|LinearProgressIndicator|"
    r"DropdownMenu\w*|ExposedDropdownMenu\w*|"
    r"OutlinedTextField\w*|DatePicker\w*|rememberDatePickerState|SelectableDates|"
    r"ExperimentalMaterial3Api)\b"
)
INLINE_WINDOW_DIALOG_RE = re.compile(r"\bandroidx\.compose\.ui\.window\.Dialog\b")
INLINE_MATERIAL_COLORSCHEME_RE = re.compile(r"\bMaterialTheme\s*\.\s*colorScheme\b")
INLINE_HARDCODED_BLUE_RE = re.compile(r"(?i)\bColor\s*\(\s*0xFF00(?:95|C8)FF\s*\)")
INLINE_ANY_M3_RE = re.compile(r"\bandroidx\.compose\.material3\.([A-Za-z_][A-Za-z0-9_]*)\b")
INLINE_ANY_MATERIAL_ICONS_RE = re.compile(r"\bandroidx\.compose\.material\.icons\.")
INLINE_MATERIAL_ICONS_OBJECT_RE = re.compile(
    r"\bIcons\s*\.\s*(?:Default|Filled|Outlined|Rounded|Sharp|AutoMirrored)\b"
)
INLINE_MATERIAL_TYPOGRAPHY_RE = re.compile(r"\bMaterialTheme\s*\.\s*typography\b")
COLLECTED_FLOW_VAR_RE = re.compile(
    r"\bval\s+([A-Za-z_][A-Za-z0-9_]*)\s+(?:by|=)\s+[^\n]*\bcollectAsState(?:WithLifecycle)?\s*\("
)
HYCO_TEXTFIELD_CALL_RE = re.compile(r"\bHycoTextField\s*\(")
VALUE_ARG_RE = re.compile(r"\bvalue\s*=\s*([A-Za-z_][A-Za-z0-9_.]*)")
ON_VALUE_CHANGE_VM_REF_RE = re.compile(
    r"\bonValueChange\s*=\s*(?:[A-Za-z_][A-Za-z0-9_]*)?[Vv]iew[Mm]odel\s*::\s*[A-Za-z_][A-Za-z0-9_]*"
)

# Stage 4 禁止 M3 シンボル追加ヒント
STAGE4_REPLACEMENT_HINTS: dict[str, str] = {
    "Text": "HycoText",
    "Icon": "HycoIcon",
    "IconButton": "HycoIconButton",
    "Surface": "HycoSurface",
    "HorizontalDivider": "HycoHorizontalDivider",
    "VerticalDivider": "HycoVerticalDivider",
    "MaterialTheme": "HycoTheme.colors / HycoTheme.typography",
    "LocalContentColor": "HycoSurface / HycoTheme.colors",
    "LocalTextStyle": "HycoTheme.typography",
}

# Stage 1 禁止 M3 シンボル -> 代替 Hyco* ヒント
M3_REPLACEMENT_HINTS: dict[str, str] = {
    "ModalBottomSheet": "HycoModalBottomSheet",
    "ModalBottomSheetProperties": "HycoModalBottomSheet",
    "rememberModalBottomSheetState": "HycoModalBottomSheet (visible 契約)",
    "AlertDialog": "HycoAlertDialog",
    "TabRow": "HycoTabRow(scrollable = false)",
    "ScrollableTabRow": "HycoTabRow(scrollable = true)",
    "Tab": "HycoTabRow(tabs = ...)",
    "Slider": "HycoSlider (またはカスタム Canvas)",
    "SliderDefaults": "HycoSlider (またはカスタム Canvas)",
    "Button": "HycoButton",
    "ButtonDefaults": "HycoButton",
    "OutlinedButton": "HycoButton(isOutlined = true)",
    "TextButton": "HycoTextButton",
    "CircularProgressIndicator": "HycoProgressIndicator",
    "LinearProgressIndicator": "HycoLinearProgressIndicator",
    "DropdownMenu": "HycoDropdownPreference",
    "DropdownMenuItem": "HycoDropdownPreference",
    "ExposedDropdownMenuBox": "HycoDropdownPreference",
    "ExposedDropdownMenuDefaults": "HycoDropdownPreference",
    "OutlinedTextField": "HycoTextField",
    "OutlinedTextFieldDefaults": "HycoTextField",
    "DatePicker": "HycoDatePickerDialog",
    "DatePickerDialog": "HycoDatePickerDialog",
    "DatePickerDefaults": "HycoDatePickerDialog",
    "rememberDatePickerState": "HycoDatePickerDialog",
    "SelectableDates": "HycoDatePickerDialog",
    "ExperimentalMaterial3Api": "ui/designsystem/ 内へ隔離",
}


@dataclass(frozen=True)
class Violation:
    file_path: str
    line: int
    rule: str
    message: str
    hint: str

    def format(self) -> str:
        return f"ERROR: {self.file_path}:{self.line}: [{self.rule}] {self.message} -> 代替: {self.hint}"


def strip_comments_and_strings(source: str) -> str:
    """行番号を保持したまま Kotlin のコメントと文字列リテラルを空白へ置換する。"""
    out: list[str] = []
    i = 0
    n = len(source)
    block_depth = 0
    in_line_comment = False
    in_raw_string = False
    in_string = False

    while i < n:
        ch = source[i]
        nxt = source[i + 1] if i + 1 < n else ""

        if in_line_comment:
            if ch == "\n":
                in_line_comment = False
                out.append("\n")
            else:
                out.append(" ")
            i += 1
            continue

        if block_depth > 0:
            if ch == "/" and nxt == "*":
                block_depth += 1
                out.extend((" ", " "))
                i += 2
            elif ch == "*" and nxt == "/":
                block_depth -= 1
                out.extend((" ", " "))
                i += 2
            elif ch == "\n":
                out.append("\n")
                i += 1
            else:
                out.append(" ")
                i += 1
            continue

        if in_raw_string:
            if source.startswith('"""', i):
                in_raw_string = False
                out.extend((" ", " ", " "))
                i += 3
            elif ch == "\n":
                out.append("\n")
                i += 1
            else:
                out.append(" ")
                i += 1
            continue

        if in_string:
            if ch == "\\" and i + 1 < n:
                out.append("\n" if nxt == "\n" else " ")
                out.append(" ")
                i += 2
            elif ch == '"':
                in_string = False
                out.append(" ")
                i += 1
            elif ch == "\n":
                in_string = False
                out.append("\n")
                i += 1
            else:
                out.append(" ")
                i += 1
            continue

        if ch == "/" and nxt == "/":
            in_line_comment = True
            out.extend((" ", " "))
            i += 2
        elif ch == "/" and nxt == "*":
            block_depth = 1
            out.extend((" ", " "))
            i += 2
        elif source.startswith('"""', i):
            in_raw_string = True
            out.extend((" ", " ", " "))
            i += 3
        elif ch == '"':
            in_string = True
            out.append(" ")
            i += 1
        else:
            out.append(ch)
            i += 1

    return "".join(out)


def _check_designsystem_reverse_dep(
    rel_pkg_path: str, file_name: str, target_expr: str, stage: int
) -> bool:
    if stage == 0 and file_name in STAGE_1B_LEGACY_REVERSE_DEP_ALLOWLIST:
        return False
    return bool(INLINE_REVERSE_DEP_RE.search(target_expr))


def _extract_balanced_call_args(source: str, open_paren_index: int) -> str:
    """開き括弧位置から対応する閉じ括弧までの引数テキストを返す。"""
    depth = 0
    for idx in range(open_paren_index, len(source)):
        ch = source[idx]
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return source[open_paren_index + 1 : idx]
    return source[open_paren_index + 1 :]


def _inspect_hyco_textfield_flow_binding(cleaned: str, display_path: str) -> list[Violation]:
    """HycoTextField への StateFlow / uiState 直結による IME 競合パターンを検査する。"""
    collected_vars = set(COLLECTED_FLOW_VAR_RE.findall(cleaned))
    violations: list[Violation] = []
    for match in HYCO_TEXTFIELD_CALL_RE.finditer(cleaned):
        args_text = _extract_balanced_call_args(cleaned, match.end() - 1)
        call_line = cleaned.count("\n", 0, match.start()) + 1
        value_match = VALUE_ARG_RE.search(args_text)
        if value_match:
            expr = value_match.group(1)
            root_ident = expr.split(".", 1)[0]
            if root_ident in collected_vars or expr.startswith("uiState.") or root_ident == "uiState":
                arg_line = call_line + args_text.count("\n", 0, value_match.start())
                violations.append(
                    Violation(
                        display_path,
                        arg_line,
                        "HYCO_TEXTFIELD_DIRECT_FLOW_VALUE",
                        f"HycoTextField の value に StateFlow / uiState 由来の値 ({expr}) が直接渡されています",
                        "シート・画面内の同期 MutableState<String> で入力草稿を保持し onValueChange で同期更新する",
                    )
                )
        vm_ref_match = ON_VALUE_CHANGE_VM_REF_RE.search(args_text)
        if vm_ref_match:
            arg_line = call_line + args_text.count("\n", 0, vm_ref_match.start())
            violations.append(
                Violation(
                    display_path,
                    arg_line,
                    "HYCO_TEXTFIELD_DIRECT_FLOW_VALUE",
                    "HycoTextField の onValueChange に ViewModel メソッド参照が直接渡されています",
                    "同期 MutableState<String> を更新してから ViewModel へ通知する",
                )
            )
    return violations


def inspect_file(file_path: Path, repo_root: Path, stage: int) -> list[Violation]:
    """単一 Kotlin ファイルに対して隔離ルールを適用し、違反一覧を返す。"""
    raw_text = file_path.read_text(encoding="utf-8")
    cleaned = strip_comments_and_strings(raw_text)

    abs_source_root = (repo_root / SOURCE_ROOT_REL).resolve()
    resolved_file = file_path.resolve()
    try:
        rel_pkg = resolved_file.relative_to(abs_source_root).as_posix()
    except ValueError:
        rel_pkg = resolved_file.relative_to(repo_root.resolve()).as_posix()

    display_path = resolved_file.relative_to(repo_root.resolve()).as_posix()
    in_designsystem = rel_pkg.startswith("ui/designsystem/")
    in_widget = rel_pkg.startswith("ui/widget/")
    file_name = file_path.name
    violations: list[Violation] = []

    for lineno, line in enumerate(cleaned.splitlines(), start=1):
        m_import = IMPORT_RE.match(line)
        if m_import:
            fqn = m_import.group(1)

            if not in_designsystem and fqn.startswith("top.yukonga.miuix."):
                violations.append(
                    Violation(
                        display_path, lineno, "NO_EXTERNAL_MIUIX",
                        f"ui/designsystem/ 外での Miuix 直接 import ({fqn})",
                        "ui/designsystem/components/ の Hyco* ラッパー",
                    )
                )

            if in_widget and (
                fqn.startswith("androidx.compose.material3.") or fqn.startswith("top.yukonga.miuix.")
            ):
                violations.append(
                    Violation(
                        display_path, lineno, "NO_WIDGET_UI_LIB",
                        f"ui/widget/ への Material 3 / Miuix 混入 ({fqn})",
                        "androidx.glance.* コンポーネント",
                    )
                )

            if in_designsystem and _check_designsystem_reverse_dep(rel_pkg, file_name, fqn, stage):
                violations.append(
                    Violation(
                        display_path, lineno, "NO_DESIGNSYSTEM_REVERSE_DEP",
                        f"ui/designsystem/ からの逆依存 import ({fqn})",
                        "ui/common/・ui/common/video/ 移設またはコールバック注入",
                    )
                )

            if stage >= 1 and not in_designsystem:
                if fqn == "androidx.compose.ui.window.Dialog":
                    violations.append(
                        Violation(
                            display_path, lineno, "STAGE1_BANNED_M3",
                            f"ui/designsystem/ 外での {fqn} 直接 import",
                            "HycoCustomDialog",
                        )
                    )
                elif fqn.startswith("androidx.compose.material3."):
                    symbol = fqn.rsplit(".", 1)[-1]
                    if symbol == "*":
                        violations.append(
                            Violation(
                                display_path, lineno, "STAGE1_BANNED_M3_WILDCARD",
                                f"ui/designsystem/ 外での Material 3 ワイルドカード import ({fqn})",
                                "必要な許可済みシンボル明示または Hyco* ラッパー",
                            )
                        )
                    elif symbol in M3_REPLACEMENT_HINTS:
                        violations.append(
                            Violation(
                                display_path, lineno, "STAGE1_BANNED_M3",
                                f"ui/designsystem/ 外での M3 API 直接 import ({symbol})",
                                M3_REPLACEMENT_HINTS[symbol],
                            )
                        )
                    elif stage >= 4:
                        violations.append(
                            Violation(
                                display_path, lineno, "STAGE4_BANNED_M3_ALL",
                                f"ui/designsystem/ 外での Material 3 API 直接 import ({fqn})",
                                STAGE4_REPLACEMENT_HINTS.get(symbol, "ui/designsystem/ 内の Hyco* ラッパー"),
                            )
                        )
                elif stage >= 4 and fqn.startswith("androidx.compose.material.icons."):
                    violations.append(
                        Violation(
                            display_path, lineno, "STAGE4_BANNED_MATERIAL_ICONS",
                            f"ui/designsystem/ 外での Material Icons 直接 import ({fqn})",
                            "HycoIcons",
                        )
                    )
            continue

        # import 行以外の完全修飾呼び出し・トークン検査
        if not in_designsystem and INLINE_MIUIX_RE.search(line):
            violations.append(
                Violation(
                    display_path, lineno, "NO_EXTERNAL_MIUIX",
                    "ui/designsystem/ 外での Miuix 完全修飾参照",
                    "ui/designsystem/components/ の Hyco* ラッパー",
                )
            )

        if in_widget and INLINE_M3_OR_MIUIX_RE.search(line):
            violations.append(
                Violation(
                    display_path, lineno, "NO_WIDGET_UI_LIB",
                    "ui/widget/ での Material 3 / Miuix 完全修飾参照",
                    "androidx.glance.* コンポーネント",
                )
            )

        if in_designsystem and _check_designsystem_reverse_dep(rel_pkg, file_name, line, stage):
            violations.append(
                Violation(
                    display_path, lineno, "NO_DESIGNSYSTEM_REVERSE_DEP",
                    "ui/designsystem/ からの逆依存参照",
                    "ui/common/・ui/common/video/ 移設またはコールバック注入",
                )
            )

        if stage >= 1 and not in_designsystem:
            matched_stage1_spans: set[tuple[int, int]] = set()
            for match in INLINE_BANNED_M3_RE.finditer(line):
                matched_stage1_spans.add(match.span())
                sym = match.group(1)
                hint = M3_REPLACEMENT_HINTS.get(sym, "ui/designsystem/ の Hyco* ラッパー")
                violations.append(
                    Violation(
                        display_path, lineno, "STAGE1_BANNED_M3",
                        f"ui/designsystem/ 外での Material 3 完全修飾参照 ({sym})",
                        hint,
                    )
                )

            if stage >= 4:
                for match in INLINE_ANY_M3_RE.finditer(line):
                    if any(s <= match.start() and match.end() <= e for s, e in matched_stage1_spans):
                        continue
                    sym = match.group(1)
                    hint = STAGE4_REPLACEMENT_HINTS.get(sym, "ui/designsystem/ 内の Hyco* ラッパー")
                    violations.append(
                        Violation(
                            display_path, lineno, "STAGE4_BANNED_M3_ALL",
                            f"ui/designsystem/ 外での Material 3 完全修飾参照 ({sym})",
                            hint,
                        )
                    )

                if INLINE_ANY_MATERIAL_ICONS_RE.search(line) or INLINE_MATERIAL_ICONS_OBJECT_RE.search(line):
                    violations.append(
                        Violation(
                            display_path, lineno, "STAGE4_BANNED_MATERIAL_ICONS",
                            "ui/designsystem/ 外での Material Icons 直接参照",
                            "HycoIcons",
                        )
                    )

                if INLINE_MATERIAL_TYPOGRAPHY_RE.search(line):
                    violations.append(
                        Violation(
                            display_path, lineno, "STAGE4_BANNED_TYPOGRAPHY_TOKEN",
                            "ui/designsystem/ 外での MaterialTheme.typography 直接参照",
                            "HycoTheme.typography",
                        )
                    )

            if INLINE_WINDOW_DIALOG_RE.search(line):
                violations.append(
                    Violation(
                        display_path, lineno, "STAGE1_BANNED_M3",
                        "ui/designsystem/ 外での androidx.compose.ui.window.Dialog 直接参照",
                        "HycoCustomDialog",
                    )
                )

            if INLINE_MATERIAL_COLORSCHEME_RE.search(line):
                violations.append(
                    Violation(
                        display_path, lineno, "STAGE1_BANNED_COLOR_TOKEN",
                        "ui/designsystem/ 外での MaterialTheme.colorScheme 直接参照",
                        "HycoTheme.colors",
                    )
                )

            if INLINE_HARDCODED_BLUE_RE.search(line):
                violations.append(
                    Violation(
                        display_path, lineno, "STAGE1_BANNED_HARDCODED_BLUE",
                        "ハードコード青色（0xFF0095FF / 0xFF00C8FF）の直接記述",
                        "HycoTheme.colors.primary（非 Composable 関数は Color 引数渡し）",
                    )
                )

    if not in_designsystem:
        violations.extend(_inspect_hyco_textfield_flow_binding(cleaned, display_path))

    return violations


def run_checks(repo_root: Path, stage: int) -> list[Violation]:
    """リポジトリ配下の全 Kotlin ソースを検査する。"""
    search_root = repo_root / "app/src/main/java"
    if not search_root.exists():
        return []
    kt_files = sorted(search_root.rglob("*.kt"))
    all_violations: list[Violation] = []
    for kt_file in kt_files:
        all_violations.extend(inspect_file(kt_file, repo_root, stage))
    return all_violations


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="HycoHyco デザインシステム隔離チェック")
    parser.add_argument("--root", type=Path, default=Path("."), help="リポジトリルートパス")
    default_stage = 4 if ENABLE_STAGE_4_FULL_PURGE else (1 if ENABLE_STAGE_1_CONTAINER_BAN else 0)
    parser.add_argument(
        "--stage",
        type=int,
        choices=(0, 1, 4),
        default=default_stage,
        help="適用ステージ (0: 境界/Miuix のみ, 1: Stage 1 コンテナ/色検査, 4: Stage 4 全 M3/Icons 全面禁止)",
    )
    args = parser.parse_args(argv)

    violations = run_checks(args.root, args.stage)
    print(f"[Quarantine Check] stage={args.stage}, violations={len(violations)}")
    for v in violations:
        print(v.format())
    return 1 if violations else 0


if __name__ == "__main__":
    sys.exit(main())
