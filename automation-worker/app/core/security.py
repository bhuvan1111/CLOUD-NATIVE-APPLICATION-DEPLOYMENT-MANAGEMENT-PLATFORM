import hashlib
import hmac
import time


MAX_CLOCK_SKEW_SECONDS = 60


def sign_internal_payload(secret: str, timestamp_sec: int, raw_body: str) -> str:
    canonical = f"{timestamp_sec}.{raw_body}".encode("utf-8")
    digest = hmac.new(secret.encode("utf-8"), canonical, hashlib.sha256).hexdigest()
    return f"v1={digest}"


def verify_internal_signature(
    secret: str,
    timestamp_header: str | None,
    signature_header: str | None,
    raw_body: str,
    now_epoch: int | None = None,
) -> bool:
    if not secret or not timestamp_header or not signature_header:
        return False
    try:
        ts = int(timestamp_header.strip())
    except ValueError:
        return False

    current = int(time.time()) if now_epoch is None else now_epoch
    if abs(current - ts) > MAX_CLOCK_SKEW_SECONDS:
        return False

    expected = sign_internal_payload(secret, ts, raw_body)
    return hmac.compare_digest(expected.encode("utf-8"), signature_header.strip().encode("utf-8"))
