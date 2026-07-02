from pathlib import Path

import numpy as np
import onnx
from onnx import TensorProto, helper
import pytest

from worker.onnx_engine import OnnxInferenceEngine


@pytest.fixture()
def tiny_model_path(tmp_path: Path) -> Path:
    input_tensor = helper.make_tensor_value_info("input", TensorProto.FLOAT, [1, 2])
    output_tensor = helper.make_tensor_value_info("output", TensorProto.FLOAT, [1, 1])
    weights = helper.make_tensor(
        "weights",
        TensorProto.FLOAT,
        [2, 1],
        [2.0, 3.0],
    )
    bias = helper.make_tensor(
        "bias",
        TensorProto.FLOAT,
        [1],
        [1.0],
    )
    matmul = helper.make_node("MatMul", ["input", "weights"], ["matmul_output"])
    add = helper.make_node("Add", ["matmul_output", "bias"], ["output"])
    graph = helper.make_graph(
        [matmul, add],
        "tiny-linear-model",
        [input_tensor],
        [output_tensor],
        [weights, bias],
    )
    model = helper.make_model(
        graph,
        producer_name="nexus-test",
        opset_imports=[helper.make_operatorsetid("", 13)],
    )
    model.ir_version = 8

    model_path = tmp_path / "tiny.onnx"
    onnx.save(model, model_path)
    return model_path


def test_infer_returns_bytes_of_correct_length(tiny_model_path: Path) -> None:
    engine = OnnxInferenceEngine(str(tiny_model_path))
    input_data = np.array([[2.0, 4.0]], dtype=np.float32)

    result = engine.infer(input_data.tobytes())

    assert isinstance(result, bytes)
    assert len(result) == 4


def test_infer_twice_returns_same_result_for_same_input(tiny_model_path: Path) -> None:
    engine = OnnxInferenceEngine(str(tiny_model_path))
    input_data = np.array([[2.0, 4.0]], dtype=np.float32).tobytes()

    first = engine.infer(input_data)
    second = engine.infer(input_data)

    assert first == second
