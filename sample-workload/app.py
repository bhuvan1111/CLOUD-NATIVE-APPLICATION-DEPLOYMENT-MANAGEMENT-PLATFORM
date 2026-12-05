from flask import Flask, jsonify
import os
import time

app = Flask(__name__)
START_TIME = time.time()
REQUEST_COUNT = 0


@app.get("/")
def index():
    global REQUEST_COUNT
    REQUEST_COUNT += 1
    return jsonify({
        "service": os.getenv("SERVICE_NAME", "cloudops-sample-workload"),
        "environment": os.getenv("CLOUDOPS_ENV", "local"),
        "status": "running",
    })


@app.get("/healthz")
def healthz():
    return jsonify({"status": "healthy", "uptimeSeconds": round(time.time() - START_TIME, 2)}), 200


@app.get("/metrics")
def metrics():
    body = (
        "# HELP sample_workload_requests_total Total HTTP requests served\n"
        "# TYPE sample_workload_requests_total counter\n"
        f"sample_workload_requests_total {REQUEST_COUNT}\n"
    )
    return body, 200, {"Content-Type": "text/plain; version=0.0.4"}


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=int(os.getenv("PORT", "8080")))
