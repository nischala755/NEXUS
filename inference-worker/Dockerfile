FROM python:3.11-slim
WORKDIR /app
COPY inference-worker/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY proto /proto
COPY inference-worker/app.py .
COPY inference-worker/worker ./worker
ENV PYTHONPATH=/app
EXPOSE 8084 9094
CMD ["python", "app.py"]
