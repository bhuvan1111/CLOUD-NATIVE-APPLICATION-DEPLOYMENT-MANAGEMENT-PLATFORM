from app.api.routes import create_app
from app.core.config import WorkerConfig

app = create_app()

if __name__ == "__main__":
    cfg = WorkerConfig.from_env()
    app.run(host="0.0.0.0", port=cfg.port)
