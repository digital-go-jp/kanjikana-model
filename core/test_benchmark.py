import csv
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import benchmark


def output_line(line: str, ok: str, score: int, start: str, end: str) -> str:
    return f"{line},{ok},{score},note,{start},{end}\n"


START = "2026-01-01 00:00:00.000 +0000"
END = "2026-01-01 00:00:01.000 +0000"


class BenchmarkTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.source = self.root / "source.csv"
        self.prepared = self.root / "prepared.csv"
        self.output = self.root / "output.csv"

    def test_filter_first_record_and_compute_confusion_matrix(self) -> None:
        self.source.write_text(
            "1,ABC　DEF,エービーシー,1\n"
            "2,仮名　例,カナ　レイ,2\n"
            "3,仮名　例,カナ　レイ,1\n"
            "4,ABC　DEF,エービーシー,2\n"
            "5,ignored,ignored,3\n",
            encoding="utf-8",
        )
        self.assertEqual(benchmark.prepare_input(self.source, self.prepared), (4, 1))
        lines = self.prepared.read_text(encoding="utf-8").splitlines()
        self.output.write_text(
            "".join(output_line(line, ok, score, START, end) for line, ok, score, end in zip(
                lines, ("true", "true", "false", "false"), (90, 90, 0, 0),
                (START, END, END, "2026-01-01 00:00:02.000 +0000")
            )), encoding="utf-8"
        )
        result = benchmark.aggregate(self.prepared, self.output, "ENSEMBLE")
        counts = result.counts
        self.assertEqual(counts["all"].row(), [4, 1, 1, 1, 1, 0.5, 0.5, 0.5, 0.5])
        self.assertEqual(counts["foreign"].row()[:5], [2, 1, 0, 1, 0])
        self.assertEqual(counts["japanese"].row()[:5], [2, 0, 1, 0, 1])
        self.assertEqual(result.elapsed_ms_per_record, 500.0)

    def test_notebook_thresholds_and_zero_denominator(self) -> None:
        self.prepared.write_text("1,ABC,エービーシー,1\n", encoding="utf-8")
        self.output.write_text(output_line("1,ABC,エービーシー,1", "false", 30, START, END), encoding="utf-8")
        self.assertEqual(benchmark.aggregate(self.prepared, self.output, "ONLY_DICT").counts["all"].tp, 1)
        result = benchmark.aggregate(self.prepared, self.output, "ENSEMBLE")
        counts = result.counts
        self.assertEqual(counts["all"].fn, 1)
        self.assertEqual(counts["japanese"].row(), [0, 0, 0, 0, 0, 0, 0, 0, 0])
        self.assertEqual(result.elapsed_ms_per_record, 0.0)
        self.assertTrue(benchmark.FOREIGN_PATTERN.fullmatch("ＡＢＣ　ＤＥＦ＿１"))
        self.assertFalse(benchmark.FOREIGN_PATTERN.fullmatch("ABC DEF"))

    def test_missing_extra_or_corrupt_output_fails(self) -> None:
        self.prepared.write_text("1,ABC,エービーシー,1\n", encoding="utf-8")
        for content in ("", "1,ABC,エービーシー,1,true,30,note\n",
                        "2,ABC,エービーシー,1,true,90,note\n",
                        output_line("1,ABC,エービーシー,1", "true", 90, START, END) + "extra\n",
                        output_line("1,ABC,エービーシー,1", "true", 90, END, START),
                        output_line("1,ABC,エービーシー,1", "true", 90, START, "invalid")):
            with self.subTest(content=content):
                self.output.write_text(content, encoding="utf-8")
                with self.assertRaises(benchmark.BenchmarkError):
                    benchmark.aggregate(self.prepared, self.output, "BASIC")

    def test_invalid_input_and_ignored_labels(self) -> None:
        for content in ("1,name,kana,not-a-number\n", "1,\"name,other\",kana,1\n",
                        "1,name,kana,3\n", "id,name,kana,1\n"):
            with self.subTest(content=content):
                self.source.write_text(content, encoding="utf-8")
                with self.assertRaises(benchmark.BenchmarkError):
                    benchmark.prepare_input(self.source, self.prepared)
        self.source.write_text("1,,,9\n2,ABC,kana,1\n", encoding="utf-8")
        self.assertEqual(benchmark.prepare_input(self.source, self.prepared), (1, 1))

    def test_resource_preflight_rejects_missing_and_escape(self) -> None:
        properties = self.root / "kanjikana.properties"
        properties.write_text("DIC_ITAIJI=/dict.json\nDIC_STATISTICS=/stats.json\nVERSION=2.0o\n", encoding="ascii")
        (self.root / "dict.json").write_text("{}", encoding="ascii")
        with self.assertRaisesRegex(benchmark.BenchmarkError, "DIC_STATISTICS"):
            self.assertEqual(benchmark.check_resources(self.root, ["ONLY_STAT"])[1], "2.0o")
        (self.root / "stats.json").write_text("{}", encoding="ascii")
        benchmark.check_resources(self.root, ["ONLY_STAT"])
        properties.write_text("DIC_ITAIJI=/../dict.json\nDIC_STATISTICS=/stats.json\n", encoding="ascii")
        with self.assertRaisesRegex(benchmark.BenchmarkError, "DIC_ITAIJI"):
            benchmark.check_resources(self.root, ["ONLY_STAT"])
        properties.write_text("DIC_ITAIJI=/dict.json\nDIC_ITAIJI:/other.json\nDIC_STATISTICS=/stats.json\n", encoding="ascii")
        with self.assertRaises(benchmark.BenchmarkError):
            benchmark.check_resources(self.root, ["ONLY_STAT"])
        properties.write_text("DIC_ITAIJI=/dict.json\nDIC_STATISTICS=/stats.json\nVERSION==invalid\n", encoding="ascii")
        with self.assertRaisesRegex(benchmark.BenchmarkError, "VERSION"):
            benchmark.check_resources(self.root, ["ONLY_STAT"])

    def test_result_file_is_new_and_private(self) -> None:
        jar = self.root / "core.jar"
        jar.touch()
        (self.root / "input.txt").write_text("1,ABC,エービーシー,1\n", encoding="utf-8")

        def fake_process(command: list[str], **kwargs: object) -> object:
            src = Path(command[command.index("--infile") + 1])
            dst = Path(command[command.index("--outfile") + 1])
            dst.write_text(output_line(src.read_text(encoding="utf-8").strip(), "true", 90, START, END), encoding="utf-8")
            return type("Completed", (), {"returncode": 0})()

        with patch.object(benchmark, "BENCHMARK", self.root), \
             patch.object(benchmark, "check_resources", return_value=(b"", "2.0o")), \
             patch.object(benchmark.subprocess, "run", side_effect=fake_process):
            output = benchmark.run(jar, ["BASIC"], 30)
        self.assertEqual(output.stat().st_mode & 0o777, 0o600)
        with output.open(encoding="utf-8", newline="") as file:
            rows = list(csv.DictReader(file))
        self.assertEqual(len(rows), 3)
        self.assertEqual(rows[0]["tp"], "1")
        self.assertEqual(rows[0]["model_version"], "2.0o")
        self.assertEqual(rows[0]["elapsed_ms_per_record"], "0.0")
        self.assertEqual(rows[1]["elapsed_ms_per_record"], "")
        self.assertNotIn("ABC", output.read_text(encoding="utf-8"))
        summary = self.root / output.name.replace("results-", "summary-", 1)
        self.assertEqual(summary.stat().st_mode & 0o777, 0o600)
        with summary.open(encoding="utf-8", newline="") as file:
            summaries = list(csv.DictReader(file))
        self.assertEqual(len(summaries), 1)
        self.assertEqual(summaries[0]["strategy"], "BASIC")
        self.assertEqual(summaries[0]["all_accuracy"], "1.0")
        self.assertEqual(summaries[0]["foreign_n"], "1")
        self.assertEqual(summaries[0]["japanese_n"], "0")
        self.assertNotIn("ABC", summary.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
