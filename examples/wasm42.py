"""Build the standalone WASM smoke test module exporting run() -> 6 * 7."""
from pathlib import Path
import sys
Path(sys.argv[1]).write_bytes(bytes.fromhex(
    "0061736d01000000 0105016000017f 03020100 "
    "0707010372756e0000 0a09010700410641076c0b"))
