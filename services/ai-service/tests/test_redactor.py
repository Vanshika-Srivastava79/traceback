from app.redactor import redact_text


def test_redacts_all_sensitive_formats_without_mutating_input() -> None:
    raw = (
        "user=alice@example.com Bearer tok_123 Basic dXNlcjpwYXNz "
        "https://bob:s3cr3t@db.internal/app "
        "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.sig123456 "
        "AIzaSyD1234567890abcdefghij sk-proj1234567890abcdefghij "
        "ghp_1234567890abcdefghij123456 AKIA1234567890ABCDEF "
        'password="my secret pass" api_key=abc123 '
        "card=4111-2222-3333-4444"
    )
    original_copy = str(raw)

    redacted = redact_text(raw)

    assert raw == original_copy
    for secret in [
        "alice@example.com",
        "tok_123",
        "dXNlcjpwYXNz",
        "s3cr3t",
        "eyJhbGciOiJIUzI1NiJ9",
        "AIzaSyD1234567890abcdefghij",
        "sk-proj1234567890abcdefghij",
        "ghp_1234567890abcdefghij123456",
        "AKIA1234567890ABCDEF",
        "my secret pass",
        "abc123",
        "4111-2222-3333-4444",
    ]:
        assert secret not in redacted
