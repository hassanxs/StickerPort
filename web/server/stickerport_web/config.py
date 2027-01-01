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
    # The key shared with the Cloudflare worker (its WEB_CHECK_KEY), so it checks the link codes its
    # bot sends: the app's way to link a Telegram account, which works where telegram.org is
    # blocked. Never logged.
    web_check_key: SecretStr | None = None
    worker_url: str = "https://stickerport-proxy.x.org.pk"
    # Occasion reminders (Web Push): the VAPID key pair, base64url; without it, no reminders.
    vapid_private_key: SecretStr | None = None
    vapid_public_key: str = ""
    public_url: str = "https://stickerport.x.org.pk"
    # Per visitor (by address): conversions at once, and conversions a day.
    max_active_jobs: int = 2
    max_daily_jobs: int = 40
    # Files a visitor may upload a day for "Make your own".
    max_daily_uploads: int = 300
    # Pack links looked up per visitor an hour (each one calls Telegram or Signal).
    max_hourly_lookups: int = 60
    # Background removal: the U²-Net model file (not in the image; see DEPLOY.md), and a daily cap.
    cutout_model: Path = Path("/models/u2net.onnx")
    max_daily_cutouts: int = 60

    def redis_settings(self) -> RedisSettings:
        return RedisSettings.from_dsn(self.redis_url)


@lru_cache
def get_settings() -> Settings:
    return Settings()
