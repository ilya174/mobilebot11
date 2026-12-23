FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PORT=8000

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir --disable-pip-version-check -r requirements.txt

COPY server.py .

RUN useradd --system --uid 10001 --create-home appuser
USER 10001

EXPOSE 8000
CMD ["python", "server.py"]
