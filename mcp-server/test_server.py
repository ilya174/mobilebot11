import pytest

from server import validate_doc_path


@pytest.mark.parametrize(
    "path",
    [
        "README.md",
        "docs/ARCHITECTURE.md",
        "ai-workspace/CLAUDE_ONBOARDING.md",
    ],
)
def test_allowed_document_paths(path):
    assert validate_doc_path(path) == path


@pytest.mark.parametrize(
    "path",
    [
        "../README.md",
        "docs/../../secret.md",
        "/etc/passwd.md",
        r"docs\\..\\secret.md",
        "docs/private.txt",
        ".github/workflows/deploy.md",
        "mcp-server/README.md",
        "",
    ],
)
def test_rejects_unsafe_or_unapproved_paths(path):
    with pytest.raises(ValueError):
        validate_doc_path(path)
