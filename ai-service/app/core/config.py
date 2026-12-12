from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: str = "development"
    ai_service_token: str = "dev-ai-service-token-change-me"
    allow_mock_ai: bool = False
    models_dir: str = "./models"
    max_image_bytes: int = 10 * 1024 * 1024
    face_match_threshold: float = 0.55
    min_blur_variance: float = 35.0
    min_brightness: float = 35.0
    max_brightness: float = 235.0


settings = Settings()
