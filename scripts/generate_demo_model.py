"""Generate the small identity ONNX model used for local NEXUS deployments."""

from pathlib import Path

import onnx
from onnx import TensorProto, helper


def main() -> None:
    output_path = Path(__file__).resolve().parents[1] / "models" / "model.onnx"
    output_path.parent.mkdir(parents=True, exist_ok=True)

    input_tensor = helper.make_tensor_value_info(
        "input", TensorProto.FLOAT, [1, 128]
    )
    output_tensor = helper.make_tensor_value_info(
        "output", TensorProto.FLOAT, [1, 128]
    )
    identity = helper.make_node("Identity", ["input"], ["output"])
    graph = helper.make_graph(
        [identity],
        "nexus-demo-identity-model",
        [input_tensor],
        [output_tensor],
    )
    model = helper.make_model(
        graph,
        producer_name="nexus-demo",
        opset_imports=[helper.make_operatorsetid("", 13)],
    )
    model.ir_version = 8
    onnx.checker.check_model(model)
    onnx.save(model, output_path)
    print(f"Wrote demo model to {output_path}")


if __name__ == "__main__":
    main()
