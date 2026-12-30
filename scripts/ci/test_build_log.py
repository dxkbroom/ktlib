import unittest

from check_build_log import diagnostics


class BuildLogTest(unittest.TestCase):
    def test_tool_diagnostics_are_not_silenced(self):
        warnings = [
            "WARNING: platform-tools package is not installed.",
            "w: Kotlin source warning",
            "warning[unused_imports]: unused import",
            "npm WARN deprecated dependency",
            "Critical dependency: the request of a dependency is an expression",
            "Unable to strip the following libraries, packaging them as they are",
            "There were 3 compiler errors found during analysis.",
            "webpack 5.111.1 compiled with 1 warning in 1320 ms",
        ]
        self.assertEqual(diagnostics("\n".join(warnings)), warnings)

    def test_color_does_not_hide_compiler_diagnostic(self):
        self.assertEqual(diagnostics("\x1b[33mw: warning\x1b[0m"), ["w: warning"])

    def test_mise_prefix_does_not_hide_warning(self):
        self.assertEqual(diagnostics("\x1b[32m[quality:full]\x1b[0m w: warning"), ["[quality:full] w: warning"])

    def test_successful_tasks_and_names_are_not_diagnostics(self):
        log = "\n".join(
            [
                "> Task :checkKotlinGradlePluginConfigurationErrors SKIPPED",
                "Compiling thiserror v1.0.69",
                "webpack 5.111.1 compiled successfully in 1320 ms",
                "BUILD SUCCESSFUL",
            ]
        )
        self.assertEqual(diagnostics(log), [])


if __name__ == "__main__":
    unittest.main()
