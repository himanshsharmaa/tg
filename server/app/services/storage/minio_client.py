import io
from datetime import timedelta
from typing import Optional
from minio import Minio
from app.core.config import settings
from app.core.logger import logger

class MinioStorageClient:
    def __init__(self):
        # Determine endpoints
        self.endpoint = settings.MINIO_ENDPOINT
        self.access_key = settings.MINIO_ACCESS_KEY
        self.secret_key = settings.MINIO_SECRET_KEY
        self.bucket_name = settings.MINIO_BUCKET
        self.secure = settings.MINIO_SECURE
        self.client = None
        self._available = False

        logger.info(f"Initializing MinIO client connection to {self.endpoint}")
        try:
            self.client = Minio(
                self.endpoint,
                access_key=self.access_key,
                secret_key=self.secret_key,
                secure=self.secure
            )
            self._ensure_bucket_exists()
        except Exception as e:
            logger.error(f"MinIO client initialization failed: {e}. Storage uploads will be unavailable.")

    @property
    def is_available(self) -> bool:
        return self._available

    def _ensure_bucket_exists(self):
        """
        Check if the target bucket exists, otherwise create it and set read-only policy for uploads.
        """
        try:
            found = self.client.bucket_exists(self.bucket_name)
            if not found:
                self.client.make_bucket(self.bucket_name)
                logger.info(f"Created MinIO bucket: '{self.bucket_name}'"
                )
                
                # Make the bucket content publicly readable for display in dashboards / apps
                policy = f'''{{"Version": "2012-10-17", "Statement": [{{"Effect": "Allow", "Principal": {{"AWS": ["*"]}}, "Action": ["s3:GetObject"], "Resource": ["arn:aws:s3:::{self.bucket_name}/*"]}}]}}'''
                self.client.set_bucket_policy(self.bucket_name, policy)
            else:
                logger.info(f"MinIO bucket '{self.bucket_name}' already exists.")
            self._available = True
        except Exception as e:
            logger.error(f"Error checking/creating MinIO bucket: {e}")
            self._available = False

    def upload_bytes(self, object_name: str, data: bytes, content_type: str = "image/jpeg") -> str:
        """
        Upload binary bytes directly to MinIO and return the URL.
        Returns empty string if MinIO is unavailable.
        """
        if not self._available or self.client is None:
            logger.warning(f"MinIO unavailable. Skipping upload for {object_name}.")
            return ""
        try:
            data_stream = io.BytesIO(data)
            self.client.put_object(
                bucket_name=self.bucket_name,
                object_name=object_name,
                data=data_stream,
                length=len(data),
                content_type=content_type
            )
            # Construct URL (since it's public readable, or we could generate pre-signed URL)
            protocol = "https" if self.secure else "http"
            url = f"{protocol}://{self.endpoint}/{self.bucket_name}/{object_name}"
            logger.debug(f"Uploaded object {object_name} to MinIO. URL: {url}")
            return url
        except Exception as e:
            logger.error(f"Failed to upload object {object_name} to MinIO: {e}")
            return ""

    def get_presigned_url(self, object_name: str, expires_seconds: int = 3600) -> str:
        """
        Get a secure pre-signed download URL for private files.
        """
        try:
            return self.client.presigned_get_object(self.bucket_name, object_name, expires=timedelta(seconds=expires_seconds))
        except Exception as e:
            logger.error(f"Failed to generate pre-signed URL for {object_name}: {e}")
            raise e

    def get_object_bytes(self, object_name: str) -> Optional[bytes]:
        """
        Download object bytes directly from MinIO.
        """
        if not self._available or self.client is None:
            return None
        try:
            response = self.client.get_object(self.bucket_name, object_name)
            try:
                return response.read()
            finally:
                response.close()
                response.release_conn()
        except Exception as e:
            logger.error(f"Failed to read object {object_name} from MinIO: {e}")
            return None

# Global minio client singleton
storage_client = MinioStorageClient()
