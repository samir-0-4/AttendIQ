from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: str = "development"
    ai_service_token: str = "dev-ai-service-token-change-me"
    allow_mock_ai: bool = False
    models_dir: str = "./models"
    max_image_bytes: int = 10 * 1024 * 1024
    max_image_pixels: int = 8_000_000
    face_match_threshold: float = 0.55
    min_blur_variance: float = 35.0
    min_brightness: float = 35.0
    max_brightness: float = 235.0


    @property
    def development(self) -> bool:
        return self.app_env.lower() in {"dev", "development", "test"}

    @model_validator(mode="after")
    def validate_deployment(self):
        if not self.development and (self.allow_mock_ai or len(self.ai_service_token) < 32
                                     or self.ai_service_token.startswith("dev-")):
            raise ValueError("Production requires a private AI_SERVICE_TOKEN and ALLOW_MOCK_AI=false.")
        return self


settings = Settings()
