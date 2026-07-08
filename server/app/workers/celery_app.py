from celery import Celery
from app.core.config import settings

# Initialize Celery app
celery_app = Celery(
    "uncle_workers",
    broker=settings.redis_url,
    backend=settings.redis_url,
    include=[
        "app.workers.tasks.live_tasks",
        "app.workers.tasks.offline_tasks"
    ]
)

# Configure Celery queues and routing
celery_app.conf.update(
    task_serializer="json",
    accept_content=["json"],  # Only accept JSON; pickle is a deserialization attack vector
    result_serializer="json",
    timezone="UTC",
    enable_utc=True,
    
    # Define distinct queues
    task_queues={
        "live": {
            "exchange": "live",
            "routing_key": "live"
        },
        "offline": {
            "exchange": "offline",
            "routing_key": "offline"
        },
        "ocr": {
            "exchange": "ocr",
            "routing_key": "ocr"
        },
        "evidence": {
            "exchange": "evidence",
            "routing_key": "evidence"
        },
        "notification": {
            "exchange": "notification",
            "routing_key": "notification"
        }
    },
    
    # Route tasks to matching queues
    task_routes={
        "app.workers.tasks.live_tasks.process_live_frame_task": {"queue": "live"},
        "app.workers.tasks.offline_tasks.process_offline_frame_task": {"queue": "offline"},
        "app.workers.tasks.offline_tasks.process_ocr_task": {"queue": "ocr"},
        "app.workers.tasks.offline_tasks.process_evidence_task": {"queue": "evidence"},
        "app.workers.tasks.offline_tasks.process_notification_task": {"queue": "notification"}
    },
    
    # Priority defaults
    task_default_queue="live",
    
    # Optimize worker execution
    worker_prefetch_multiplier=1,  # Prevent prefetching of tasks to distribute workloads evenly
    task_acks_late=True,          # Ack tasks only after execution completes for fault-tolerance
    task_reject_on_worker_lost=True
)
