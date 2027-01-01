"""Build a standalone WASM module exporting run(i32, i32) -> i32."""
from pathlib import Path
import sys

Path(sys.argv[1]).write_bytes(bytes.fromhex(
    "0061736d01000000 01070160027f7f017f 03020100 0707010372756e0000 0a09010700200020016c0b"))
