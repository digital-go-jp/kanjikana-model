#!/usr/bin/env python3
"""Run the Core CLI and aggregate the private benchmark without publishing names."""

from __future__ import annotations

import argparse
import csv
import os
import re
import subprocess
import sys
import tempfile
import uuid
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from xml.sax.saxutils import quoteattr

ROOT = Path(__file__).resolve().parent.parent
BENCHMARK = ROOT / "benchmark"
RESOURCES = ROOT / "core" / "src" / "main" / "resources"
STRATEGIES: tuple[str, ...] = (
    "ONLY_DICT", "ONLY_STAT", "ONLY_AI_GENERATE", "ONLY_AI_CLASSIFY",
    "ENSEMBLE", "CLASSIFY_ENSEMBLE", "GENERATE_ENSEMBLE", "BASIC",
)
ENSEMBLES = {"ENSEMBLE", "CLASSIFY_ENSEMBLE", "GENERATE_ENSEMBLE"}
FOREIGN_PATTERN = re.compile(r"^[Ａ-Ｚａ-ｚ０-９a-zA-z　＿]+$")
DICT_KEYS = {"DIC_ITAIJI", "DIC_RELIABLE", "DIC_UNRELIABLE", "DIC_TANKANJI", "FOREIGNER_DIC"}
STAT_KEYS = {"DIC_ITAIJI", "DIC_STATISTICS"}
CLASSIFY_KEYS = {
    f"AI_CLASSIFY_{language}{suffix}"
    for language in ("J", "E")
    for suffix in ("", "_PARAM", "_VOCAB")
}
GENERATE_KEYS = {
    "AI_DECODER", "AI_ENCODER", "AI_GENERATOR", "AI_PARAMS", "AI_POSENC",
    "AI_SRCEMB", "AI_TGTEMB", "AI_SRCVOCAB", "AI_TGTVOCAB",
}
MAX_INPUT_BYTES = 100 * 1024 * 1024
MAX_RECORDS = 1_000_000
csv.field_size_limit(8192)


class BenchmarkError(Exception):
    """A failure whose message does not contain input records."""


@dataclass
class Counts:
    tp: int = 0
    fp: int = 0
    tn: int = 0
    fn: int = 0

    def add(self, actual: int, predicted: bool) -> None:
        if actual == 1:
            if predicted:
                self.tp += 1
            else:
                self.fn += 1
        elif predicted:
            self.fp += 1
        else:
            self.tn += 1

    def row(self) -> list[int | float]:
        total = self.tp + self.fp + self.tn + self.fn
        accuracy = (self.tp + self.tn) / total if total else 0.0
        precision = self.tp / (self.tp + self.fp) if self.tp + self.fp else 0.0
        recall = self.tp / (self.tp + self.fn) if self.tp + self.fn else 0.0
        f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
        return [total, self.tp, self.fp, self.tn, self.fn, accuracy, precision, recall, f1]


@dataclass
class StrategyResult:
    counts: dict[str, Counts]
    elapsed_ms_per_record: float


def required_keys(strategies: list[str]) -> set[str]:
    keys = {"DIC_ITAIJI"}
    for strategy in strategies:
        if strategy in {"BASIC", "ONLY_DICT", *ENSEMBLES}:
            keys.update(DICT_KEYS)
        if strategy in {"ONLY_STAT", *ENSEMBLES}:
            keys.update(STAT_KEYS)
        if strategy in {"ONLY_AI_CLASSIFY", "CLASSIFY_ENSEMBLE", "ENSEMBLE"}:
            keys.update(CLASSIFY_KEYS)
        if strategy in {"ONLY_AI_GENERATE", "GENERATE_ENSEMBLE", "ENSEMBLE"}:
            keys.update(GENERATE_KEYS)
    return keys


