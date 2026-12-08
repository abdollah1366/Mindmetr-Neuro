FROM python:3.12-slim
WORKDIR /app
COPY backend/requirements.txt backend/requirements.txt
RUN --mount=type=secret,id=pip_ca \
    if [ -f /run/secrets/pip_ca ]; then export PIP_CERT=/run/secrets/pip_ca; fi; \
    pip install --no-cache-dir -r backend/requirements.txt
RUN useradd --uid 10001 --create-home mindmetr && mkdir /data && chown mindmetr:mindmetr /data
COPY --chown=10001:10001 backend backend
COPY --chown=10001:10001 apps/admin apps/admin
COPY --chown=10001:10001 apps/telegram apps/telegram
USER mindmetr
CMD ["uvicorn", "backend.main:app", "--host", "0.0.0.0", "--port", "3000", "--no-access-log"]
