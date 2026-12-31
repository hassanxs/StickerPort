"""Logging setup. httpx logs every request URL at INFO, and Bot API URLs hold the bot token, so
those loggers are kept at WARNING."""

import logging


def setup() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    for name in ("httpx", "httpcore"):
        logging.getLogger(name).setLevel(logging.WARNING)
