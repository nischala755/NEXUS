from pathlib import Path
import sys

from grpc_tools import protoc
import grpc_tools


ROOT_DIR = Path(__file__).resolve().parents[2]
PROTO_FILE = ROOT_DIR / "proto" / "nexus.proto"
GENERATED_DIR = Path(__file__).resolve().parent / "generated"
GRPC_TOOLS_PROTO_DIR = Path(grpc_tools.__file__).resolve().parent / "_proto"


def ensure_generated() -> None:
    GENERATED_DIR.mkdir(exist_ok=True)
    marker = GENERATED_DIR / "nexus_pb2.py"
    if marker.exists():
        add_generated_to_path()
        return

    result = protoc.main(
        [
            "grpc_tools.protoc",
            f"-I{PROTO_FILE.parent}",
            f"-I{GRPC_TOOLS_PROTO_DIR}",
            f"--python_out={GENERATED_DIR}",
            f"--grpc_python_out={GENERATED_DIR}",
            str(PROTO_FILE),
        ]
    )
    if result != 0:
        raise RuntimeError(f"Failed to generate Python protobuf stubs from {PROTO_FILE}")
    add_generated_to_path()


def add_generated_to_path() -> None:
    generated_path = str(GENERATED_DIR)
    if generated_path not in sys.path:
        sys.path.insert(0, generated_path)