def check_resources(directory: Path, strategies: list[str]) -> tuple[bytes, str]:
    """Check configured resource paths before the JVM can silently fall back."""
    if not directory.is_dir() or directory.is_symlink():
        raise BenchmarkError("リソースディレクトリがないか、シンボリックリンクである。")
    props_path = directory / "kanjikana.properties"
    if not props_path.is_file() or props_path.is_symlink():
        raise BenchmarkError("kanjikana.properties がないか、シンボリックリンクである。")
    content = props_path.read_bytes()
    if len(content) > 1024 * 1024:
        raise BenchmarkError("kanjikana.properties が大きすぎる。")
    properties: dict[str, str] = {}
    for line in content.decode("iso-8859-1").splitlines():
        if not line.strip() or line.lstrip().startswith(("#", "!")):
            continue
        match = re.fullmatch(r"\s*([A-Za-z0-9_]+)\s*=\s*([^\\]*?)\s*", line)
        if not match:
            raise BenchmarkError("リソース設定の形式に対応していない。")
        key, value = match.groups()
        if key in properties:
            raise BenchmarkError(f"リソース設定が重複している: {key}")
        properties[key] = value
    missing: list[str] = []
    root = directory.resolve(strict=True)
    for key in sorted(required_keys(strategies)):
        value = properties.get(key, "")
        parts = value.removeprefix("/").split("/")
        if not value.startswith("/") or any(p in {"", ".", ".."} for p in parts) or "\\" in value:
            missing.append(key)
            continue
        path = root.joinpath(*parts)
        if any(root.joinpath(*parts[:i]).is_symlink() for i in range(1, len(parts) + 1)):
            missing.append(key)
        elif not path.is_file() or path.stat().st_size == 0:
            missing.append(key)
    if missing:
        raise BenchmarkError("必要なリソースがないか設定が不正である: " + ", ".join(missing))
    version = properties.get("VERSION", "")
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,63}", version):
        raise BenchmarkError("リソース設定の VERSION がないか不正である。")
    return content, version


def prepare_input(source: Path, destination: Path) -> tuple[int, int]:
    if not source.is_file() or source.is_symlink():
        raise BenchmarkError("benchmark/input.txt がないか、シンボリックリンクである。")
    if source.stat().st_size > MAX_INPUT_BYTES:
        raise BenchmarkError("入力ファイルが100 MiBを超えている。")
    used = skipped = 0
    try:
        with source.open(encoding="utf-8-sig", newline="") as src, destination.open("w", encoding="utf-8", newline="\n") as dst:
            reader = csv.reader(src, strict=True)
            for number, row in enumerate(reader, 1):
                if number > MAX_RECORDS:
                    raise BenchmarkError("入力が100万行を超えている。")
                if len(row) != 4 or not row[0].strip().isascii() or not row[0].strip().isdigit():
                    raise BenchmarkError(f"入力の{number}行目は4列の連番付きCSVではない。")
                try:
                    label = int(row[3].strip())
                except ValueError:
                    raise BenchmarkError(f"入力の{number}行目の正誤が数値ではない。") from None
                if label not in (1, 2):
                    skipped += 1
                    continue
                if any(not field.strip() or any(c in field for c in ",\r\n") for field in row[1:3]):
                    raise BenchmarkError(f"入力の{number}行目の氏名が空かCLIで扱えない。")
                dst.write(",".join((row[0].strip(), row[1], row[2], str(label))) + "\n")
                used += 1
    except (csv.Error, UnicodeError) as exc:
        raise BenchmarkError("入力CSVの形式またはUTF-8が不正である。") from exc
    if not used:
        raise BenchmarkError("正誤が1または2の行がない。")
    return used, skipped


