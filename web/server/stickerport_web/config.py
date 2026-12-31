"""Settings, read from the environment (the VPS .env file in production)."""

from functools import lru_cache
from pathlib import Path

from arq.connections import RedisSettings
from pydantic import SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="SP_", env_file=".env", extra="ignore")

    redis_url: str = "redis://localhost:6379/0"
    data_dir: Path = Path("data")
    # Telegram bot token. Only ever read from the environment; never logged.
    telegram_bot_token: SecretStr | None = None
    public_url: str = "https://stickerport.x.org.pk"

    def redis_settings(self) -> RedisSettings:
        return RedisSettings.from_dsn(self.redis_url)


@lru_cache
def get_settings() -> Settings:
    return Settings()
