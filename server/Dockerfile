FROM python:3.12-slim

# Prevent Python from writing pyc files and buffering stdout/stderr
ENV PYTHONDONTWRITEBYTECODE=1
ENV PYTHONUNBUFFERED=1

WORKDIR /app

# Install system dependencies (including OpenCV dependencies, Tesseract OCR binary, and compiler tools)
RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    libgl1 libglx-mesa0 \
    libglib2.0-0 \
    libgomp1 \
    tesseract-ocr \
    curl \
    && rm -rf /var/lib/apt/lists/*

# Create non-root user for security
RUN groupadd -r uncle && useradd -r -g uncle -d /app uncle

# Install python dependencies
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Copy application code
COPY . .

# Create directories for volumes
RUN mkdir -p /app/storage/images /app/storage/evidence /app/storage/logs /app/storage/models

# Set non-root ownership
RUN chown -R uncle:uncle /app
USER uncle

EXPOSE 8000

# Command to run uvicorn
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