def aggregate(input_path: Path, output_path: Path, strategy: str) -> StrategyResult:
    counts = {group: Counts() for group in ("all", "foreign", "japanese")}
    first_end: datetime | None = None
    last_end: datetime | None = None
    try:
        with input_path.open(encoding="utf-8") as source, output_path.open(encoding="utf-8") as result:
            for number, expected in enumerate(source, 1):
                line = result.readline()
                if not line:
                    raise BenchmarkError(f"{strategy}: 出力行が不足している（{number}行目）。")
                parts = line.rstrip("\r\n").split(",", 6)
                original = expected.rstrip("\r\n").split(",")
                if len(parts) < 7 or parts[:4] != original or parts[4] not in {"true", "false"}:
                    raise BenchmarkError(f"{strategy}: 出力形式または行の順序が不正である（{number}行目）。")
                try:
                    score = int(parts[5])
                except ValueError:
                    raise BenchmarkError(f"{strategy}: スコアが不正である（{number}行目）。") from None
                if not 0 <= score <= 100 or (parts[4] == "true") != (score >= 50):
                    raise BenchmarkError(f"{strategy}: スコアとCoreの判定が矛盾する（{number}行目）。")
                timestamps = line.rstrip("\r\n").rsplit(",", 2)
                if len(timestamps) != 3:
                    raise BenchmarkError(f"{strategy}: 処理時刻が不足している（{number}行目）。")
                try:
                    start = datetime.strptime(timestamps[1], "%Y-%m-%d %H:%M:%S.%f %z")
                    end = datetime.strptime(timestamps[2], "%Y-%m-%d %H:%M:%S.%f %z")
                except ValueError:
                    raise BenchmarkError(f"{strategy}: 処理時刻が不正である（{number}行目）。") from None
                if end < start:
                    raise BenchmarkError(f"{strategy}: 処理時刻が逆転している（{number}行目）。")
                first_end = min(first_end, end) if first_end else end
                last_end = max(last_end, end) if last_end else end
                predicted = score >= 50 if strategy in ENSEMBLES else score > 0
                group = "foreign" if FOREIGN_PATTERN.fullmatch(original[1]) else "japanese"
                for key in ("all", group):
                    counts[key].add(int(original[3]), predicted)
            if result.readline():
                raise BenchmarkError(f"{strategy}: 出力行が入力より多い。")
    except (OSError, UnicodeError) as exc:
        raise BenchmarkError(f"{strategy}: 出力を読み取れない。") from exc
    total = sum((counts["all"].tp, counts["all"].fp, counts["all"].tn, counts["all"].fn))
    if not total or first_end is None or last_end is None:
        raise BenchmarkError(f"{strategy}: 集計対象の出力がない。")
    elapsed_ms = (last_end - first_end).total_seconds() * 1000 / total
    return StrategyResult(counts, round(elapsed_ms, 3))


