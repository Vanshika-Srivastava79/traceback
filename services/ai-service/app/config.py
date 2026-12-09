from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Environment-backed configuration for the AI investigation service."""

    internal_api_token: str = ""
    traceback_api_url: str = "http://localhost:8080"
    gemini_api_key: str = ""
    gemini_model: str = "gemini-2.5-flash"
    ai_service_token: str = ""
    request_timeout_seconds: float = 20.0
    max_output_tokens: int = 800

    model_config = SettingsConfigDict(extra="ignore")
