import json
import tempfile
import unittest
from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build_android_project import build, generate_files, validate_request

VALID = {"project_name":"MobileBot11 Starter","package_name":"ru.ilya174.generated.starter","app_label":"Моё приложение","description":"Android starter project"}

class BuildAndroidProjectTests(unittest.TestCase):
    def test_generates_fixed_eight_file_project(self):
        files = generate_files(validate_request(VALID))
        self.assertEqual(8, len(files))
        self.assertIn("app/src/main/java/ru/ilya174/generated/starter/MainActivity.kt", files)
        self.assertIn('id("com.android.application") version "8.7.3"', files["build.gradle.kts"])

    def test_metadata_is_escaped_not_executed(self):
        files = generate_files(validate_request(dict(VALID, app_label='Hi <script> "x"', description="Text </resources>")))
        xml = files["app/src/main/res/values/strings.xml"]
        self.assertIn("&lt;script&gt;", xml)
        self.assertIn("&lt;/resources&gt;", xml)
        self.assertNotIn("<script>", xml)

    def test_rejects_extra_fields_and_wrong_types(self):
        with self.assertRaises(ValueError): validate_request(dict(VALID, gradle_script="bad"))
        with self.assertRaises(ValueError): validate_request(dict(VALID, description=123))

    def test_rejects_unsafe_package_and_controls(self):
        for package in ("ru.example..bad", "ru.android.bad", "ru.example;evil"):
            with self.subTest(package=package), self.assertRaises(ValueError):
                validate_request(dict(VALID, package_name=package))
        with self.assertRaises(ValueError): validate_request(dict(VALID, description="hello\nworld"))

    def test_writes_only_expected_project_files(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp); request = base / "request.json"; output = base / "project"
            request.write_text(json.dumps(VALID), encoding="utf-8")
            build(request, output)
            self.assertEqual(8, len([p for p in output.rglob("*") if p.is_file()]))
            self.assertTrue((output / "settings.gradle.kts").is_file())

if __name__ == "__main__": unittest.main()
