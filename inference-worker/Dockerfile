FROM python:3.11-slim
WORKDIR /app
COPY inference-worker/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY proto /proto
COPY scripts/generate_demo_model.py /scripts/generate_demo_model.py
RUN python /scripts/generate_demo_model.py
COPY inference-worker/app.py .
COPY inference-worker/worker ./worker
ENV PYTHONPATH=/app
ENV MODEL_PATH=/models/model.onnx
EXPOSE 8084 9094
CMD ["python", "app.py"]
