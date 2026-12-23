import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build_android_project import build, generate_files, validate_request

VALID = {
    "project_name": "MobileBot11 Starter",
    "package_name": "ru.ilya174.generated.starter",
    "app_label": "Моё приложение",
    "description": "Android starter project",
    "template_id": "starter",
}


class BuildAndroidProjectTests(unittest.TestCase):
    def test_generates_fixed_eight_file_project(self):
        files = generate_files(validate_request(VALID))
        self.assertEqual(8, len(files))
        self.assertIn("app/src/main/java/ru/ilya174/generated/starter/MainActivity.kt", files)
        self.assertIn('id("com.android.application") version "8.7.3"', files["build.gradle.kts"])

    def test_counter_template_has_increment_and_reset(self):
        spec = validate_request(dict(VALID, template_id="counter"))
        source = generate_files(spec)["app/src/main/java/ru/ilya174/generated/starter/MainActivity.kt"]
        self.assertIn('text = "Добавить"', source)
        self.assertIn('text = "Сбросить"', source)
        self.assertIn("onSaveInstanceState", source)

    def test_notes_template_persists_note(self):
        spec = validate_request(dict(VALID, template_id="notes"))
        source = generate_files(spec)["app/src/main/java/ru/ilya174/generated/starter/MainActivity.kt"]
        self.assertIn('getSharedPreferences("notes"', source)
        self.assertIn('putString("note"', source)

    def test_todo_template_adds_items(self):
        spec = validate_request(dict(VALID, template_id="todo"))
        source = generate_files(spec)["app/src/main/java/ru/ilya174/generated/starter/MainActivity.kt"]
        self.assertIn('text = "Добавить задачу"', source)
        self.assertIn("items.addView", source)
        self.assertIn('putStringSet("items"', source)


    def test_calculator_template_has_four_operations_and_zero_guard(self):
        spec = validate_request(dict(VALID, template_id="calculator"))
        source = generate_files(spec)["app/src/main/java/ru/ilya174/generated/starter/MainActivity.kt"]
        self.assertIn('listOf("+", "−", "×", "÷")', source)
        self.assertIn("b == 0.0", source)
        self.assertIn("toDoubleOrNull()", source)

    def test_metadata_is_escaped_not_executed(self):
        spec = validate_request(dict(VALID, app_label='Hi <script> "x"', description="Text </resources>"))
        xml = generate_files(spec)["app/src/main/res/values/strings.xml"]
        self.assertIn("&lt;script&gt;", xml)
        self.assertIn("&lt;/resources&gt;", xml)
        self.assertNotIn("<script>", xml)

    def test_rejects_extra_fields_and_wrong_types(self):
        with self.assertRaises(ValueError):
            validate_request(dict(VALID, gradle_script="bad"))
        with self.assertRaises(ValueError):
            validate_request(dict(VALID, description=123))

    def test_rejects_unsupported_template_and_unsafe_package(self):
        with self.assertRaises(ValueError):
            validate_request(dict(VALID, template_id="custom-shell"))
        for package in ("ru.example..bad", "ru.android.bad", "ru.example;evil"):
            with self.subTest(package=package), self.assertRaises(ValueError):
                validate_request(dict(VALID, package_name=package))

    def test_rejects_control_characters(self):
        with self.assertRaises(ValueError):
            validate_request(dict(VALID, description="hello\nworld"))

    def test_writes_only_expected_project_files(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp)
            request = base / "request.json"
            output = base / "project"
            request.write_text(json.dumps(VALID), encoding="utf-8")
            build(request, output)
            self.assertEqual(8, len([p for p in output.rglob("*") if p.is_file()]))
            self.assertTrue((output / "settings.gradle.kts").is_file())


if __name__ == "__main__":
    unittest.main()
