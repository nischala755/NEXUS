from __future__ import annotations

import numpy as np
import onnxruntime as ort


class OnnxInferenceEngine:
    def __init__(self, model_path: str):
        self.session = ort.InferenceSession(
            model_path,
            providers=["CPUExecutionProvider"],
        )
        self.input_meta = self.session.get_inputs()[0]
        self.output_meta = self.session.get_outputs()[0]

    def infer(self, input_bytes: bytes) -> bytes:
        array = np.frombuffer(input_bytes, dtype=np.float32)
        input_shape = self._concrete_shape(self.get_input_shape())
        reshaped = array.reshape(input_shape)
        outputs = self.session.run(
            [self.output_meta.name],
            {self.input_meta.name: reshaped},
        )
        return outputs[0].astype(np.float32).tobytes()

    def get_input_shape(self) -> list[int | str | None]:
        return list(self.input_meta.shape)

    def _concrete_shape(self, shape: list[int | str | None]) -> tuple[int, ...]:
        concrete = []
        for dim in shape:
            if isinstance(dim, int) and dim > 0:
                concrete.append(dim)
            else:
                concrete.append(1)
        return tuple(concrete)
