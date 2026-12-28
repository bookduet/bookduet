import tempfile
import unittest
from pathlib import Path

from check_structure import app_problems, server_problems


class StructureTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name).resolve()

    def write(self, path: str, text: str):
        file = self.root / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text)

    def module(self, path: str, *uses: str, how: str = "implementation"):
        self.write(f"android/bookduet/{path}/build.gradle.kts", "\n".join(f'{how}(project(":bookduet:{u}"))' for u in uses))

    def test_allowed_uses_pass(self):
        self.module("app", "source:calibre", "screen:home", "ui")
        self.module("screen/home", "ui", "library")
        self.module("source/calibre", "sources")
        self.module("ui", "testing", how="testImplementation")
        self.assertEqual(app_problems(self.root), [])

    def test_screens_and_sources_stay_apart(self):
        self.module("screen/home", "source:calibre", "screen:book")
        self.module("source/opds", "source:calibre", how="api")
        self.module("ui", "testing")
        self.assertEqual(len(app_problems(self.root)), 4)

    def test_other_ways_to_use_a_module_are_seen(self):
        for written in (
            'implementation(project(":source:komga"))',
            'implementation(project(path = ":bookduet:source:opds"))',
            'implementation(\n    project(":bookduet:source:opds"),\n)',
            'val opds = project(":bookduet:source:opds")',
        ):
            self.write("android/bookduet/screen/home/build.gradle.kts", written)
            self.assertEqual(len(app_problems(self.root)), 1, written)

    def test_names_of_tests_for_a_phone_are_what_a_phone_can_run(self):
        self.write("android/bookduet/app/src/endToEnd/kotlin/A.kt", "@Test fun `it's here`() = 1\n@Test fun `it is here`() = 1\n@Test fun `gone`() = 1")
        self.write("android/bookduet/app/src/test/kotlin/B.kt", "@Test fun `it's here`() = 1")
        self.assertEqual(len(app_problems(self.root)), 1)

    def test_a_number_for_null_in_a_comparison_is_seen(self):
        file = "android/bookduet/ui/src/main/kotlin/A.kt"
        for wrong in (
            "compareBy<Copy> { it.saved == null }.thenByDescending { it.bytes ?: 0 }",
            "compareBy({ it.name }, { it.at ?: 1_000 })",
            "compareBy(Naturally) { it.at ?: -1 }",
            "compareBy<Copy> {\n    it.at\n        ?: 0\n}",
            "compareValuesBy(a, b, { it.at ?: 0 })",
        ):
            self.write(file, wrong)
            self.assertEqual(app_problems(self.root), ["ui/src/main/kotlin/A.kt: sort by the value itself, without a number for null"], wrong)
        for right in ("compareBy<Copy> { it.at }.thenBy { it.score ?: 0.0 }\nval all = sumOf { it.size ?: 0 }", "sortedBy { it.at ?: 0 }"):
            self.write(file, right)
            self.assertEqual(app_problems(self.root), [], right)

    def test_test_support_and_comments_pass(self):
        self.module("ui", "testing", how="androidTestImplementation")
        self.write("android/bookduet/store/build.gradle.kts", '// implementation(project(":bookduet:ui"))')
        self.assertEqual(app_problems(self.root), [])

    def test_the_app_joins_what_is_there_and_makes_the_one_client(self):
        self.write("android/bookduet/app/build.gradle.kts", 'listOf("ui").forEach { implementation(project(":bookduet:$it")) }')
        self.write("android/bookduet/app/src/main/kotlin/DuetApplication.kt", "val http = OkHttpClient()")
        self.write("android/bookduet/screen/home/src/main/kotlin/Home.kt", "val http = OkHttpClient()")
        self.assertEqual(app_problems(self.root), ["screen/home/src/main/kotlin/Home.kt: use the shared HTTP client"])

    def test_a_source_is_not_named_by_its_key(self):
        self.write("android/bookduet/source/calibre/src/main/kotlin/A.kt", 'val key = "calibre"')
        self.write("android/bookduet/library/src/main/kotlin/A.kt", 'if (source.key == "calibre") sort()')
        self.assertEqual(app_problems(self.root), ["library/src/main/kotlin/A.kt: names source calibre"])

    def test_a_name_has_one_text_in_the_whole_app(self):
        for area, text in (("home", "Read"), ("library", "Read"), ("book", "Open")):
            self.write(f"android/bookduet/screen/{area}/src/main/res/values/strings.xml",
                       f'<resources><string name="read">{text}</string></resources>')
        self.assertEqual(len(app_problems(self.root)), 2)

    def test_every_way_to_write_text_or_open_a_connection_is_seen(self):
        path = "android/bookduet/ui/src/main/kotlin/A.kt"
        for code in ('SoftText("Hello")', 'TopBar("More")', 'GoRow("About")', 'EmptyScreen(icon, "No books", why)',
                     "DefaultHttpDataSource.Factory()", "OkHttpNetworkFetcherFactory()"):
            self.write(path, code)
            self.assertEqual(len(app_problems(self.root)), 1, code)
        self.write(path, 'open("*/*")\nText("Hello")\n/** Why. */')
        self.assertEqual(len(app_problems(self.root)), 1)
        self.write(path, 'animateFloatAsState(1f, label = "alpha") // Text("Hello")')
        self.assertEqual(app_problems(self.root), [])

    def test_a_source_is_named_only_in_its_folder_and_in_the_app(self):
        code = "import org.bookduet.source.calibre.Calibre"
        for path in ("app", "source/calibre", "library"):
            self.write(f"android/bookduet/{path}/src/main/kotlin/A.kt", code)
        self.assertEqual(app_problems(self.root), ["library/src/main/kotlin/A.kt: names source calibre"])

    def test_one_site_of_two_kinds_may_say_its_name_in_both(self):
        for kind in ("rating", "history"):
            self.write(f"android/bookduet/{kind}/fantlab/src/main/kotlin/A.kt", 'val id = "fantlab"')
        self.assertEqual(app_problems(self.root), [])
        self.write("android/bookduet/rating/other/src/main/kotlin/A.kt", 'val id = "fantlab"')
        self.assertEqual(len(app_problems(self.root)), 2)

    def test_text_and_http_clients_are_shared(self):
        self.write("android/bookduet/ui/src/main/kotlin/A.kt", 'Text("Hello")\nval c = OkHttpClient()')
        self.write("android/bookduet/ui/src/test/kotlin/B.kt", 'Text("Hello")')
        self.assertEqual(len(app_problems(self.root)), 2)

    def test_upstream_does_not_use_ours(self):
        self.write("android/core/ui/build.gradle.kts", 'implementation(project(":bookduet:ui"))')
        self.write("server/src/modules/book/book.service.ts", "import { x } from '../../bookduet/score/score';")
        self.write("server/src/app.module.ts", "import { BookduetModule } from './bookduet/bookduet.module';")
        self.assertEqual(len(app_problems(self.root)), 1)
        self.assertEqual(len(server_problems(self.root)), 1)

    def test_info_sources_know_neither_the_score_nor_each_other(self):
        info = "server/src/bookduet/info/"
        self.write(info + "sources/fantlab/fantlab.ts", "import { a } from '../../../score/score';\nimport { b } from '../livelib/livelib';")
        self.write(info + "sources/livelib/livelib.ts", "import { c } from './parse';\nimport { d } from '../../info-source';")
        self.write(info + "info.service.ts", "import { f } from './sources/fantlab/fantlab';")
        self.write(info + "info.module.ts", "import { all } from './sources/index';")
        self.write(info + "sources/index.ts", "import { g } from './fantlab';\nimport { h } from './livelib/livelib';")
        self.assertEqual(len(server_problems(self.root)), 3)

    def test_folder_and_late_imports_are_seen(self):
        info = "server/src/bookduet/info/"
        self.write(info + "info.service.ts", "import { f } from './sources/fantlab';")
        self.write(info + "sources/opds/opds.ts", "import { b } from '../livelib';")
        self.write("server/src/modules/a.ts", "const x = await import('../bookduet/score/score');")
        self.write("server/src/modules/app.module.ts", "import { B } from '../bookduet/bookduet.module';")
        self.assertEqual(len(server_problems(self.root)), 4)


if __name__ == "__main__":
    unittest.main()
