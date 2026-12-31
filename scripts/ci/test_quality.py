"""Exercise only the affected scope and command boundaries we own."""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from quality import APP, COMPOSE, CORE, PLAY, PROJECTS, SATTERI_CODE, project_tasks, scope


class AffectedQualityTest(unittest.TestCase):
    def test_markdown_alone_does_not_trigger_gradle_or_rust(self):
        self.assertEqual(scope(["docs/guide.md"]), (set(), set(), False, True, False))

    def test_core_production_change_includes_dependent_android_and_host_checks(self):
        projects, android, rust, _, tooling = scope(["modules/satteri/src/commonMain/kotlin/Node.kt"])
        self.assertEqual(projects, {CORE, COMPOSE, SATTERI_CODE, PLAY, APP})
        self.assertFalse(rust)
        lint = project_tasks(projects, android, tooling, True, False)
        self.assertIn(f"{CORE}:detektMainJvm", lint)
        self.assertIn(f"{COMPOSE}:detektMainAndroid", lint)
        self.assertIn(f"{PLAY}:detektMainDesktop", lint)
        self.assertFalse(any(task.endswith(("jvmTest", "desktopTest", "testDebugUnitTest", "testAndroidHostTest", ":test")) for task in lint))
        tests = project_tasks(projects, android, tooling, False, True)
        self.assertIn(f"{APP}:testDebugUnitTest", tests)
        self.assertIn(f"{CORE}:testAndroidHostTest", tests)
        self.assertFalse(any(":detekt" in task for task in tests))

    def test_rust_changes_include_bridge_and_dependent_host_checks(self):
        projects, android, rust, _, _ = scope(["modules/satteri/rust/src/lib.rs"])
        self.assertTrue(rust)
        self.assertEqual(projects, {CORE, COMPOSE, SATTERI_CODE, PLAY, APP})
        self.assertEqual(android, projects)

    def test_shared_gradle_config_conservatively_checks_all(self):
        projects, android, rust, markdown, tooling = scope(["build.gradle.kts"])
        self.assertEqual(projects, set(PROJECTS))
        self.assertTrue(rust and markdown and tooling)
        self.assertIn(":rust-kmp:test", project_tasks(projects, android, tooling, False, True))

    def test_test_only_change_does_not_cascade_to_downstream(self):
        projects, _, _, _, _ = scope(["modules/satteri/src/jvmTest/kotlin/NodeTest.kt"])
        self.assertEqual(projects, {CORE})


if __name__ == "__main__":
    unittest.main()
