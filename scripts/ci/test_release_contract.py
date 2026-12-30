"""Exercise our tag trust boundary with real Git objects, not upstream tooling."""

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

from release_contract import GRADLE, HISTORICAL_GRADLE, MANUAL_PREFIX, PREFIX, git, resolve


class ReleaseContractTest(unittest.TestCase):
    def setUp(self):
        self.cwd = Path.cwd()
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        os.chdir(self.temp.name)
        self.addCleanup(os.chdir, self.cwd)
        git("init", "-q", "-b", "main")
        git("config", "user.name", "Fixture")
        git("config", "user.email", "fixture@example.invalid")
        legacy_tag = PREFIX + "0.2.1"
        legacy_gradle = Path(HISTORICAL_GRADLE[legacy_tag])
        legacy_gradle.parent.mkdir(parents=True, exist_ok=True)
        legacy_gradle.write_text('android {\n    versionName = "0.2.1"\n    versionCode = 3\n}\n')
        git("add", ".")
        git("commit", "-qm", "historical package path")
        git("tag", legacy_tag)
        legacy_gradle.unlink()
        self.commit_version("0.3.0", 4)
        git("tag", PREFIX + "0.3.0")
        self.sha = self.commit_version("0.4.0", 5)
        git("update-ref", "refs/remotes/origin/main", self.sha)

    def commit_version(self, version, code, notes=True):
        gradle = Path(GRADLE)
        gradle.parent.mkdir(parents=True, exist_ok=True)
        gradle.write_text(f'android {{\n    versionName = "{version}"\n    versionCode = {code}\n}}\n')
        if notes:
            path = Path(f"docs/releases/{PREFIX}{version}.md")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(f"# Version {version}\n")
        git("add", ".")
        git("commit", "-qm", f"version {version}")
        return git("rev-parse", "HEAD")

    def test_trusted_annotated_tag_and_notes(self):
        git("tag", "-a", PREFIX + "0.4.0", "-m", "Release")
        self.assertEqual(
            resolve(self.sha, PREFIX + "0.4.0"),
            (PREFIX + "0.4.0", "0.4.0", 5, "# Version 0.4.0"),
        )

    def test_annotated_tag_object_event_is_peeled_to_commit(self):
        tag = PREFIX + "0.4.0"
        git("tag", "-a", tag, "-m", "Release")
        tag_object = git("rev-parse", f"refs/tags/{tag}")
        self.assertNotEqual(tag_object, self.sha)
        self.assertEqual(resolve(tag_object, f"refs/tags/{tag}")[0], tag)

    def test_untrusted_branch_is_not_signed(self):
        git("switch", "-qc", "untrusted")
        sha = self.commit_version("0.5.0", 6)
        git("tag", PREFIX + "0.5.0")
        with self.assertRaisesRegex(ValueError, "trusted main"):
            resolve(sha)

    def test_regressive_version_code_is_rejected(self):
        sha = self.commit_version("0.5.0", 4)
        git("update-ref", "refs/remotes/origin/main", sha)
        git("tag", PREFIX + "0.5.0")
        with self.assertRaisesRegex(ValueError, "versionCode"):
            resolve(sha)

    def test_event_tag_must_match_actual_tag(self):
        git("tag", PREFIX + "0.4.0")
        with self.assertRaisesRegex(ValueError, "event ref"):
            resolve(self.sha, PREFIX + "0.9.9")

    def test_version_tag_must_match_gradle(self):
        git("tag", PREFIX + "0.9.9")
        with self.assertRaisesRegex(ValueError, "versionName"):
            resolve(self.sha)

    def test_prior_tag_must_match_its_immutable_version_metadata(self):
        git("tag", PREFIX + "0.3.1", PREFIX + "0.3.0")
        git("tag", PREFIX + "0.4.0")
        with self.assertRaisesRegex(ValueError, "prior release tag"):
            resolve(self.sha)

    def test_ambiguous_tags_are_rejected(self):
        git("tag", PREFIX + "0.4.0")
        git("tag", PREFIX + "0.5.0")
        with self.assertRaisesRegex(ValueError, "exactly one"):
            resolve(self.sha)

    def test_missing_tag_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "exactly one"):
            resolve(self.sha)

    def test_manual_tag_requires_explicit_mode_and_matching_notes(self):
        tag = MANUAL_PREFIX + "0.4.0"
        path = Path(f"docs/releases/{tag}.md")
        path.write_text("# Manual release 0.4.0\n")
        git("add", str(path))
        git("commit", "-qm", "manual notes")
        sha = git("rev-parse", "HEAD")
        git("update-ref", "refs/remotes/origin/main", sha)
        git("tag", tag)
        self.assertEqual(resolve(sha, tag, mode="manual")[0], tag)
        with self.assertRaisesRegex(ValueError, "reserved"):
            resolve(sha, tag)

    def test_automatic_tag_is_rejected_by_manual_mode(self):
        git("tag", PREFIX + "0.4.0")
        with self.assertRaisesRegex(ValueError, "reserved"):
            resolve(self.sha, mode="manual")

    def test_manual_and_auto_tags_share_version_sequence(self):
        git("tag", MANUAL_PREFIX + "0.4.0")
        sha = self.commit_version("0.5.0", 5)
        git("update-ref", "refs/remotes/origin/main", sha)
        git("tag", PREFIX + "0.5.0")
        with self.assertRaisesRegex(ValueError, "versionCode"):
            resolve(sha)

    def test_same_release_version_cannot_be_reused_across_modes(self):
        git("tag", PREFIX + "0.4.0")
        path = Path(f"docs/releases/{MANUAL_PREFIX}0.4.0.md")
        path.write_text("# Duplicate manual release\n")
        git("add", str(path))
        git("commit", "-qm", "duplicate manual notes")
        sha = git("rev-parse", "HEAD")
        git("update-ref", "refs/remotes/origin/main", sha)
        git("tag", MANUAL_PREFIX + "0.4.0")
        with self.assertRaisesRegex(ValueError, "not newer"):
            resolve(sha, mode="manual")

    def test_missing_notes_are_rejected(self):
        sha = self.commit_version("0.5.0", 6, notes=False)
        git("update-ref", "refs/remotes/origin/main", sha)
        git("tag", PREFIX + "0.5.0")
        with self.assertRaises(subprocess.CalledProcessError):
            resolve(sha)


if __name__ == "__main__":
    unittest.main()
