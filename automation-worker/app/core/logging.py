import json
import logging
import re
from datetime import datetime, timezone

_PATTERNS = [
    (re.compile(r"https://[^:@\s]+:[^@\s]+@"), "https://***:***@"),
    (re.compile(r"ghp_[A-Za-z0-9]{20,}"), "[REDACTED]"),
    (re.compile(r"github_pat_[A-Za-z0-9_]{20,}"), "[REDACTED]"),
    (re.compile(r"gho_[A-Za-z0-9]{20,}"), "[REDACTED]"),
    (re.compile(r"AKIA[0-9A-Z]{16}"), "[REDACTED]"),
    (re.compile(r"(?i)bearer\s+[A-Za-z0-9._-]+"), "[REDACTED]"),
    (re.compile(r"(?i)(token|password|secret|authorization)\s*[:=]\s*[^\s,;\"']+"), "[REDACTED]"),
]


def scrub_secrets(text: str | None) -> str:
    if not text:
        return ""
    result = text
    for pattern, repl in _PATTERNS:
        result = pattern.sub(repl, result)
    return result


class JsonFormatter(logging.Formatter):
    def format(self, record: logging.LogRecord) -> str:
        payload = {
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "level": record.levelname,
            "logger": record.name,
            "message": scrub_secrets(record.getMessage()),
        }
        if record.exc_info:
            payload["exception"] = scrub_secrets(self.formatException(record.exc_info))
        return json.dumps(payload)


def configure_logging(level: int = logging.INFO) -> logging.Logger:
    logger = logging.getLogger("cloudops.worker")
    logger.setLevel(level)
    if not logger.handlers:
        handler = logging.StreamHandler()
        handler.setFormatter(JsonFormatter())
        logger.addHandler(handler)
    logger.propagate = False
    return logger
