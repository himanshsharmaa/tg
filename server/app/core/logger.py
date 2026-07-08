import os
import sys
import logging
import json
from loguru import logger
from app.core.config import settings

def serialize(record):
    """
    Serializes a log record into a structured JSON string.
    """
    subset = {
        "timestamp": record["time"].isoformat(),
        "level": record["level"].name,
        "message": record["message"],
        "module": record["module"],
        "function": record["function"],
        "line": record["line"],
        "exception": None
    }
    if record["exception"] is not None:
        subset["exception"] = {
            "type": str(record["exception"].type),
            "value": str(record["exception"].value),
            "traceback": True
        }
    return subset

def json_formatter(record):
    record["extra"]["serialized"] = json.dumps(serialize(record))
    return "{extra[serialized]}\n"

class InterceptHandler(logging.Handler):
    """
    Intercept standard library logging calls and direct them to Loguru.
    """
    def emit(self, record):
        try:
            level = logger.level(record.levelname).name
        except ValueError:
            level = record.levelno

        frame = logging.currentframe()
        depth = 2
        while frame and frame.f_code.co_filename == logging.__file__:
            frame = frame.f_back
            depth += 1

        logger.opt(depth=depth, exception=record.exc_info).log(level, record.getMessage())

def setup_logging():
    # Clear existing logger configurations
    logger.remove()

    # Create logs directory if it doesn't exist
    log_dir = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(__file__))), "storage", "logs")
    os.makedirs(log_dir, exist_ok=True)
    log_file_path = os.path.join(log_dir, "uncle_backend.log")

    # Add console logger
    logger.add(
        sys.stdout,
        level="DEBUG" if settings.DEBUG else "INFO",
        format="<green>{time:YYYY-MM-DD HH:mm:ss.SSS}</green> | <level>{level: <8}</level> | <cyan>{name}</cyan>:<cyan>{function}</cyan>:<cyan>{line}</cyan> - <level>{message}</level>",
        enqueue=True
    )

    # Add JSON rolling file logger (daily rotation, rotated files compressed as zip)
    logger.add(
        log_file_path,
        level="INFO",
        format=json_formatter,
        rotation="00:00",  # Rotate daily at midnight
        retention="30 days",  # Keep for 30 days
        compression="zip",
        enqueue=True
    )

    # Intercept standard library logging (e.g. from FastAPI, Uvicorn, Celery)
    logging.basicConfig(handlers=[InterceptHandler()], level=0, force=True)
    
    # Set levels for specific loggers to prevent noise
    for logger_name in ("uvicorn", "uvicorn.access", "uvicorn.error", "fastapi"):
        logging_logger = logging.getLogger(logger_name)
        logging_logger.handlers = [InterceptHandler()]
        logging_logger.propagate = False

    logger.info("Logging system configured successfully.")