def run(jar: Path, strategies: list[str], timeout: int) -> Path:
    if not jar.is_file() or jar.is_symlink():
        raise BenchmarkError("指定したCoreのJARがないか、シンボリックリンクである。")
    if not BENCHMARK.is_dir() or BENCHMARK.is_symlink():
        raise BenchmarkError("benchmark ディレクトリがないか、シンボリックリンクである。")
    props, version = check_resources(RESOURCES, strategies)
    results: list[tuple[str, StrategyResult]] = []
    with tempfile.TemporaryDirectory(prefix="kanjikana-benchmark-") as temp:
        directory = Path(temp)
        source = directory / "input.csv"
        used, skipped = prepare_input(BENCHMARK / "input.txt", source)
        overlay = directory / "overlay"
        overlay.mkdir()
        # A fresh nonexistent pool avoids deserializing the resource's Java object cache.
        (overlay / "kanjikana.properties").write_bytes(
            props + f"\nDIC_POOL=/benchmark-absent-{uuid.uuid4().hex}.dat\n".encode("ascii")
        )
        log = directory / "errors.log"
        config = directory / "log4j2.xml"
        config.write_text(
            '<?xml version="1.0" encoding="UTF-8"?>'
            '<Configuration><Appenders><File name="Errors" fileName=' + quoteattr(str(log)) + '>'
            '<PatternLayout pattern="CORE_ERROR%n" alwaysWriteExceptions="false"/>'
            '</File></Appenders><Loggers><Root level="error">'
            '<AppenderRef ref="Errors"/></Root></Loggers></Configuration>', encoding="utf-8"
        )
        for strategy in strategies:
            print(f"{strategy}: 実行中", flush=True)
            output = directory / "output.csv"
            command = [
                "java", "-Xmx8192M", f"-Dlog4j.configurationFile={config}",
                "-classpath", os.pathsep.join(map(str, (overlay, RESOURCES, jar.resolve()))),
                "jp.go.digital.kanjikana.core.executor.match.KanjiKanaMatchMain",
                "--infile", str(source), "--outfile", str(output),
                "--has_header", "false", "--kanji_idx", "1", "--kana_idx", "2",
                "--strategy", strategy,
            ]
            if log.exists():
                log.unlink()
            try:
                completed = subprocess.run(command, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=timeout, check=False)
            except subprocess.TimeoutExpired as exc:
                raise BenchmarkError(f"{strategy}: 制限時間を超えた。") from exc
            if completed.returncode != 0 or (log.exists() and log.stat().st_size):
                raise BenchmarkError(f"{strategy}: Coreの実行中にエラーが発生した。")
            result = aggregate(source, output, strategy)
            results.append((strategy, result))
            output.unlink()
    run_id = uuid.uuid4().hex
    result_path = BENCHMARK / f"results-{run_id}.csv"
    fd = os.open(result_path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8", newline="") as file:
        writer = csv.writer(file)
        writer.writerow(["strategy", "group", "skipped_labels", "n", "tp", "fp", "tn", "fn", "accuracy", "precision", "recall", "f1", "model_version", "elapsed_ms_per_record"])
        for strategy, result in results:
            for group in ("all", "japanese", "foreign"):
                elapsed: float | str = result.elapsed_ms_per_record if group == "all" else ""
                writer.writerow([strategy, group, skipped, *result.counts[group].row(), version, elapsed])
    summary_path = BENCHMARK / f"summary-{run_id}.csv"
    fd = os.open(summary_path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8", newline="") as file:
        writer = csv.writer(file)
        columns = ["n", "accuracy", "precision", "recall", "f1"]
        writer.writerow(
            ["model_version", "strategy", "elapsed_ms_per_record", "skipped_labels"]
            + [f"{group}_{column}" for group in ("all", "japanese", "foreign") for column in columns]
        )
        for strategy, result in results:
            row: list[str | int | float] = [version, strategy, result.elapsed_ms_per_record, skipped]
            for group in ("all", "japanese", "foreign"):
                values = result.counts[group].row()
                row.extend([values[0], *values[5:]])
            writer.writerow(row)
    print(f"対象 {used} 件、対象外 {skipped} 件")
    print(f"比較表: {summary_path}")
    return result_path


def main() -> int:
    parser = argparse.ArgumentParser(description="Coreのストラテジー別精度を集計する。")
    parser.add_argument("--jar", required=True, type=Path, help="依存ライブラリ同梱のCore JAR")
    parser.add_argument("--strategy", choices=STRATEGIES, action="append", help="実行方式。複数回指定可能。既定はNotebookの8方式")
    parser.add_argument("--timeout", type=int, default=86400, help="方式ごとの制限時間（秒、既定86400）")
    args = parser.parse_args()
    strategies = args.strategy or list(STRATEGIES)
    if args.timeout <= 0 or len(strategies) != len(set(strategies)):
        parser.error("timeoutは正の整数、strategyは重複なしで指定すること。")
    try:
        result = run(args.jar, strategies, args.timeout)
    except (BenchmarkError, OSError) as exc:
        print(f"エラー: {exc}", file=sys.stderr)
        return 1
    print(f"集計結果: {result}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
