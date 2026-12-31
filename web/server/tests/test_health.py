from fastapi.testclient import TestClient
from redis.exceptions import ConnectionError as RedisConnectionError

from stickerport_web.api import app


class FakeRedis:
    def __init__(self, up: bool) -> None:
        self.up = up

    async def ping(self) -> bool:
        if not self.up:
            raise RedisConnectionError("down")
        return True

    async def aclose(self) -> None:
        pass


def client_with(redis: object) -> TestClient:
    # Not used as a context manager, so the lifespan (which dials Redis) does not run.
    app.state.redis = redis
    client = TestClient(app)
    return client


def test_health_reports_redis_up() -> None:
    client = client_with(FakeRedis(up=True))
    body = client.get("/api/health").json()
    assert body["api"] == "ok"
    assert body["redis"] == "ok"


def test_health_reports_redis_down() -> None:
    client = client_with(FakeRedis(up=False))
    assert client.get("/api/health").json()["redis"] == "down"


def test_worker_health_without_queue() -> None:
    client = client_with(None)
    assert client.get("/api/health/worker").json()["worker"] == "down"


def test_no_public_api_docs() -> None:
    client = client_with(None)
    assert client.get("/docs").status_code == 404
    assert client.get("/openapi.json").status_code == 404
