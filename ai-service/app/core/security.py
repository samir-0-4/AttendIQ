import hmac
from fastapi import Header, HTTPException, status
from app.core.config import settings


def verify_internal_token(x_ai_service_token: str | None = Header(default=None)) -> None:
    if not x_ai_service_token or not hmac.compare_digest(x_ai_service_token, settings.ai_service_token):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing AI service token.",
        )
