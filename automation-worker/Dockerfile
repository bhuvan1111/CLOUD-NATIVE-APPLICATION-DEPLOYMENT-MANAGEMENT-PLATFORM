FROM python:3.12-slim AS builder
WORKDIR /build
COPY requirements.txt .
RUN pip install --no-cache-dir --prefix=/install -r requirements.txt

FROM python:3.12-slim
RUN apt-get update && apt-get install -y --no-install-recommends git curl ca-certificates && rm -rf /var/lib/apt/lists/*
RUN groupadd -g 10001 cloudops && useradd -u 10001 -g cloudops -m cloudops
WORKDIR /app
COPY --from=builder /install /usr/local
COPY app ./app
RUN mkdir -p /app/artifacts && chown -R 10001:10001 /app
USER 10001
EXPOSE 5001
HEALTHCHECK --interval=20s --timeout=5s --start-period=10s --retries=3 \
  CMD curl -fsS http://127.0.0.1:5001/healthz || exit 1
CMD ["gunicorn", "--bind", "0.0.0.0:5001", "--workers", "2", "--threads", "4", "app.main:app"]
