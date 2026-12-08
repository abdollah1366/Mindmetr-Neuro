FROM python:3.12-slim
WORKDIR /app
COPY backend/requirements.txt backend/requirements.txt
RUN pip install --no-cache-dir -r backend/requirements.txt
RUN useradd --uid 10001 --create-home mindmetr && mkdir /data && chown mindmetr:mindmetr /data
COPY backend backend
COPY apps/admin apps/admin
COPY apps/telegram apps/telegram
USER mindmetr
CMD ["uvicorn", "backend.main:app", "--host", "0.0.0.0", "--port", "3000", "--no-access-log"]
