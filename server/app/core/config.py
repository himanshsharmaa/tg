import os
from pydantic_settings import BaseSettings, SettingsConfigDict
from pydantic import Field

class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(__file__))), ".env"),
        env_file_encoding="utf-8",
        extra="ignore"
    )

    APP_NAME: str = "UNCLE-Backend"
    APP_HOST: str = "0.0.0.0"
    APP_PORT: int = 8000
    DEBUG: bool = False  # Must be False in production

    # Security
    JWT_SECRET_KEY: str = Field(default="CHANGE_ME_IN_PRODUCTION_USE_STRONG_SECRET", min_length=32)
    JWT_ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 480  # 8 hours (was 24 — reduced for security)

    # PostgreSQL Database
    POSTGRES_USER: str = "postgres"
    POSTGRES_PASSWORD: str = "postgrespassword"
    POSTGRES_DB: str = "uncle_db"
    POSTGRES_HOST: str = "localhost"
    POSTGRES_PORT: int = 5432

    # Redis Config
    REDIS_HOST: str = "localhost"
    REDIS_PORT: int = 6379

    # MinIO Object Storage
    MINIO_ENDPOINT: str = "localhost:9000"
    MINIO_ACCESS_KEY: str = "minioadmin"
    MINIO_SECRET_KEY: str = "minioadminpassword"
    MINIO_BUCKET: str = "uncle-evidence"
    MINIO_SECURE: bool = False

    # Violation Rules Configuration
    VIOLATION_RULES_PATH: str = "storage/violation_rules.json"

    @property
    def database_url_async(self) -> str:
        return f"postgresql+asyncpg://{self.POSTGRES_USER}:{self.POSTGRES_PASSWORD}@{self.POSTGRES_HOST}:{self.POSTGRES_PORT}/{self.POSTGRES_DB}"

    @property
    def database_url_sync(self) -> str:
        return f"postgresql://{self.POSTGRES_USER}:{self.POSTGRES_PASSWORD}@{self.POSTGRES_HOST}:{self.POSTGRES_PORT}/{self.POSTGRES_DB}"

    @property
    def redis_url(self) -> str:
        return f"redis://{self.REDIS_HOST}:{self.REDIS_PORT}/0"

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        # Automatically fall back from Docker-internal hostnames to localhost when hosts are unresolvable (e.g., running locally on host machine)
        import socket
        def is_resolvable(h: str) -> bool:
            try:
                socket.getaddrinfo(h, None)
                return True
            except socket.gaierror:
                return False

        if not is_resolvable(self.POSTGRES_HOST):
            self.POSTGRES_HOST = "localhost"
            self.POSTGRES_PORT = 5435

        if not is_resolvable(self.REDIS_HOST):
            self.REDIS_HOST = "localhost"

        if ":" in self.MINIO_ENDPOINT:
            minio_host, minio_port = self.MINIO_ENDPOINT.split(":", 1)
            if not is_resolvable(minio_host):
                self.MINIO_ENDPOINT = f"localhost:{minio_port}"
        else:
            if not is_resolvable(self.MINIO_ENDPOINT):
                self.MINIO_ENDPOINT = "localhost:9000"

settings = Settings()
