import re

from app.schemas import EvidencePacket, LogPatternEvidence

_BEARER_RE = re.compile(r"(?i)Bearer\s+[A-Za-z0-9\-._~+/]+=*")
_BASIC_RE = re.compile(r"(?i)Basic\s+[A-Za-z0-9+/]+=*")
_URL_CREDS_RE = re.compile(r"(https?://)([^/\s:@]+):([^/\s@]+)@")
_JWT_RE = re.compile(r"\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\b")
_PROVIDER_KEY_RE = re.compile(
    r"\b(AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{20,}|ghp_[0-9A-Za-z]{20,}|AKIA[0-9A-Z]{16})\b"
)
_QUOTED_SECRET_KV_RE = re.compile(
    r"(?i)\b(password|passwd|pwd|secret|api[_-]?key|token|auth(?:orization)?)\s*([:=])\s*(?:\"[^\"]*\"|'[^']*')"
)
_SECRET_KV_RE = re.compile(
    r"(?i)\b(password|passwd|pwd|secret|api[_-]?key|token|auth(?:orization)?)\s*([:=])\s*[^\s,;]+"
)
_EMAIL_RE = re.compile(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b")
_CARD_RE = re.compile(r"\b(?:\d[ -]*?){13,19}\b")


def redact_text(text: str) -> str:
    """Redacts sensitive credentials, tokens, emails, and card numbers without mutating input."""
    clean = _BEARER_RE.sub("Bearer [REDACTED]", text)
    clean = _BASIC_RE.sub("Basic [REDACTED]", clean)
    clean = _URL_CREDS_RE.sub(r"\1[REDACTED_USER]:[REDACTED_PASS]@", clean)
    clean = _JWT_RE.sub("[REDACTED_JWT]", clean)
    clean = _PROVIDER_KEY_RE.sub("[REDACTED_KEY]", clean)
    clean = _QUOTED_SECRET_KV_RE.sub(r"\1\2[REDACTED]", clean)
    clean = _SECRET_KV_RE.sub(r"\1\2[REDACTED]", clean)
    clean = _EMAIL_RE.sub("[REDACTED_EMAIL]", clean)
    clean = _CARD_RE.sub("[REDACTED_CARD]", clean)
    return clean


def redact_evidence(packet: EvidencePacket) -> EvidencePacket:
    """Returns a copy of the evidence packet with all log sample messages redacted."""
    redacted_patterns = [
        LogPatternEvidence(
            ref=pattern.ref,
            templateHash=pattern.templateHash,
            count=pattern.count,
            level=pattern.level,
            sampleMessages=[redact_text(msg) for msg in pattern.sampleMessages],
        )
        for pattern in packet.logPatterns
    ]
    return packet.model_copy(update={"logPatterns": redacted_patterns})
